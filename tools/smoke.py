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
        if label in names:
            print('found',label,flush=True)
            return data
    shot('failure')
    print(names[:60])
    Path('ui/window.xml').write_bytes(adb('exec-out','cat','/sdcard/window.xml'))
    raise RuntimeError('missing '+label)

def tap(tree,name):
    n=next(n for n in tree.iter('node') if name in (n.get('text','').strip(),n.get('content-desc','').strip()))
    x,y,r,b=map(int,re.findall(r'\d+',n.get('bounds')))
    adb('shell','input','tap',str((x+r)//2),str((y+b)//2))

def shot(name):
    Path('ui', name+'.png').write_bytes(adb('exec-out','screencap','-p'))

def hit(name):
    tap(screen(name),name)

def back():
    adb('shell','input','keyevent','4')
    time.sleep(.9)

def embedded(tree):
    found=[n for n in tree.iter('node') if n.get('class')=='android.webkit.WebView']
    if not found:
        return
    x,y,r,b=map(int,re.findall(r'\d+',found[0].get('bounds')))
    assert x>0 and y>0 and r>x and b>y and b-y<r-x,found[0].attrib

Path('ui').mkdir(exist_ok=True)
try:
    adb('shell','am','start','-W','-n','cn.nahida.assistant/.MainActivity')
    tree=screen('手机登录')
    shot('home')
    hit('任务')
    tree=screen('独立任务')
    shot('tasks')
    hit('组合计划')
    hit('日常领奖')
    screen('运行组合 · 4 项')
    back()
    hit('战斗')
    hit('日常刷本')
    screen('目标秘境')
    adb('shell','input','swipe','520','1700','520','1190','420')
    hit('4')
    shot('domain')
    back()
    hit('日常')
    hit('每日委托')
    screen('单独启动')
    shot('goal')
    hit('单独启动')
    hit('了解并继续')
    tree=screen('已登录，进入桌面任务')
    assert not any(n.get('text')=='开始运行' for n in tree.iter('node'))
    time.sleep(6)
    shot('login')
    # Switch modes without submitting any account data or consuming cloud time.
    tap(tree,'已登录，进入桌面任务')
    tree=screen('开始运行')
    embedded(tree)
    assert not any('日常刷本' in n.get('text','') or '自动拾取' in n.get('text','') for n in tree.iter('node'))
    shot('desktop')
    hit('缩小')
    screen('放大')
    shot('small')
    hit('放大')
    hit('全屏')
    screen('返回小窗')
    shot('full')
    hit('返回小窗')
    screen('切换任务')
    hit('切换任务')
    hit('自动战斗')
    screen('自动战斗 × 1')
    shot('switch')
    back()
    screen('单独启动')
    back()
    hit('组合计划')
    screen('运行组合 · 4 项')
    back()
    hit('脚本')
    tree=screen('便携轴承')
    shot('materials')
    tap(tree,'便携轴承')
    tree=screen('当前采集路线')
    row=next(n.get('text') for n in tree.iter('node') if n.get('text','').startswith('01-便携轴承'))
    tap(tree,row)
    screen('选用路线')
    time.sleep(3)
    tree=screen('选用路线')
    assert any('附近传送点' in n.get('text','') for n in tree.iter('node')), 'route map not loaded'
    shot('map')
    tap(tree,'关闭')
    hit('战斗策略')
    screen('按队伍推荐')
    shot('combat')
    hit('游玩')
    tree=screen('自动对话')
    assert any(n.get('text')=='自动拾取' for n in tree.iter('node'))
    assert all(n.get('text')!='开始运行' for n in tree.iter('node'))
    shot('play')
    back()
    hit('首页')
    hit('网易云游戏')
    hit('手机登录')
    screen('已登录，返回首页')
    time.sleep(8)
    shot('netease-login')
    back()
    hit('游玩')
    screen('自动拾取')
    shot('netease')
finally:
    Path('ui/activity.txt').write_bytes(adb('shell','dumpsys','activity','activities'))
    Path('ui/log.txt').write_bytes(adb('logcat','-d','AndroidRuntime:E','ActivityTaskManager:I','chromium:E','*:S'))
