"""UI smoke test against a clean Android emulator. No real user account."""
import subprocess as sp, re, time, xml.etree.ElementTree as ET
from pathlib import Path

def adb(*args):
    return sp.check_output(['adb',*args],timeout=45)

def screen(label):
    names=[]
    for _ in range(10):
        time.sleep(1)
        try:
            adb('shell','uiautomator','dump','/sdcard/window.xml')
            data=ET.fromstring(adb('exec-out','cat','/sdcard/window.xml'))
        except (ET.ParseError,sp.CalledProcessError):
            continue
        names=[n.get('text','').strip() for n in data.iter('node')]
        if 'Viewing full screen' in names and 'GOT IT' in names:
            tap(data,'GOT IT')
            continue
        if '了解并继续' in names and label=='自动对话 · 关':
            tap(data,'了解并继续')
            continue
        if label in names:
            print('found',label,flush=True)
            return data
    shot('failure')
    print(names[:60])
    Path('ui/window.xml').write_bytes(adb('exec-out','cat','/sdcard/window.xml'))
    raise RuntimeError('missing '+label)

def tap(tree,name):
    n=next(n for n in tree.iter('node') if n.get('text','').strip()==name)
    x,y,r,b=map(int,re.findall(r'\d+',n.get('bounds')))
    adb('shell','input','tap',str((x+r)//2),str((y+b)//2))

def exit_cloud():
    # Page load changes the status text width. Take fresh bounds after rotation,
    # then verify that the native toolbar has gone away.
    previous=None
    for _ in range(6):
        tree=screen('退出')
        bounds=next(n.get('bounds') for n in tree.iter('node') if n.get('text','').strip()=='退出')
        if previous==bounds:
            tap(tree,'退出')
            time.sleep(1)
            return
        previous=bounds
    raise RuntimeError('cloud toolbar did not settle')

def shot(name):
    Path('ui', name+'.png').write_bytes(adb('exec-out','screencap','-p'))

Path('ui').mkdir(exist_ok=True)
try:
    adb('shell','am','start','-W','-n','cn.nahida.assistant/.MainActivity')
    tree=screen('编辑计划')
    shot('home')
    tap(tree,'任务')
    tree=screen('任务队列')
    shot('tasks')
    assert any(n.get('text')=='日常领奖' for n in tree.iter('node'))
    tap(tree,'脚本')
    tree=screen('当前采集路线')
    time.sleep(2)
    shot('routes')
    tree=screen('当前采集路线')
    tree=screen('便携轴承')
    shot('materials')
    tap(tree,'便携轴承')
    tree=screen('当前采集路线')
    row=next(n.get('text') for n in tree.iter('node') if n.get('text','').startswith('01-便携轴承'))
    tap(tree,row)
    tree=screen('选用路线')
    time.sleep(3)
    tree=screen('选用路线')
    assert any('附近传送点' in n.get('text','') for n in tree.iter('node')), 'route map not loaded'
    shot('map')
    tap(tree,'关闭')
    tree=screen('当前采集路线')
    tap(tree,'战斗策略')
    tree=screen('按队伍推荐')
    shot('combat')
    tap(tree,'游玩')
    tree=screen('了解并继续')
    shot('consent')
    tap(tree,'了解并继续')
    time.sleep(4)
    shot('enter')
    tree=screen('自动对话 · 关')
    assert any(n.get('text')=='自动拾取 · 关' for n in tree.iter('node'))
    assert all(n.get('text')!='开始' for n in tree.iter('node'))
    shot('play')
    exit_cloud()
    tree=screen('首页')
    tap(tree,'首页')
    tree=screen('启动任务')
    tap(tree,'启动任务')
    tree=screen('开始')
    assert all('自动拾取' not in n.get('text','') for n in tree.iter('node'))
    shot('desktop')
    exit_cloud()
    tree=screen('编辑计划')
    tree=screen('网易云游戏')
    tap(tree,'网易云游戏')
    tree=screen('游玩')
    tap(tree,'游玩')
    tree=screen('自动拾取 · 关')
    shot('netease')
finally:
    Path('ui/activity.txt').write_bytes(adb('shell','dumpsys','activity','activities'))
    Path('ui/log.txt').write_bytes(adb('logcat','-d','AndroidRuntime:E','ActivityTaskManager:I','chromium:E','*:S'))
