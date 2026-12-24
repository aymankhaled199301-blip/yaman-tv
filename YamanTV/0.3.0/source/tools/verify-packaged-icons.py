import sys,subprocess,re,zipfile,io,numpy as np
from PIL import Image
apk,aapt=sys.argv[1:]

def dump(*args): return subprocess.check_output([aapt,'dump',*args,apk],text=True)
raw=dump('resources'); sections={}; ids={}
for match in re.finditer(r'^    resource (\S+) (\S+)\s*\n((?:^      .*\n|^        .*\n)*)',raw,re.M):
    addr,name,body=match.groups();sections[name]=body;ids[name]=addr
pngs=('drawable/yaman_logo_alpha','drawable/yaman_icon_foreground','drawable/yaman_splash_mark','drawable/yaman_tv_banner','mipmap/ic_yaman_tv','mipmap/ic_yaman_tv_round')
manifest=dump('xmltree','--file','AndroidManifest.xml');
manifest_links={'icon':'mipmap/ic_yaman_tv','roundIcon':'mipmap/ic_yaman_tv_round','banner':'drawable/yaman_tv_banner','theme':'style/Theme.YamanTv'}
for name,r in manifest_links.items(): assert re.search(r'android:'+name+r'\([^)]*\)=@'+ids[r],manifest),(name,r)
assert 'drawable/yaman_launch_window' in sections['style/Theme.YamanTv'] and 'drawable/yaman_splash_mark' in sections['style/Theme.YamanTv']
assert 'drawable/yaman_original' not in ids
style=sections['style/Theme.YamanTv'];assert '#ff0c151c' in style
assert sum('android.intent.category.LAUNCHER' in l for l in manifest.splitlines())==1 and sum('android.intent.category.LEANBACK_LAUNCHER' in l for l in manifest.splitlines())==1
print('Compiled manifest links verified: normal, round, TV banner and both startup theme variants. Opaque original JPEG is absent from the APK resource index.')
with zipfile.ZipFile(apk) as archive:
    checked=0
    for resource in pngs:
        png_defs=re.findall(r'\(([^)]*)\) \(file\) (\S+) type=PNG',sections[resource]);assert png_defs,resource
        if resource.startswith('mipmap/'):
            assert len(png_defs)==5
            x=re.findall(r'\(anydpi-v26\) \(file\) (\S+) type=XML',sections[resource]);assert len(x)==1
            shape=dump('xmltree','--file',x[0]);assert 'E: adaptive-icon' in shape and 'E: background' in shape and '@0x0106000b' in shape and ('@'+ids['drawable/yaman_icon_foreground']) in shape
        for cfg,path in png_defs:
            image=Image.open(io.BytesIO(archive.read(path))); alpha=np.array(image.convert('RGBA'))[:,:,3]
            assert alpha.min()==0 and alpha.max()==255 and np.any((alpha>0)&(alpha<255)),resource
            assert not any((alpha[0,0],alpha[-1,0],alpha[0,-1],alpha[-1,-1])), resource
            if resource=='drawable/yaman_tv_banner': assert image.size==(320,180)
            if resource.startswith('mipmap/'):
                assert image.convert('RGBA').getpixel((image.width//2,1))==(255,255,255,255),resource
                if cfg=='xhdpi': assert min(image.size)>=160
            for name,rad in [('drawable/yaman_icon_foreground',132),('drawable/yaman_splash_mark',192)]:
                if resource==name:
                    yy,xx=np.nonzero(alpha>=10);maxr=np.hypot(xx-(image.width-1)/2,yy-(image.height-1)/2).max();assert maxr<=rad+1,(name,maxr)
            checked+=1
            print(resource,cfg,f'{image.width}×{image.height}',int((alpha==0).sum()),'alpha-zero pixels, transparent corners and antialias')
    assert checked==14,checked
    print('14 compiled PNGs checked. Adaptive regular/round use white; legacy tiles have a white interior and transparent outer corners. Splash icon has alpha; system window uses opaque brand-neutral color.')
