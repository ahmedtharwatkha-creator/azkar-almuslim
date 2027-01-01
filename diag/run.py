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

def t_open():
    check('البرنامج بيفتح والصفحة بتحمّل', js("document.readyState")=='complete', js("'V='+window.LQ_V+' UA='+navigator.userAgent.slice(-10)"))
    check('النسخة على الموبايل هي آخر تحديث (80)', js("window.LQ_V")==80, js("window.LQ_V"))
    check('رسالة «نزّل الجديد» مش بتظهر في 1.6', js("!document.getElementById('apkUpd')"))
    ask=js("!!document.getElementById('adhAsk')")
    check('أول مرة: سؤال تفعيل الأذان بيظهر', ask, js("(document.getElementById('adhAsk')||{}).innerText"))
    js("var a=document.getElementById('adhAsk');a&&a.remove();1")
def t_nav():
    for t,cond in [('adhkar',"!document.body.classList.contains('vhome')"),('mushaf',"!!document.querySelector('#mushafView.open')"),('listen',"!!document.querySelector('#audioView.open,#quranView.open')"),('hadith',"!!document.querySelector('#riyadView.open,#buView.open,#hdSheet.show,#moreSheet.show,#hdOpenAsk.show')"),('radio',"!!document.querySelector('#radioView.open')"),('more',"!!document.querySelector('#moreSheet.show')"),('home',"document.body.classList.contains('vhome')")]:
        js("document.querySelector('[data-t=\"%s\"]').click()"%t); sleep(2)
        extra=js("[...document.querySelectorAll('.open,.show')].map(e=>e.id).join(',')+' | '+document.body.className")
        check('زرار تحت «%s»'%t, js(cond) is True, extra)
    js("goTab('home')")
def t_adhkar():
    cats=js("[...document.querySelectorAll('.chp')].map(e=>e.textContent.trim())"); bad=[];counts=[]
    for i,n in enumerate(cats):
        r=js("goCat(%d);new Promise(r=>setTimeout(()=>{var v=[...document.querySelectorAll('[onclick^=\"inc(\"]')].filter(e=>e.offsetParent);r({n:v.length,txt:document.querySelector('.wrap').innerText.length,img:[...document.images].filter(x=>x.offsetParent&&x.complete&&!x.naturalWidth).length})},900))"%i)
        counts.append('%s=%s'%(n,r.get('n') if isinstance(r,dict) else r))
        if not isinstance(r,dict) or r['txt']<200 or r['img']: bad.append('%s %s'%(n,r))
    check('أقسام الأذكار كلها (%d) بتفتح وفيها محتوى'%len(cats), len(cats)>=20 and not bad, bad or ', '.join(counts))
    js("goCat(0)"); sleep(1)
    r=js("var b=[...document.querySelectorAll('[onclick^=\"inc(\"]')].find(e=>e.offsetParent);var c=b.closest('[id]');var before=b.parentElement.innerText;b.click();[before.slice(-80),b.parentElement.innerText.slice(-80)]")
    check('عدّاد الذكر بيزيد لما تضغط', isinstance(r,list) and r[0]!=r[1], r)
    js("goTab('home')")
    r=js("var a=document.querySelector('.hm-now,.hm-card').innerText;hmNext();a.length"); check('«ذكر تاني» في الرئيسية', 'JSERR' not in str(r), r)
def t_tasbeeh():
    js("openNoor()"); sleep(1); a=js("document.getElementById('noorModal').innerText"); js("for(var i=0;i<5;i++)tsTap()"); b=js("document.getElementById('noorModal').innerText")
    check('السبحة بتعدّ', cls('noorModal','show') is True and a!=b); js("tsReset();closeNoor()")
def t_look():
    js("stToggle()"); sleep(1); a=js("getComputedStyle(document.body).fontSize+document.documentElement.style.cssText+document.body.style.cssText+(document.getElementById('fzv')||{}).textContent")
    js("fz(1);fz(1)"); sleep(1); b=js("getComputedStyle(document.body).fontSize+document.documentElement.style.cssText+document.body.style.cssText+(document.getElementById('fzv')||{}).textContent")
    check('تكبير الخط', a!=b, js("document.getElementById('fzv').textContent")); js("fz(0);stToggle()")
