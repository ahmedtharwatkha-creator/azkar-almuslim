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



start(); sleep(40); conn(); alerts_off(); js("var a=document.getElementById('adhAsk');a&&a.remove();1")
check('V=82', js("window.LQ_V")==82, js("window.LQ_V"))
js("setSheikh('husary',null)")
for n in (1,2,18,112):
    js("stopPlay();playSurah('husary',%d,false)"%n); ok,d=waitplay('au',60)
    if not ok: ok=js("document.getElementById('au').ended") is True
    check('ختمة الإذاعة سورة %d'%n, ok, d+' dur=%s src=%s'%(js("document.getElementById('au').duration"),js("decodeURIComponent(document.getElementById('au').currentSrc)")))
js("stopPlay();playSurah('husary',2,true);pExp()"); waitplay('au',60); js("qSpeed();qSpeed();qSpeed()"); sleep(3)
a=js("document.getElementById('au').currentTime"); sleep(5); b=js("document.getElementById('au').currentTime")
check('السرعة 3x في التطبيق', js("document.getElementById('au').playbackRate")==3 and b-a>11, '%s->%s'%(a,b))
for e in EXC: print('EXC|',e)
print('DONE')
