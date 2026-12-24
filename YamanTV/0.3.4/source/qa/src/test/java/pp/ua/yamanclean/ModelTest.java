package pp.ua.yamanclean;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;

public class ModelTest {
 @Test public void catalog36StableIds(){List<Catalog.Channel> a=Catalog.fixtures();assertEquals(36,a.size());Set<String> seen=new HashSet<>();for(Catalog.Channel c:a){assertTrue(seen.add(c.id));assertFalse(c.sources.isEmpty());assertTrue(c.title.startsWith("عينة"));}assertEquals(36,seen.size());}
 @Test public void arabicLatinAndCountrySearch(){List<Catalog.Channel> a=Catalog.fixtures();Set<String> s=new HashSet<>();List<String> r=new ArrayList<>();assertEquals(6,Catalog.filter(a,Catalog.ALL,false,"اخبار",s,r).size());assertEquals(1,Catalog.filter(a,Catalog.ALL,false,"News 31",s,r).size());assertEquals(1,Catalog.filter(a,Catalog.ALL,false,"News ٣١",s,r).size());assertEquals(6,Catalog.filter(a,"عُمان",true,"",s,r).size());assertEquals(6,Catalog.filter(a,Catalog.ALL,false,"Oman",s,r).size());}
 @Test public void historyOrderingAndFavorites(){List<Catalog.Channel> a=Catalog.fixtures();List<Catalog.Channel> r=Catalog.filter(a,Catalog.RECENT,false,"",Collections.emptySet(),Arrays.asList("qa-8","qa-2"));assertEquals("qa-8",r.get(0).id);assertEquals("qa-2",r.get(1).id);assertEquals(1,Catalog.filter(a,Catalog.FAV,false,"",Collections.singleton("qa-4"),Collections.emptyList()).size());}
 @Test public void blockedFeedPaths(){for(String u:new String[]{"https://example.invalid/anything.m3u8","file:///fixture/a.mp4","asset:///fixture/../keys.mp4","asset:///fixture/a.mp4?unsafe=1","asset:///fixture/a%2fkeys.mp4","asset:///assets/a.mp4"})assertFalse(Catalog.pathAllowed(u));assertTrue(Catalog.pathAllowed(Catalog.HLS));}
 @Test public void timeoutIsEightSecondsPerSource(){Switcher s=new Switcher();s.choose(0,3,100);long first=s.attempt;assertFalse(s.timeout(first,8099));assertTrue(s.timeout(first,8100));assertEquals(1,s.index);long next=s.attempt;assertFalse(s.timeout(next,16099));assertTrue(s.timeout(next,16100));assertEquals(2,s.index);assertTrue(s.timeout(s.attempt,24100));assertEquals(Switcher.Phase.ERROR,s.phase);}
 @Test public void fatalSwitchesImmediatelyOldFrameIgnored(){Switcher s=new Switcher();s.choose(0,2,100);long old=s.attempt;assertTrue(s.onError(old,101));assertEquals(1,s.index);assertFalse(s.firstFrame(old));assertFalse(s.onError(old,103));assertTrue(s.firstFrame(s.attempt));assertEquals(Switcher.Phase.PLAYING,s.phase);}
 @Test public void postRenderBufferDoesNotRotate(){Switcher s=new Switcher();s.choose(0,2,0);assertTrue(s.firstFrame(s.attempt));s.onBuffer(s.attempt,true,false);assertEquals(Switcher.Phase.BUFFERING,s.phase);assertFalse(s.timeout(s.attempt,15000));assertEquals(0,s.index);}
 @Test public void manualAndTerminalSingleSource(){Switcher s=new Switcher();s.choose(1,2,100);assertEquals(1,s.index);assertTrue(s.onError(s.attempt,101));assertEquals(Switcher.Phase.ERROR,s.phase);long current=s.attempt;s.clear();assertFalse(s.firstFrame(current));assertEquals(Switcher.Phase.IDLE,s.phase);}
}
