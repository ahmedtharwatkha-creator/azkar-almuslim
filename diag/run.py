import subprocess,json,time,urllib.request,websocket
P='com.la3allak.tarda'
def adb(*a): return subprocess.run(['adb',*a],capture_output=True,text=True).stdout
def js(e):
    pid=adb('shell','pidof',P).strip(); adb('forward','tcp:9222','localabstract:webview_devtools_remote_'+pid)
    t=[x for x in json.load(urllib.request.urlopen('http://127.0.0.1:9222/json')) if x['type']=='page'][0]
    ws=websocket.create_connection(t['webSocketDebuggerUrl'],suppress_origin=True,timeout=60)
    ws.send(json.dumps({'id':1,'method':'Runtime.evaluate','params':{'expression':e,'returnByValue':True}}))
    while True:
        m=json.loads(ws.recv())
        if m.get('id')==1: ws.close(); return m['result'].get('result',{}).get('value',m['result'])
def xml(): adb('shell','uiautomator','dump','/sdcard/u.xml'); return adb('shell','cat','/sdcard/u.xml')
def tap(sel):
    # a real touch, so the WebView counts the history entry as user-made
    r=js("(function(){var e=document.querySelector(%s);var b=e.getBoundingClientRect();return [(b.left+b.width/2)*devicePixelRatio,(b.top+b.height/2)*devicePixelRatio,document.documentElement.clientHeight*devicePixelRatio]})()"%json.dumps(sel))
    import re
    m=re.findall(r'class="android.webkit.WebView"[^>]*bounds="\[(\d+),(\d+)\]',xml())
    ox,oy=(int(m[0][0]),int(m[0][1])) if m else (0,0)
    adb('shell','input','tap',str(int(ox+r[0])),str(int(oy+r[1]))); time.sleep(3)
adb('shell','am','start','-n',P+'/.MainActivity'); time.sleep(45)
S="(window.LQ_V)+' '+['radioView','quranView','mushafView'].filter(i=>document.getElementById(i).classList.contains('open')).join()+' home='+document.body.classList.contains('vhome')+' warn='+!!document.getElementById('lqLeave')+' ask='+!!document.getElementById('adhAsk')"
print('S0',js(S))
if js("!!document.getElementById('adhNo')") is True: tap('#adhNo')
tap('#bnav button[data-t=adhkar]'); tap('#bnav button[data-t=radio]'); print('S1',js(S))
for n in range(3):
    adb('shell','input','keyevent','4'); time.sleep(1.5)
    front=P in adb('shell','dumpsys','activity','activities').split('topResumedActivity')[1][:200]
    print('BACK',n,js(S),'inapp=',front)
