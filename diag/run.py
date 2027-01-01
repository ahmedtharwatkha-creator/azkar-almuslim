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




def info(n,v): print('INFO|%s|%s'%(n,str(v)[:600]),flush=True)
def notes(): return sh('dumpsys notification --noredact | grep -E "android.title=|android.text=" | head -20').replace('\n',' ')
def advance(t):
    sh('settings put global auto_time 0'); sh('date @%d'%t); sh('am broadcast -a android.intent.action.TIME_SET -p '+P)
def pref(f,k):
    m=re.search(r'name="%s" value="(\d+)"'%k,sh('cat /data/data/%s/shared_prefs/%s.xml'%(P,f))); return int(m.group(1)) if m else None
import re
sh('cmd alarm set-timezone Asia/Riyadh'); start(); sleep(40); conn(); alerts_off()
check('V=84 و 1.7', js("window.LQ_V")==84 and 'LQApp/1.7' in js("navigator.userAgent"))
js("var y=document.getElementById('adhYes');y&&y.click();1"); sleep(6)
u=ui(); check('رسالة توفير البطارية بتظهر', 'ما يتأخرش' in u, '')
if 'ما يتأخرش' in u:
    m=re.search(r'text="تمام"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',u)
    if m: x=(int(m[1])+int(m[3]))//2; y=(int(m[2])+int(m[4]))//2; sh('input tap %d %d'%(x,y)); sleep(4)
    info('battery-screen', focus()); u2=ui(); m=re.search(r'text="(Allow|ALLOW|سماح)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',u2)
    if m: sh('input tap %d %d'%((int(m[2])+int(m[4]))//2,(int(m[3])+int(m[5]))//2)); sleep(3)
    check('استثناء البطارية اتفعل', P in sh('dumpsys deviceidle whitelist'))
start(); js("closeAdhan()"); sleep(12)
check('سؤال أذكار الإشعارات بيظهر', js("!!document.getElementById('dhkAsk')"))
js("document.getElementById('dhkYes').click()"); sleep(4)
n=pref('lq_dhikr','next'); check('ميعاد الذكر اللي جاي اتظبط', bool(n), n)
al=sh('dumpsys alarm | grep -A4 -E "Next alarm clock|lq.ADHAN_FIRE|lq.DHIKR_FIRE" | head -40'); info('alarms', ' / '.join(l.strip() for l in al.splitlines() if P in l or 'clock' in l.lower()))
check('الأذان متظبط كمنبّه حقيقي', P in sh('dumpsys alarm | grep -A6 "Next alarm clock"'), '')
js("openRem()"); sleep(1); js("remTest()"); sleep(4); t=notes(); check('زرار «تجربة تنبيه الآن»', 'وقت الذكر' in t, t[:200]); js("closeRem()")
sh('cmd notification cancel_all 2>/dev/null; service call notification 1 s16 %s >/dev/null 2>&1'%P)
adb('root'); sleep(5)
# الشاشة مقفولة والموبايل نايم
sh('am force-stop-none 2>/dev/null'); key(3,2); key(223,3); sh('dumpsys battery unplug'); info('idle', sh('dumpsys deviceidle force-idle').strip())
n=pref('lq_dhikr','next'); advance(n//1000-20); sleep(100)
t=notes(); check('الذكر بيوصل والشاشة مقفولة', 'وقت الذكر' in t or 'أذكار' in t, t[:250])
n2=pref('lq_dhikr','next'); check('بيظبط اللي بعده لوحده (متكرر)', bool(n2) and n2>n, '%s -> %s'%(n,n2))
a=pref('lq_adhan','next'); advance(a//1000-40); sh('dumpsys deviceidle force-idle'); sleep(70)
s=sh('dumpsys activity services %s | grep -c "ServiceRecord.*AdhanService"'%P).strip(); pl=sh('dumpsys audio | grep -E "state:started" | head -2')
check('الأذان في ميعاده والشاشة مقفولة', s not in ('','0') and bool(pl.strip()), 'service=%s %s'%(s,notes()[:150]))
for e in EXC: print('EXC|',e)
print('DONE')
