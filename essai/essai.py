import subprocess,time,re,os,xml.etree.ElementTree as ET
os.makedirs('essai/out',exist_ok=True); os.makedirs('m',exist_ok=True)
P='com.thousandlabs.tonedial'
def sh(c): return subprocess.run(c,shell=True,capture_output=True,text=True).stdout
def adb(c): return sh('adb shell '+repr(c) if False else "adb shell '%s'"%c)
log=open('essai/out/journal.txt','w')
def say(*a):
    t=' '.join(map(str,a)); print(t,flush=True); log.write(t+'\n'); log.flush()
def res(n,ok,d=''): say('OK   ' if ok else 'ECHEC',n,d)
def mk(name,sec,br,art,titre): sh(f'ffmpeg -y -f lavfi -i "sine=frequency=330:duration={sec}" -b:a {br}k -metadata artist="{art}" -metadata title="{titre}" "m/{name}.mp3"')
names=['Alpha','Bravo','Charlie','Delta','Echo','Foxtrot','Golf','Hotel','India','Juliet','Kilo','Lima','Mike','November','Oscar','Papa','Quebec','Romeo','Sierra','Tango','Uniform','Victor','Whisky','Xray','Yankee','Zulu']
for i,n in enumerate(names):
    mk(n+' un',60+i,64,'Artiste '+n,n+' un'); mk(n+' deux',90+i,64,'Artiste '+n,n+' deux')
mk('Rap God',363,128,'Eminem','Rap God'); mk('Rap God copie',363,64,'Eminem','Rap God'); mk('Aaa Podcast',1000,48,'Radio','Aaa Podcast')
sh('adb push m/. /sdcard/Music/'); adb('content call --uri content://media --method scan_volume --arg external_primary'); time.sleep(5)
adb('settings put global hide_error_dialogs 1'); time.sleep(30)
sh('adb install -r app/build/outputs/apk/release/app-release.apk')
for p in ['READ_MEDIA_AUDIO','POST_NOTIFICATIONS']: adb(f'pm grant {P} android.permission.{p}')
def nodes():
    for _ in range(4):
        adb('uiautomator dump /sdcard/u.xml'); x=sh('adb exec-out cat /sdcard/u.xml')
        try: return [n.attrib for n in ET.fromstring(x).iter('node')]
        except Exception: time.sleep(1)
    return []
def box(n): return list(map(int,re.findall(r'\d+',n['bounds'])))
def find(t,exact=False):
    for n in nodes():
        for k in ('text','content-desc'):
            if (n.get(k)==t) if exact else (t in n.get(k,'')): return n
def tapn(n): a=box(n); adb(f'input tap {(a[0]+a[2])//2} {(a[1]+a[3])//2}'); time.sleep(1.2)
def tap(t,exact=False,scroll=0):
    for i in range(scroll+1):
        n=find(t,exact)
        if n: tapn(n); return True
        if i<scroll: adb('input swipe 540 1700 540 900 300'); time.sleep(.8)
    res('trouver « %s »'%t,False); shot('manque-'+re.sub(r'\W+','_',t)); return False
c=[0]
def shot(n): c[0]+=1; sh(f'adb exec-out screencap -p > essai/out/{c[0]:02d}-{n}.png')
def back(n=1):
    for _ in range(n): adb('input keyevent 4'); time.sleep(.9)
def pos():
    d=adb('dumpsys media_session'); i=d.find(P); d=d[i:]
    m=re.search(r'state=PlaybackState \{state=(\w+)[^,]*, position=(-?\d+).*?speed=([\d.]+), updated=(\d+)',d)
    if not m: return None,None
    up=float(adb('cat /proc/uptime').split()[0])*1000
    playing='3' in m[1] or 'PLAYING' in m[1]
    return (int(m[2])+(up-int(m[4]) if playing else 0))/1000,playing
adb(f'am start -n {P}/.MainActivity'); time.sleep(8); shot('accueil')
tap('Essayer gratuitement'); time.sleep(5); shot('titres')
# défilement rapide
adb('input swipe 500 1700 500 700 200'); shot('poignee')
sh("adb shell 'input swipe 500 700 500 1700 100; input swipe 500 700 500 1700 100; sleep 1; input swipe 500 1700 500 700 200; sleep 1; (input swipe 1062 818 1062 1600 4000 &) ; sleep 3; screencap -p /sdcard/d.png; sleep 3'"); sh('adb pull /sdcard/d.png essai/out/00-poignee-tenue.png'); shot('defilement')
tap('Artiste',scroll=0) if False else None
# titre long : reprise
adb(f'am force-stop {P}'); adb(f'am start -n {P}/.MainActivity'); time.sleep(5)
tap('Aaa Podcast'); time.sleep(3)
tap('Radio',exact=True) if False else None
n=[x for x in nodes() if x.get('text')=='Aaa Podcast'][-1]; tapn(n); shot('lecteur')
def seek(f):
    a=[box(x) for x in nodes() if 'SeekBar' in x.get('class','')]
    if not a: res('barre de lecture',False); return
    a=a[0]; adb(f'input tap {int(a[0]+(a[2]-a[0])*f)} {(a[1]+a[3])//2}'); time.sleep(1.5)
