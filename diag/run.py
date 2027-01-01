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
    png=subprocess.run(['adb','exec-out','screencap','-p'],capture_output=True).stdout; print('PNG|%s|%s'%(n,base64.b64encode(png).decode()))
def info(n,v): print('INFO|%s|%s'%(n,str(v)[:600]),flush=True)
def geofix():
    for i in range(6): adb('emu','geo','fix','39.17','21.54'); sleep(1)
OPEN="[...document.querySelectorAll('.show,.open')].map(e=>e.id).join(',')"
sh('cmd alarm set-timezone Asia/Riyadh'); geofix()
start(); sleep(40); conn(); alerts_off()
shot('first.png')
info('first-run', js(OPEN))
js("var y=document.getElementById('adhYes');y&&y.click();1"); geofix(); sleep(5); geofix(); sleep(15)
check('أول مرة «فعّل الأذان»: الموقع بيتحدد لوحده', js("!!localStorage.getItem('lq_loc')"), js("localStorage.getItem('lq_loc')"))
info('geo', js("new Promise(r=>navigator.geolocation.getCurrentPosition(p=>r('ok '+p.coords.latitude),e=>r('err '+e.code+' '+e.message),{timeout:15000}))"))
info('geo-perm', sh('dumpsys package %s | grep LOCATION'%P).replace('\n',' '))
js("closeAdhan()"); sleep(2)
js("openAdhan()"); sleep(2); js("adhLocate()"); geofix(); sleep(20)
check('زرار «حدد موقعي» في الأذان', js("!!localStorage.getItem('lq_loc')"), js("localStorage.getItem('lq_loc')+' | '+__al.join()")); js("__al.length=0;closeAdhan()")
start('-S'); sleep(15); conn(); alerts_off()
info('after-restart', js(OPEN)); shot('home.png')
check('شريط «ثبّت على الشاشة الرئيسية» مش ظاهر جوه التطبيق', js("var b=document.getElementById('instBar');!b||!b.offsetParent&&getComputedStyle(b).display==='none'"), js("(document.getElementById('instBar')||{}).innerText"))
js("document.querySelector('button[data-t=mushaf]').click()"); sleep(4); check('زرار تحت «المصحف»', cls('mushafView') is True); js("closeMushaf();goTab('home')")
js("openNoor()"); sleep(2); info('noor-open', js(OPEN)); key(4,3); check('الرجوع من «السبحة»', cls('noorModal','show') is False and P in focus(), js(OPEN)+' '+focus())
js("goTab('home');document.querySelector('button[data-t=hadith]').click()"); sleep(4); info('hadith-tab', js(OPEN)); shot('hadith.png')
key(4,3); info('hadith-back', js(OPEN)); js("try{hdClose()}catch(e){};goTab('home')")
js("openRem()"); sleep(2); shot('rem.png'); js("var c=document.getElementById('rE_morning');if(!c.checked)c.click();remSaveUi();remToggle()"); sleep(3)
info('rem', js("document.getElementById('remSt').textContent")); 
check('تنبيهات الأذكار بتتفعّل', 'مش بيدعم' not in str(js("document.getElementById('remSt').textContent")), js("document.getElementById('remSt').textContent+' | Notification='+('Notification' in window)"))
js("closeRem()")
info('push', js("[...document.querySelectorAll('[onclick^=\"pushToggle\"]')].filter(e=>e.offsetParent).map(e=>e.parentElement.innerText).join(' / ')"))
b=js("var x=[...document.querySelectorAll('[onclick^=\"pushToggle\"]')].find(e=>e.offsetParent);if(x){x.click();new Promise(r=>setTimeout(()=>r(x.parentElement.innerText+' | '+__al.join()),5000))}else 'none'"); info('push-after', b)
js("__al.length=0;goTab('home');hmCopy()"); sleep(2); info('copy', js("document.querySelector('.wrap').innerText.match(/.{0,20}(اتنسخ|تم النسخ|انسخ).{0,20}/)?.[0]"))
js("openRem();remIcs()"); sleep(4); f=focus(); check('ملف التقويم للتنبيهات', P not in f, f); 
if P not in focus(): key(4,3)
js("closeRem();hmShare()"); sleep(6); f=focus(); info('hmShare', f+' '+str(js(OPEN)))
if P not in focus(): key(4,3)
js("try{closeShare()}catch(e){}")
for e in EXC: print('EXC|',e)
print('DONE')
