package pp.ua.yamanclean;

import android.content.Context;
import android.net.Uri;
import androidx.media3.datasource.*;
import androidx.media3.exoplayer.hls.playlist.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** Opt-in backend smoke through the exact private-build DataSource and parser; no decoder/UI. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
public class LiveSmokeTest {
    @Test public void allStagedSourcesPassRealGateAndMediaDataSource() throws Exception {
        Assume.assumeTrue(Boolean.getBoolean("yaman.live.smoke"));
        Context context=RuntimeEnvironment.getApplication(); List<LiveGate.Entry> entries=LiveGate.load(context);assertFalse(entries.isEmpty());
        ExecutorService work=Executors.newFixedThreadPool(5);LiveGate gate=new LiveGate();List<Future<String>> pending=new ArrayList<>();
        try {for(LiveGate.Entry e:entries)pending.add(work.submit(()->inspect(e,gate)));List<String> lines=new ArrayList<>();lines.add("Private QA backend smoke (device decoder not run); "+java.time.Instant.now());for(Future<String> next:pending)lines.add(next.get(60,TimeUnit.SECONDS));File out=new File(System.getProperty("yaman.visual.dir"),"live-backend-smoke.txt");out.getParentFile().mkdirs();Files.write(out.toPath(),lines,StandardCharsets.UTF_8);assertFalse(lines.toString(),lines.stream().anyMatch(s->s.startsWith("FAIL")));} finally{work.shutdownNow();}
    }
    static String inspect(LiveGate.Entry e,LiveGate gate){try{
        if(!gate.allows(e))throw new IOException("No current exact directory permission entry, or unreadable directory");
        DataSource.Factory factory=LocalMedia.providerFactory(e);Uri base=Uri.parse(e.stream);HlsPlaylistParser parser=new HlsPlaylistParser();
        HlsMultivariantPlaylist master=(HlsMultivariantPlaylist)parser.parse(base,new ByteArrayInputStream(load(factory,base,0,64*1024,false)));int count=0;
        for(HlsMultivariantPlaylist.Variant variant:master.variants){HlsMediaPlaylist media=(HlsMediaPlaylist)parser.parse(variant.url,new ByteArrayInputStream(load(factory,variant.url,0,64*1024,false)));if(media.segments.isEmpty())throw new IOException("No segments");HlsMediaPlaylist.Segment s=media.segments.get(Math.max(0,media.segments.size()-2));Uri ts=Uri.parse(java.net.URI.create(variant.url.toString()).resolve(s.url).toString());byte[] sample=load(factory,ts,0,188,true);if(sample.length!=188||sample[0]!=0x47)throw new IOException("Expected MPEG-TS packet");count++;}
        if(count==0)throw new IOException("No variants");return "PASS\t"+e.name+"\t"+count+" variant playlist(s) and media packet checked\t"+(e.directory?"current directory match":"direct first-party path");
    }catch(Exception e1){return "FAIL\t"+e.name+"\t"+e1.getClass().getSimpleName()+": "+e1.getMessage();}}
    static byte[] load(DataSource.Factory factory,Uri url,long pos,int max,boolean fixed) throws IOException {DataSource source=factory.createDataSource();DataSpec.Builder request=new DataSpec.Builder().setUri(url).setPosition(pos);if(fixed)request.setLength(max);try{source.open(request.build());ByteArrayOutputStream b=new ByteArrayOutputStream();byte[] buf=new byte[4096];while(b.size()<max){int n=source.read(buf,0,Math.min(buf.length,max-b.size()));if(n==-1)break;if(n>0)b.write(buf,0,n);}return b.toByteArray();}finally{source.close();}}
}
