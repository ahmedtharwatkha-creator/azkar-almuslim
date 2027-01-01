import subprocess,json,time,urllib.request,websocket,base64
P='com.la3allak.tarda'
def adb(*a): return subprocess.run(['adb',*a],capture_output=True,text=True).stdout
def start(*extra):
    adb('shell','am','start','-n',P+'/.MainActivity',*extra); time.sleep(8)
def conn():
    pid=adb('shell','pidof',P).strip(); adb('forward','tcp:9222','localabstract:webview_devtools_remote_'+pid)
    t=[x for x in json.load(urllib.request.urlopen('http://127.0.0.1:9222/json')) if x['type']=='page'][0]
    return websocket.create_connection(t['webSocketDebuggerUrl'],suppress_origin=True,timeout=60)
def js(e):
    ws=conn(); ws.send(json.dumps({'id':1,'method':'Runtime.evaluate','params':{'expression':e,'returnByValue':True,'userGesture':True}}))
    while True:
        m=json.loads(ws.recv())
        if m.get('id')==1: ws.close(); return m['result'].get('result',{}).get('value',m['result'])
def bc(do): adb('shell','am','broadcast','-n',P+'/.Diag','--es','do',do)
ST="JSON.stringify({radio:!document.getElementById('rad').paused,quran:!!document.getElementById('au')&&!document.getElementById('au').paused,tab:document.getElementById('radioView').classList.contains('open')})"
adb('emu','geo','fix','39.17','21.54')
start(); time.sleep(40)
for where in ['eg','morning','sleep','listen','mushaf','sa']:
    start('-a','lq.GO','--es','go',where); time.sleep(8)
    print('GO',where,js(ST),js("(document.querySelector('.chp.on')||{}).textContent+' | quran='+!!document.querySelector('#quranView.open')+' mushaf='+!!document.querySelector('#mushafView.open')"))
def back(): adb('shell','input','keyevent','4'); time.sleep(3)
V="JSON.stringify(['radioView','quranView','mushafView','noorModal','moreSheet','adhModal'].filter(i=>{var e=document.getElementById(i);return e.classList.contains('open')||e.classList.contains('show')}))+' home='+document.body.classList.contains('vhome')"
js("goTab('mushaf')"); time.sleep(2); print('BACK0',js(V))
for n in (1,2,3):
    back(); print('BACK%d'%n,js(V),'dialog=',('أنت هتخرج' in (adb('shell','uiautomator','dump','/sdcard/u.xml') and adb('shell','cat','/sdcard/u.xml'))))
back()
js("goTab('radio');document.getElementById('radEG').classList.contains('on')||radPlay('eg')"); time.sleep(15)
print('BEFORE',js(ST)); bc('rec'); time.sleep(4)
print('DURING',js(ST)); time.sleep(12)
print('AFTER',js(ST))
bc('png'); time.sleep(5)
png=subprocess.run(['adb','exec-out','run-as',P,'cat','files/widget.png'],capture_output=True).stdout
print('PNG',base64.b64encode(png).decode())
bc('prayer'); time.sleep(12)
print('PRAYER',base64.b64encode(subprocess.run(['adb','exec-out','run-as',P,'cat','files/prayer.png'],capture_output=True).stdout).decode())
print('\n'.join(l for l in adb('logcat','-d').splitlines() if 'LQDIAG' in l or 'FATAL' in l or 'AndroidRuntime' in l)[-3000:])
