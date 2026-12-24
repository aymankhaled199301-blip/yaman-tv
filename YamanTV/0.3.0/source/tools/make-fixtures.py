from pathlib import Path
from PIL import Image, ImageDraw
import subprocess
root=Path(__file__).resolve().parents[1]/'src/main/assets/fixture'
root.mkdir(parents=True,exist_ok=True)
palettes={'news':(26,171,129),'variety':(174,106,60),'culture':(111,128,227)}
for name,(r,g,b) in palettes.items():
    out=root/f'sample_{name}.mp4'
    with subprocess.Popen(['ffmpeg','-hide_banner','-loglevel','error','-y','-f','rawvideo','-pixel_format','rgb24','-video_size','640x360','-framerate','24','-i','-','-c:v','libx264','-profile:v','baseline','-pix_fmt','yuv420p','-movflags','+faststart',str(out)],stdin=subprocess.PIPE) as p:
        for t in range(144):
            im=Image.new('RGB',(640,360),(10,20,21)); x=ImageDraw.Draw(im)
            for y in range(360):
                k=y/360
                x.line((0,y,640,y),fill=(int(8+r*k*.16),int(15+g*k*.18),int(18+b*k*.2)))
            for j in range(7):
                u=595-j*63; v=24+j*33; dx=(t+j*14)%144
                x.rounded_rectangle((u-133-dx,v,u-dx,v+98),24,width=2,outline=(r//2+j*3,g//2+j*3,b//2+j*4))
            x.ellipse((105+t,145,180+t,220),fill=(r,g,b))
            x.polygon(((132+t,164),(132+t,201),(158+t,183)),fill=(13,26,21))
            p.stdin.write(im.tobytes())
        p.stdin.close(); assert p.wait()==0
