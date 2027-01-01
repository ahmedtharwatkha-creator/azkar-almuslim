import subprocess,json,time,urllib.request,websocket
P='com.la3allak.tarda.test'
def adb(*a): return subprocess.run(['adb',*a],capture_output=True,text=True).stdout
def start():
    adb('shell','am','force-stop',P); adb('shell','am','start','-n',P+'/com.la3allak.tarda.MainActivity'); time.sleep(20)
    pid=adb('shell','pidof',P).strip(); adb('forward','tcp:9222','localabstract:webview_devtools_remote_'+pid)
    t=[x for x in json.load(urllib.request.urlopen('http://127.0.0.1:9222/json')) if x['type']=='page'][0]
    return websocket.create_connection(t['webSocketDebuggerUrl'],suppress_origin=True,timeout=60)
n=[0]
def js(ws,e):
    n[0]+=1; ws.send(json.dumps({'id':n[0],'method':'Runtime.evaluate','params':{'expression':e,'returnByValue':True,'awaitPromise':True,'userGesture':True}}))
    while True:
        m=json.loads(ws.recv())
        if m.get('id')==n[0]: return m['result'].get('result',{}).get('value',m['result'])
HOOK="""window.L=[];var t0=Date.now(),r=document.getElementById('rad');function g(s){L.push((Date.now()-t0)+' '+s)}
['play','playing','pause','ended','waiting','stalled','error','emptied','abort'].forEach(function(n){r.addEventListener(n,function(){g(n+' rs='+r.readyState+' ns='+r.networkState+(r.error?' err='+r.error.code+' '+r.error.message:'')+' src='+r.currentSrc)})});
var c=window.__lqCmd;window.__lqCmd=function(a,b){g('APPCMD '+a);return c(a,b)};1"""
ws=start()
for i in range(40):
    if js(ws,"!!document.getElementById('rad')&&!!window.radPlay") is True: break
    if i==20: js(ws,'location.reload()')
    time.sleep(5)
    ws.close(); 
    t=[x for x in json.load(urllib.request.urlopen('http://127.0.0.1:9222/json')) if x['type']=='page'][0]; ws=websocket.create_connection(t['webSocketDebuggerUrl'],suppress_origin=True,timeout=60)
print('LOADED',i,js(ws,"[location.href,document.readyState,document.body.innerText.slice(0,200)]"))
print('PING',adb('shell','ping','-c','2','stream.radiojar.com'))
print('CSP',js(ws,"var m=document.createElement('meta');m.httpEquiv='Content-Security-Policy';m.content='upgrade-insecure-requests';document.head.appendChild(m);1"))
print('UA',js(ws,'navigator.userAgent'),'V',js(ws,'window.LQ_V'))
for k in ['eg','sa']:
    adb('logcat','-c')
    print('HOOK',js(ws,'(function(){'+HOOK.replace(';1',';return 1')+'})()') if k=='eg' else js(ws,'L.length=0'))
    js(ws,"goTab('radio');radPlay('%s')"%k); time.sleep(30)
    print('=== RADIO',k,js(ws,"[document.getElementById('radSt').textContent,document.getElementById('rad').paused,document.getElementById('rad').currentTime]"))
    print('\n'.join(js(ws,'L')))
    a=adb('shell','dumpsys','audio'); i=a.find('Audio Focus stack'); print(a[i:i+1500])
    print('\n'.join([l for l in adb('logcat','-d').splitlines() if any(w in l for w in ('chromium','AudioFocus','MediaFocus','cr_Media','MediaPlayer'))][-40:]))
    js(ws,"radPlay('%s')"%k); time.sleep(3)
time.sleep(90)
print('CACHES',js(ws,"caches.keys().then(ks=>Promise.all(ks.map(k=>caches.open(k).then(c=>c.keys()).then(x=>k+':'+x.length))))"))
print('SW',js(ws,"!!navigator.serviceWorker.controller"))
adb('shell','svc','wifi','disable'); adb('shell','svc','data','disable'); time.sleep(5)
ws=start()
print('=== OFFLINE',js(ws,"[navigator.onLine,location.href,document.title,!!document.getElementById('bnav'),document.body.innerText.slice(0,300)]"))