seek(.5); p,_=pos(); res('avance au milieu',400<p<600,p); time.sleep(7)
back(); tap('Alpha deux'); time.sleep(3); tap('Aaa Podcast'); time.sleep(3); p,_=pos(); res('reprise du titre long',p and 400<p<620,p); shot('reprise')
# boucle A-B
n=[x for x in nodes() if x.get('text')=='Aaa Podcast'][-1]; tapn(n)
tap('A-B',exact=True); a0,_=pos(); time.sleep(4); tap('appuyez pour B'); b0,_=pos(); shot('boucle')
v=[]
for _ in range(10): v.append(pos()[0]); time.sleep(1.5)
res('boucle A-B',max(v)<=b0+1.5 and min(v)>=a0-3,[round(x) for x in v]); tap('Boucle'); time.sleep(8); res('boucle arrêtée',pos()[0]>b0,(pos()[0],b0))
back()
# début et fin
tap('Alpha un'); time.sleep(2); n=[x for x in nodes() if x.get('text')=='Alpha un'][-1]; tapn(n); seek(.3); time.sleep(1)
tap('Options'); shot('menu'); tap('Début et fin de lecture',scroll=2); time.sleep(1); shot('decoupe')
m=[x for x in nodes() if x.get('text')=='Maintenant']; p0=pos()[0]
if m: tapn(m[0])
for _ in range(4): tap('Fin : une seconde plus tôt')
shot('decoupe2'); tap('Enregistrer'); time.sleep(1); shot('apres-enregistrer'); p1=pos()[0]; time.sleep(6) if p1<40 else None; adb('input tap 314 1962'); time.sleep(1); p=pos()[0]; res('retour au début choisi',p>=p0-1 and p<p0+8,(p,p0))
seek(.8); time.sleep(12); shot('apres-fin'); res('fin choisie : titre suivant',find('Alpha un') is None or pos()[0]<30,pos())
back()
# recherche et versions
tap('Rechercher'); time.sleep(1); adb('input text rap'); time.sleep(2); shot('recherche'); adb('input keyevent 111'); time.sleep(1)
for w in ['Options']: tap(w)
tap('Autres versions en ligne',scroll=2); time.sleep(8); shot('versions')
k=find('Remix (') or find('Autre interprète (') or find('Live (')
res('versions trouvées',k is not None)
if k: tapn(k); shot('versions-filtre'); 
l=[x for x in nodes() if '·' in x.get('text','')]
if l: tapn(l[-1]); shot('version-choisie'); back()
back(2)
# playlists intelligentes
adb(f'am force-stop {P}'); adb(f'am start -n {P}/.MainActivity'); time.sleep(5)
for _ in range(7):
    if find('Playlists intelligentes'.upper()) or find('PLAYLISTS AUTOMATIQUES'): break
    adb('input swipe 900 1200 150 1200 200'); time.sleep(1)
for _ in range(3):
    if find('PLAYLISTS INTELLIGENTES'): break
    adb('input swipe 540 1700 540 1000 300'); time.sleep(1)
adb('input swipe 540 1700 540 1100 300'); time.sleep(1); shot('playlists'); tap('Créer',exact=True); time.sleep(1); shot('criteres')
e=[x for x in nodes() if 'EditText' in x.get('class','')]
if len(e)>1:
    tapn(e[1]); adb('input text eminem,artiste%salpha'); time.sleep(1); adb('input keyevent 111'); time.sleep(1)
res('critères : 4 titres',find('4 titres correspondent') is not None); shot('criteres2'); tap('Enregistrer'); time.sleep(1); shot('playlists2')
if tap('Contient'): time.sleep(1); shot('intelligente'); res('contenu',find('Rap God') is not None); back()
# réglages, doublons
for _ in range(3):
    if find('Menu',True): break
    back()
tap('Menu',exact=True)
if find('Réglages'): tap('Réglages')
time.sleep(1); tap('Titres en double',scroll=4); time.sleep(1); shot('doublons'); res('meilleure copie',find('Garder la meilleure copie (MP3, 12') is not None)
tap('Garder la meilleure copie ('); shot('doublon-confirmer'); tap('Supprimer',exact=True); time.sleep(2); shot('doublon-android')
n=find('Allow',True) or find('Autoriser')
if n: tapn(n); time.sleep(4)
res('doublon supprimé',find('Aucun doublon') is not None); shot('doublons2'); back()
tap('Playlists intelligentes',scroll=12); shot('reglages')
crash=sh('adb logcat -d -b crash'); open('essai/out/crash.txt','w').write(crash); res('aucun plantage',P not in crash)
adb('logcat -d') ; say('FIN')