def t_mushaf():
    js("goTab('mushaf')"); sleep(5)
    st="({p:mBase(),len:document.getElementById('mStage').innerText.length,img:[...document.querySelectorAll('#mStage img')].map(i=>i.naturalWidth),svg:document.querySelectorAll('#mStage svg').length})"
    a=js(st); check('المصحف بيعرض الصفحة', isinstance(a,dict) and (a['len']>100 or any(a['img']) or a['svg']), a)
    js("mStep(1)"); sleep(3); b=js(st); check('تقليب صفحة المصحف', isinstance(b,dict) and b['p']!=a['p'], b)
    js("mJump(300)"); sleep(4); c=js(st); check('الانتقال لصفحة 300', isinstance(c,dict) and c['p'] in (299,300) and (c['len']>100 or any(c['img']) or c['svg']), c)
    js("mSheet(1,0)"); sleep(2); check('فهرس المصحف', js("document.getElementById('mSheet').innerText.length>300") is True); js("mSheet(0);closeMushaf();goTab('home')")
def t_quran():
    js("goTab('listen')"); sleep(3)
    check('قائمة الاستماع', js("(document.querySelector('#audioView.open,#quranView.open')||{innerText:''}).innerText.length>100") is True)
    for k in ['alafasy','husary','sudais','shuraim','muaiqly','hudhaify','ghamdi','minshawi']:
        js("stopPlay();setSheikh('%s',null);playSurah('%s',112,false)"%(k,k)); sleep(1)
        ok,d=waitplay('au',25); 
        if not ok: ok=js("document.getElementById('au').ended") is True
        check('تلاوة الشيخ '+str(js("SHEIKH_NAMES['%s']"%k)), ok, d+' '+str(js("document.getElementById('au').currentSrc")))
    js("setSheikh('alafasy',null);playSurah('alafasy',2,true)"); ok,d=waitplay('au'); check('تشغيل سورة البقرة', ok, d)
    js("pToggle()"); sleep(2); check('إيقاف مؤقت', js("document.getElementById('au').paused") is True); js("pToggle()"); ok,d=playing('au'); check('تكملة بعد الإيقاف', ok, d)
    key(3,8); ok,d=playing('au'); check('القرآن بيكمّل والبرنامج في الخلفية', ok, d)
    n=sh('dumpsys notification --noredact | grep -A3 "pkg=%s" | head -20'%P); ms=sh('dumpsys media_session | grep -B3 -A12 "%s" | grep -E "state=|package=" | head'%P)
    check('أزرار التشغيل في الإشعارات', P in n and P in ms, ms.strip()[:200])
    key(127,3); check('إيقاف من السماعة/شاشة القفل', js("document.getElementById('au').paused") is True)
    key(126,3); ok,d=playing('au'); check('تشغيل من السماعة/شاشة القفل', ok, d)
    start(); 
    sh('am broadcast -n %s/.Diag --es do rec'%P); sleep(4); dur=js("document.getElementById('au').paused"); sleep(11); ok,d=playing('au')
    check('القرآن يقف وقت التسجيل ويرجع بعده', dur is True and ok, 'أثناء=%s بعد=%s'%(dur,d))
    js("stopPlay();closeAudio&&closeAudio();closeQuran();goTab('home')")
def t_twl():
    js("twOpen()"); sleep(8); n=js("document.getElementById('twView').innerText.length")
    js("twPlay(0)"); ok,d=waitplay('au'); check('تلاوات متنوعة', ok, 'len=%s %s %s'%(n,d,js("document.getElementById('au').currentSrc"))); js("stopPlay();twClose();goTab('home')")
def t_radio():
    js("goTab('radio')"); sleep(2)
    for k,b,n in [('eg','radEG','مصر'),('sa','radSA','السعودية')]:
        js("radPlay('%s')"%k); ok,d=waitplay('rad',40); check('إذاعة القرآن '+n, ok, d)
    key(3,8); ok,d=playing('rad'); check('الإذاعة بتكمّل في الخلفية', ok, d); start()
    js("radPlay('sa')"); sleep(3); check('إيقاف الإذاعة', js("document.getElementById('rad').paused") is True); js("closeRadio();goTab('home')")
def t_hadith():
    js("openRiyad()"); sleep(10); n=js("document.getElementById('riBody').innerText.length"); check('رياض الصالحين بيفتح', isinstance(n,int) and n>300, n)
    js("riBab(1)"); sleep(3); m=js("document.getElementById('riBody').innerText.slice(0,80)"); check('فتح باب في رياض الصالحين', len(str(m))>30 and 'JSERR' not in str(m), m); js("closeRiyad()")
    js("openBukhari()"); sleep(12); n=js("document.getElementById('buView').innerText.length"); check('صحيح البخاري بيفتح', isinstance(n,int) and n>300, n); js("closeBukhari();goTab('home')")
