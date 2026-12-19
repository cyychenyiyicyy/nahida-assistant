"""Build a reproducible, offline BetterGI catalog in the APK."""
import hashlib, json, os, pathlib, sys, zipfile, subprocess
from pathlib import Path

base = Path(__file__).resolve().parents[1]
out = base / 'app/build/catalog'
out.mkdir(exist_ok=True, parents=True)
package = base / '.ci/map.nupkg'
version = '1.0.26'
digest = 'bfe9fa05e5817e2d92510a5bcb5443adab710c02fa4ef886c18df9563559b833'
if not package.exists():
    subprocess.run(['curl','-fsSL','--retry','4','-o',str(package),
        f'https://api.nuget.org/v3-flatcontainer/bettergi.assets.map/{version}/bettergi.assets.map.{version}.nupkg'],check=True)
with package.open('rb') as f:
    if hashlib.file_digest(f, 'sha256').hexdigest() != digest:
        sys.exit('Invalid BetterGI.Assets.Map SHA256')
maps = out/'maps'
maps.mkdir(exist_ok=True)
layers = []
with zipfile.ZipFile(package) as z:
    for name in z.namelist():
        if '/Assets/Map/Teyvat/' not in name: continue
        if 'Teyvat_0_256_SIFT.' in name or name.endswith(('.json','_gray.webp','_gray.png','_color.webp')):
            target = maps/Path(name).name
            target.write_bytes(z.read(name))
            if name.endswith('.json'): layers.extend(json.loads(target.read_text('utf-8-sig')))
kp=maps/'Teyvat_0_256_SIFT.kp.bin'
desc=maps/'Teyvat_0_256_SIFT.mat.png'
assert kp.stat().st_size % 28 == 0 and desc.stat().st_size>1000
print('SIFT features',kp.stat().st_size//28)
print('layers',len(layers),layers[:2])
assert layers and all((maps/(str(i['LayerId'])+'_color.webp')).exists() for i in layers)
root = base/'.ci/routes/repo'
scene=json.loads((base/'app/src/main/assets/tp.json').read_text('utf-8-sig'))['data'][0]
anchors=[(x['position'][2],x['position'][0],x['country']) for x in scene['points'] if x.get('country')]
def classify(category, parts, first):
    if category=='地方特产':
        return parts[0],parts[1]
    nearest=min(anchors,key=lambda t:(t[0]-first['x'])**2+(t[1]-first['y'])**2)
    return nearest[2],parts[0].strip('「」')
from collections import Counter
actions,types,moves=Counter(),Counter(),Counter()
samples=Counter()
routes = []
bad = 0
with zipfile.ZipFile(out/'routes.zip','w',zipfile.ZIP_DEFLATED) as z:
    for category in ['地方特产','食材与炼金','矿物','敌人与魔物','锄地专区']:
        for f in sorted((root/'pathing'/category).rglob('*.json')):
            try:
                item = json.loads(f.read_text('utf-8-sig'))
                pts = item['positions']
                if not pts or not all('x' in p and 'y' in p for p in pts): raise ValueError()
                first = pts[0]
                for point in pts:
                    if point.get('action')=='combat_script':
                        samples.update([str(point.get('action_params'))[:140]])
                        if sum(samples.values())==1: print('first embedded',str(point)[:420])
                actions.update(str(p.get('action','')) for p in pts)
                types.update(str(p.get('type','')) for p in pts)
                moves.update(str(p.get('move_mode','')) for p in pts)
                routes.append([str(f.relative_to(root/'pathing').with_suffix('')),len(pts),first['x'],first['y'],*classify(category,f.relative_to(root/'pathing'/category).parts,first)])
                z.writestr(str(len(routes)-1),f.read_bytes())
            except (KeyError,ValueError,TypeError,IndexError):
                bad += 1
(out/'routes.json').write_text(json.dumps(routes,ensure_ascii=False),'utf-8')
print('routes',len(routes),'skipped',bad, routes[:1])
print('embedded scripts',samples.most_common(30))
print('path usage', actions.most_common(38),types.most_common(14),moves.most_common(12))
assert len(routes)>100
combat = {f.stem:f.read_text('utf-8-sig') for f in sorted((root/'combat').rglob('*.txt'))}
assert '神鹤万钟' in combat
(out/'combat.json').write_text(json.dumps(combat,ensure_ascii=False),'utf-8')
print('combat',len(combat))
