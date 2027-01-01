import subprocess,json,time,urllib.request,websocket,base64,traceback
P='com.la3allak.tarda'
def adb(*a): return subprocess.run(['adb',*a],capture_output=True,text=True,errors='replace').stdout
def sh(c): return adb('shell',c)
WS=None; N=0; EXC=[]
def conn():
    global WS
    pid=sh('pidof '+P).split()[0]; adb('forward','tcp:9222','localabstract:webview_devtools_remote_'+pid)
    t=[x for x in json.load(urllib.request.urlopen('http://127.0.0.1:9222/json')) if x['type']=='page'][0]
    WS=websocket.create_connection(t['webSocketDebuggerUrl'],suppress_origin=True,timeout=60); cdp('Runtime.enable')
def cdp(method,params=None):
    global N; N+=1; me=N
    WS.send(json.dumps({'id':me,'method':method,'params':params or {}}))
    while True:
        m=json.loads(WS.recv())
        if m.get('method')=='Runtime.exceptionThrown':
            d=m['params']['exceptionDetails']; x=(d.get('exception',{}).get('description') or d.get('text',''))[:200]+' @'+str(d.get('lineNumber'))
            if x not in EXC: EXC.append(x)
        if m.get('method')=='Runtime.consoleAPICalled' and m['params']['type']=='error':
            x='console: '+' '.join(str(a.get('value',a.get('description','')))[:150] for a in m['params']['args'])
            if x not in EXC: EXC.append(x)
        if m.get('id')==me: return m.get('result',{})
def js(e):
    for a in (0,1):
        try:
            r=cdp('Runtime.evaluate',{'expression':e,'returnByValue':True,'userGesture':True,'awaitPromise':True})
            if 'exceptionDetails' in r: return 'JSERR '+str(r['exceptionDetails'].get('exception',{}).get('description'))[:200]
            return r.get('result',{}).get('value')
        except Exception:
            if a: raise
            conn()
def check(name,ok,detail=''):
    print('RESULT|%s|%s|%s'%('PASS' if ok else 'FAIL',name,str(detail)[:300]),flush=True)
def section(f):
    try: f()
    except Exception: check('section '+f.__name__,False,traceback.format_exc()[-300:].replace('\n',' / '))
def start(*extra):
    sh('am start -n %s/.MainActivity %s'%(P,' '.join(extra))); time.sleep(6)
def key(k,t=2): sh('input keyevent %s'%k); time.sleep(t)
def focus(): return ' '.join(l.strip() for l in sh('dumpsys window | grep -E "mCurrentFocus"').splitlines())
def ui(): sh('uiautomator dump /sdcard/u.xml'); return sh('cat /sdcard/u.xml')
def sleep(s): time.sleep(s)
def playing(i):
    a=js("document.getElementById('%s').currentTime"%i); sleep(4); b=js("document.getElementById('%s').currentTime"%i)
    p=js("!document.getElementById('%s').paused"%i)
    return bool(p) and isinstance(b,(int,float)) and b>(a or 0)+1, 'paused=%s t=%s->%s err=%s'%(not p,a,b,js("(document.getElementById('%s').error||{}).message"%i))
def waitplay(i,n=30):
    for _ in range(n):
        if js("var a=document.getElementById('%s');!a.paused&&a.currentTime>0.5"%i) is True: break
        sleep(1)
    return playing(i)
def cls(i,c='open'): return js("document.getElementById('%s').classList.contains('%s')"%(i,c))
def alerts_off(): js("window.__al=[];window.alert=function(m){__al.push(String(m))};window.confirm=function(m){__al.push(String(m));return true};1")





def shot(n):
    png=subprocess.run(['adb','exec-out','screencap','-p'],capture_output=True).stdout; print('PNG|%s|%s'%(n,base64.b64encode(png).decode()),flush=True)
start(); sleep(40)
for i in range(8):
    try:
        conn()
        if js("window.LQ_V"): break
    except Exception: pass
    sh('am force-stop '+P); sleep(15); start(); sleep(25)
alerts_off(); print('RESULT|loaded|%s'%js("window.LQ_V"),flush=True)
js("var a=document.getElementById('adhAsk');a&&a.remove();1"); sleep(6); shot('1.png')
js("var y=document.getElementById('dhkYes');y&&y.click();1"); sleep(3); sh('input tap 1 1')
u=ui()
import re
m=re.search(r'text="(Allow|ALLOW)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',u)
if m: sh('input tap %d %d'%((int(m[2])+int(m[4]))//2,(int(m[3])+int(m[5]))//2)); sleep(2)
js("goTab('home')"); sleep(2); shot('2.png')
js("goTab('listen')"); sleep(3); shot('3.png')
js("document.getElementById('qDDb').click()"); sleep(2); shot('4.png'); js("document.getElementById('qDDb').click();setSheikh('husary');playSurah('husary',18,true);pExp()"); sleep(8); shot('5.png')
js("stopPlay();closeQuran();openRem()"); sleep(2); js("remTest()"); sleep(2); shot('6.png'); js("closeRem()")
sh('cmd statusbar expand-notifications'); sleep(3); shot('7.png')
for e in EXC: print('EXC|',e)
print('DONE')