def t_more():
    js("goTab('more')"); sleep(2)
    for i in range(js("document.querySelectorAll('[onclick^=\"mtab(\"]').length") or 0):
        n=js("document.querySelectorAll('[onclick^=\"mtab(\"]')[%d].click();document.getElementById('moreSheet').innerText.length"%i); sleep(1)
        check('تبويب «المزيد» رقم %d'%(i+1), isinstance(n,int) and n>50, n)
    js("closeMore()")
    js("openShare()"); sleep(1); check('نافذة المشاركة', cls('shModal','show') is True)
    js("navigator.share({title:'t',text:'تجربة',url:'https://example.com'})"); sleep(4); f=focus(); check('المشاركة بتفتح قائمة أندرويد', 'Chooser' in f or 'Resolver' in f or 'intentresolver' in f, f)
    key(4,3); js("closeShare()")
def t_adhan():
    js("openAdhan()"); sleep(2); n=js("document.querySelectorAll('input[name=adhV]').length")
    check('قائمة المؤذنين', n and n>=5, '%s مؤذن'%n)
    for k in js("[...document.querySelectorAll('input[name=adhV]')].map(e=>e.value)"):
        if k=='custom': continue
        js("adhPrev('%s')"%k); sleep(6); a=sh('dumpsys audio | grep -E "state:started" | head -5'); al=js("__al.splice(0).join()")
        check('سماع أذان المؤذن '+k, bool(a.strip()) and not al, al or a.strip()[:120]); js("closeAdhan();openAdhan()"); sleep(2)
    js("var c=document.getElementById('adhOn');if(!c.checked)c.click();1"); sleep(6)
    al=sh('dumpsys alarm | grep -E "%s" | head -8'%P); check('تفعيل الأذان بيظبط المنبّه', P in al, al.strip()[:200])
    t=js("document.getElementById('adhModal').innerText"); check('مواقيت الصلاة ظاهرة', 'الفجر' in str(t), str(t).replace('\n',' ')[:250])
    js("adhTest()"); sleep(10); s=sh('dumpsys activity services %s | grep -c AdhanService'%P).strip(); a=sh('dumpsys audio | grep -E "state:started" | head -3')
    check('زرار «جرّب الأذان»', s not in ('','0') and bool(a.strip()), 'service=%s %s'%(s,a.strip()[:100]))
    js("adhStop()"); sleep(4); s=sh('dumpsys activity services %s | grep -c "ServiceRecord.*AdhanService"'%P).strip(); check('زرار إيقاف الأذان', s in ('','0'), s)
    b=js("!!document.querySelector('[onclick^=\"adhPick\"]')&&document.querySelector('[onclick^=\"adhPick\"]').offsetParent!==null")
    if b is True:
        js("adhPick()"); sleep(5); f=focus(); check('اختيار صوت أذان من الموبايل', 'documentsui' in f, f); key(4,3)
        if P not in focus(): key(4,3)
    else: check('اختيار صوت أذان من الموبايل',False,'الزرار مش ظاهر')
    start(); js("closeAdhan()")
def t_widgets():
    for go,cond in [('eg',"!document.getElementById('rad').paused&&document.getElementById('radEG').classList.contains('on')"),('sa',"!document.getElementById('rad').paused&&document.getElementById('radSA').classList.contains('on')"),('morning',"document.querySelector('.chp.on').textContent.includes('الصباح')"),('evening',"document.querySelector('.chp.on').textContent.includes('المساء')"),('sleep',"document.querySelector('.chp.on').textContent.includes('النوم')"),('salah',"document.querySelector('.chp.on').textContent.includes('بعد الصلاة')"),('listen',"!!document.querySelector('#audioView.open,#quranView.open')"),('mushaf',"!!document.querySelector('#mushafView.open')")]:
        start('-a','lq.GO','--es','go',go); sleep(8); check('زرار الويدجت «%s»'%go, js(cond) is True)
    js("closeMushaf();goTab('home')")
    for do,f,name in [('png','widget.png','رسم ويدجت القرآن والأذكار'),('prayer','prayer.png','رسم ويدجت الصلاة')]:
        sh('am broadcast -n %s/.Diag --es do %s'%(P,do)); sleep(14)
        png=subprocess.run(['adb','exec-out','run-as',P,'cat','files/'+f],capture_output=True).stdout
        check(name, png[:4]==b'\x89PNG' and len(png)>8000, len(png)); print('PNG|%s|%s'%(f,base64.b64encode(png).decode()))
