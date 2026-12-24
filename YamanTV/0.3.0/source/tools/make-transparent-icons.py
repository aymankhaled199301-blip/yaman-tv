from pathlib import Path
from PIL import Image, ImageDraw, ImageFont
from scipy import ndimage as nd
import numpy as np
import argparse
from launcher_white import white_tile

parser=argparse.ArgumentParser(description='Derive transparent in-app and Android launcher artwork from the approved original 2048 JPG.')
parser.add_argument('original',type=Path)
parser.add_argument('--res',type=Path,default=Path(__file__).resolve().parents[1]/'src/main/res')
parser.add_argument('--previews',type=Path)
args=parser.parse_args()
res=args.res
original=np.asarray(Image.open(args.original).convert('RGB'),dtype=np.float32)
assert original.shape==(2048,2048,3)
value=original.max(axis=2)
labels,_=nd.label(value>=24)
areas=np.bincount(labels.ravel()); areas[0]=0
shape=nd.binary_closing(areas[labels]>=40,iterations=1)
solid=nd.distance_transform_edt(shape)>=2.4
_,closest=nd.distance_transform_edt(~solid,return_indices=True)
base=value[tuple(closest)]
near=nd.distance_transform_edt(~shape)<=4
alpha=np.zeros_like(value,dtype=np.float32)
edge=near & (value>5) & ~solid
alpha[edge]=np.clip(value[edge]/np.maximum(24,base[edge]),0,1)
alpha[solid]=1
under=alpha>0
rgb=np.zeros_like(original);rgb[under]=np.clip(np.rint(original[under]/alpha[under,None]),0,255)
rgba=np.dstack((rgb,np.rint(alpha*255))).astype(np.uint8)
master=Image.fromarray(rgba,'RGBA')
mark=master.crop(master.getchannel('A').getbbox())


def put(image, size, edge_height=None, radius=None):
    w,h=size; ar=mark.width/mark.height
    height=min(h,w/ar) if edge_height is None else min(edge_height,h,w/ar)
    if radius is not None:
        yy,xx=np.nonzero(np.array(mark.getchannel('A'))>=10)
        reach=np.hypot(xx-(mark.width-1)/2,yy-(mark.height-1)/2).max()
        height=min(height,(radius-1)*mark.height/reach)
    scaled=mark.resize((max(1,round(height*ar)),max(1,round(height))),Image.Resampling.LANCZOS)
    result=Image.new('RGBA',size,(0,0,0,0));result.alpha_composite(scaled,((w-scaled.width)//2,(h-scaled.height)//2));return result


def write(rel, im):
    out=res/rel;out.parent.mkdir(parents=True,exist_ok=True);im.save(out,optimize=True)
    low,high=im.getchannel('A').getextrema();assert (low,high)==(0,255),rel
    assert all(im.getpixel(pt)[3]==0 for pt in [(0,0),(im.width-1,0),(0,im.height-1),(im.width-1,im.height-1)]),rel
    return im

brand=write('drawable-nodpi/yaman_logo_alpha.png',put(mark,(512,512),488))
layer=write('drawable-nodpi/yaman_icon_foreground.png',put(mark,(432,432),260,132))
splash=write('drawable-nodpi/yaman_splash_mark.png',put(mark,(576,576),415,192))
for qualifier,px in [('mdpi',96),('hdpi',144),('xhdpi',192),('xxhdpi',288),('xxxhdpi',384)]:
    legacy=write(f'mipmap-{qualifier}/ic_yaman_tv.png',white_tile(put(mark,(px,px),px*.91),False))
    rounded=write(f'mipmap-{qualifier}/ic_yaman_tv_round.png',white_tile(put(mark,(px,px),px*.9,px*.48),True))

banner=Image.new('RGBA',(320,180),(0,0,0,0));banner.alpha_composite(put(mark,(144,174),164),(5,3))
font_en='/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf'
font_ar='/usr/share/fonts/truetype/noto/NotoSansArabic-Regular.ttf'
font_ar_bold='/usr/share/fonts/truetype/noto/NotoSansArabic-Bold.ttf'
b=ImageDraw.Draw(banner);b.text((233,86),'YAMAN TV',font=ImageFont.truetype(font_en,23),anchor='mm',fill=(255,246,225,255),stroke_width=1,stroke_fill=(23,28,37,255));b.text((233,119),'يمان تي في',font=ImageFont.truetype(font_ar_bold,16),anchor='mm',direction='rtl',fill=(255,195,125,255),stroke_width=1,stroke_fill=(23,28,37,255));write('drawable-nodpi/yaman_tv_banner.png',banner)
check=Image.new('RGBA',master.size,(0,0,0,255));check.alpha_composite(master)
rendered=np.array(check,dtype=np.float32)[:,:,:3]
assert np.array_equal(rendered[solid],original[solid]);print('Opaque artwork pixels unchanged:',int(solid.sum())); print('Source and transparent mark composited on original black, mean absolute RGB delta:',float(np.abs(rendered-original).mean()));print('Semi-transparent edge pixels:',int(((alpha>0)&(alpha<1)).sum()))
if args.previews:
    args.previews.mkdir(parents=True,exist_ok=True)
    for tag,bg,ink,support in [('light',(248,245,239),(33,35,40),(84,86,94)),('dark',(14,22,31),(245,240,231),(168,180,190))]:
        canvas=Image.new('RGBA',(760,880),(*bg,255));d=ImageDraw.Draw(canvas)
        d.text((710,57),'شعار يمان تي في بخلفية شفافة',font=ImageFont.truetype(font_ar_bold,34),anchor='rt',direction='rtl',fill=ink)
        d.text((710,119),'معاينة على سطح '+('فاتح' if tag=='light' else 'داكن'),font=ImageFont.truetype(font_ar,20),anchor='rt',direction='rtl',fill=support)
        def panel(asset,xy,wh,label):
            img=asset.copy();img.thumbnail(wh,Image.Resampling.LANCZOS);x,y=xy;canvas.alpha_composite(img,(x+(wh[0]-img.width)//2,y+(wh[1]-img.height)//2));d.text((x+wh[0]//2,y+wh[1]+17),label,font=ImageFont.truetype(font_ar_bold,22),anchor='mt',direction='rtl',fill=ink)
        panel(brand,(425,160),(256,248),'داخل التطبيق');panel(rounded,(75,160),(256,248),'أيقونة الجوال الدائرية');
        panel(splash,(425,465),(256,238),'علامة بدء التشغيل');panel(banner,(55,465),(296,238),'لافتة التلفزيون');
        d.line((49,775,711,775),fill=(*support,255),width=1)
        d.text((711,817),'هذه معاينة للأصول؛ شكل القناع ولون الخلفية في النظام قد يختلفان.',font=ImageFont.truetype(font_ar,17),anchor='rt',direction='rtl',fill=support)
        canvas.convert('RGB').save(args.previews/f'yaman-alpha-{tag}.png',optimize=True)
