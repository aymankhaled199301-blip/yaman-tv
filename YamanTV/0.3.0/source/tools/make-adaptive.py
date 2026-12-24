from pathlib import Path
import subprocess as sp
project=Path(__file__).resolve().parents[1]
source=project/'src/main/assets/fixture/sample_variety.mp4'
root=project/'src/main/assets/fixture'
root.mkdir(parents=True,exist_ok=True)
def run(*args):
    sp.run(['ffmpeg','-hide_banner','-loglevel','error','-y',*map(str,args)],check=True,cwd=root)
for tag,size,bw in [('low','320:180','180k'),('high','640:360','410k')]:
    run('-stream_loop',2,'-i',source,'-t',18,'-an','-vf',f'scale={size}','-c:v','libx264','-profile:v','baseline','-pix_fmt','yuv420p','-b:v',bw,'-maxrate',bw,'-bufsize','820k','-g',48,'-sc_threshold',0,'-hls_time',2,'-hls_list_size',0,'-hls_playlist_type','vod','-hls_segment_filename',f'{tag}-%02d.ts',f'{tag}.m3u8')
for lang,hz in [('ar',440),('en',554)]:
    run('-f','lavfi','-i',f'sine=frequency={hz}:sample_rate=48000','-t',18,'-af','volume=0.18','-c:a','aac','-b:a','64k','-hls_time',2,'-hls_list_size',0,'-hls_playlist_type','vod','-hls_segment_filename',f'{lang}-%02d.ts',f'{lang}.m3u8')
(root/'captions.vtt').write_text('WEBVTT\n\n00:00:00.100 --> 00:00:08.750\nترجمة محلية للتجربة\n\n00:00:09.000 --> 00:00:16.900\nتبديل المسارات داخل المشغّل\n',encoding='utf-8')
(root/'master.m3u8').write_text('''#EXTM3U
#EXT-X-VERSION:3
#EXT-X-INDEPENDENT-SEGMENTS
#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="demo-audio",NAME="Arabic test tone",LANGUAGE="ar",DEFAULT=YES,AUTOSELECT=YES,URI="ar.m3u8"
#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="demo-audio",NAME="English test tone",LANGUAGE="en",DEFAULT=NO,AUTOSELECT=YES,URI="en.m3u8"
#EXT-X-STREAM-INF:BANDWIDTH=270000,AVERAGE-BANDWIDTH=245000,RESOLUTION=320x180,CODECS="avc1.42c00c,mp4a.40.2",AUDIO="demo-audio"
low.m3u8
#EXT-X-STREAM-INF:BANDWIDTH=530000,AVERAGE-BANDWIDTH=480000,RESOLUTION=640x360,CODECS="avc1.42c01e,mp4a.40.2",AUDIO="demo-audio"
high.m3u8
''',encoding='utf-8')