def t_back():
    for name,op,closed in [('السبحة',"openNoor()","!document.querySelector('#noorModal.show')"),('المصحف',"goTab('mushaf')","!document.querySelector('#mushafView.open')"),('الإذاعة',"goTab('radio')","!document.querySelector('#radioView.open')"),('الأذكار',"goTab('adhkar')","document.body.classList.contains('vhome')")]:
        js("goTab('home')"); js(op); sleep(2); key(4,3); check('زرار الرجوع من «%s»'%name, js(closed) is True and P in focus())
    js("goTab('home')"); sleep(1); key(4,3); u=ui(); check('الرجوع من الرئيسية بيسأل قبل الخروج', 'متأكد' in u)
    key(4,2); check('«لا» بتسيبك جوه البرنامج', P in focus(), focus())
def t_offline():
    sleep(20); sh('svc wifi disable; svc data disable'); sleep(5); sh('am force-stop '+P); start(); sleep(20); conn(); alerts_off()
    check('من غير نت: البرنامج بيفتح', js("window.LQ_V")==80, js("document.body.innerText.slice(0,60)"))
    n=js("goCat(0);new Promise(r=>setTimeout(()=>r([...document.querySelectorAll('[onclick^=\"inc(\"]')].filter(e=>e.offsetParent).length),1000))"); check('من غير نت: الأذكار', isinstance(n,int) and n>0, n)
    js("goTab('mushaf')"); sleep(6); a=js("({len:document.getElementById('mStage').innerText.length,img:[...document.querySelectorAll('#mStage img')].map(i=>i.naturalWidth),p:mBase()})"); check('من غير نت: المصحف (صفحة اتفتحت قبل كده)', isinstance(a,dict) and (a['len']>100 or any(a['img'])), a)
    js("closeMushaf();openRiyad()"); sleep(6); n=js("document.getElementById('riBody').innerText.length"); check('من غير نت: رياض الصالحين', isinstance(n,int) and n>300, n)
    sh('svc wifi enable; svc data enable'); sleep(12)
def t_fire():
    # يقدّم ساعة الموبايل لقبل الصلاة بدقيقة والبرنامج مقفول من الشاشة
    sh('am force-stop '+P) if False else None
    adb('root'); sleep(5)
    nxt=sh("cat /data/data/%s/shared_prefs/*.xml | grep 'name=\"next\"'"%P)
    import re
    m=re.search(r'value="(\d+)"',nxt)
    if not m: check('الأذان بيأذن في ميعاده',False,'مفيش منبّه: '+nxt); return
    key(3,2); sh('settings put global auto_time 0'); sh('date @%d'%(int(m.group(1))//1000-40)); sh('am broadcast -a android.intent.action.TIME_SET -p '+P); sleep(75)
    s=sh('dumpsys activity services %s | grep -c "ServiceRecord.*AdhanService"'%P).strip(); a=sh('dumpsys audio | grep -E "state:started" | head -3'); n=sh('dumpsys notification --noredact | grep "android.title=" | head -8')
    check('الأذان بيأذن في ميعاده (بعد تقديم الساعة)', s not in ('','0') and bool(a.strip()), 'service=%s %s | %s'%(s,a.strip()[:80],n.replace('\n',' ')[:150]))

sh('cmd alarm set-timezone Asia/Riyadh')
adb('emu','geo','fix','39.17','21.54')
start(); sleep(40); conn(); alerts_off()
for f in [t_open,t_nav,t_adhkar,t_tasbeeh,t_look,t_mushaf,t_quran,t_twl,t_radio,t_hadith,t_more,t_adhan,t_widgets,t_back,t_offline]:
    print('---',f.__name__,flush=True); section(f)
    try: js("1")
    except Exception: start(); conn(); alerts_off()
print('LOC|',js("localStorage.getItem('lq_loc')"))
for e in EXC: print('EXC|',e)
section(t_fire)
print('\n'.join(l for l in adb('logcat','-d').splitlines() if 'FATAL' in l or 'AndroidRuntime:' in l or 'ANR in '+P in l)[-3000:])
print('DONE')
