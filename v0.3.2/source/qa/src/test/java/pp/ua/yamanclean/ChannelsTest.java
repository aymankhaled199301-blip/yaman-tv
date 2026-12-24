package pp.ua.yamanclean;

import android.content.Context;
import org.json.JSONException;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.*;

import static org.junit.Assert.*;

/** 0.3.1: channels.json schema, merged servers, dead-channel drop, ordering and the three filter dimensions. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
public class ChannelsTest {
    /** Two channels; the first has two servers. The second is the only one without section country/company values filled for the company filter. */
    static final String TWO =
        "{\"schema\":1,\"channels\":["
        +"{\"id\":\"one\",\"name\":\"قناة تجربة\",\"aliases\":[\"Test TV\"],\"section\":\"أخبار\",\"country\":\"اليمن\",\"company\":\"Alpha\",\"language\":\"ar\",\"provider\":\"https://a.example/\",\"live_page\":\"https://a.example/live\",\"directory_required\":false,\"flash\":false,\"technical_demo\":false,\"servers\":[{\"name\":\"a.example\",\"stream\":\"https://a.example/hls/stream.m3u8\"},{\"name\":\"a2.example\",\"stream\":\"https://a2.example/hls/stream.m3u8\"}]},"
        +"{\"id\":\"two\",\"name\":\"Second\",\"section\":\"رياضة\",\"country\":\"\",\"company\":\"\",\"language\":\"en\",\"provider\":\"https://b.example/\",\"live_page\":\"https://b.example/live\",\"servers\":[{\"name\":\"b.example\",\"stream\":\"https://b.example/live/master.m3u8\"}]}"
        +"]}";

    @Test public void oneChannelKeepsEveryServerAsAFeed() throws Exception {
        List<LiveGate.Entry> entries=LiveGate.parse(TWO);
        assertEquals(3,entries.size());
        List<Catalog.Channel> live=Catalog.live(entries);
        assertEquals(2,live.size());
        Catalog.Channel one=live.get(0);
        assertEquals("live:one",one.id);assertEquals("قناة تجربة",one.title);
        assertEquals("أخبار",one.topic);assertEquals("اليمن",one.country);assertEquals("Alpha",one.company);assertEquals("ar",one.latinCountry);
        assertEquals(2,one.sources.size());assertEquals("a.example",one.sources.get(0).name);assertEquals("a2.example",one.sources.get(1).name);
        assertTrue(one.sources.get(0).adaptive);assertNotNull(one.sources.get(0).external);
        assertNotNull(one.live);assertEquals("one",one.live.channelId);assertFalse(one.replay);
        assertEquals(1,live.get(1).sources.size());
    }

    @Test public void anyInvalidServerRejectsTheWholeFile(){
        String[] bad={
            TWO.replace("https://a2.example/hls/stream.m3u8","http://a2.example/hls/stream.m3u8"),
            TWO.replace("https://a2.example/hls/stream.m3u8","https://a2.example/other/stream.m3u8"),
            TWO.replace("https://a2.example/hls/stream.m3u8","https://a.example/hls/stream.m3u8"),
            TWO.replace("https://a2.example/hls/stream.m3u8","https://a2.example/hls/stream.m3u8?x=1"),
            TWO.replace("\"schema\":1","\"schema\":2"),
            TWO.replace("\"provider\":\"https://b.example/\"","\"provider\":\"http://b.example/\"")
        };
        for(String document:bad){
            try{LiveGate.parse(document);fail("must reject: "+document);}catch(JSONException expected){}
        }
    }

    @Test public void channelWithoutServersIsDroppedNotFatal(){
        String dead=TWO.replace("{\"name\":\"b.example\",\"stream\":\"https://b.example/live/master.m3u8\"}","");
        try{
            List<LiveGate.Entry> entries=LiveGate.parse(dead);
            assertEquals(2,entries.size());
            assertEquals(1,Catalog.live(entries).size());
        }catch(JSONException e){fail("a channel with no servers is a removed channel, not a bad file: "+e.getMessage());}
    }

    @Test public void bundledChannelListIsCuratedAndOrderedBySection(){
        Context ctx=RuntimeEnvironment.getApplication();
        List<LiveGate.Entry> entries=LiveGate.load(ctx);
        assertFalse(entries.isEmpty());
        List<Catalog.Channel> live=Catalog.live(entries);
        assertTrue(live.size()>=290);
        Set<String> ids=new HashSet<>();
        for(Catalog.Channel c:live){
            assertTrue(ids.add(c.id));
            assertFalse(c.sources.isEmpty());
            assertFalse("section",c.topic.isEmpty());
            assertFalse("country",c.country.isEmpty());
            assertFalse("company",c.company.isEmpty());
        }
        assertEquals("live:elyssa-tv",live.get(0).id);
        List<String> order=Arrays.asList("أخبار","رياضة","قنوات دينية","أطفال","وثائقيات","أفلام ومسلسلات","ثقافة","تعليم","منوّعات","طبيعة","طبيعة واسترخاء","تقنية وثقافة","ثقافة ومجتمع","أفلام كلاسيكية","موسيقى ورسوم","قنوات محلية","بث تجريبي مباشر");
        int last=-1,nl=0;
        for(Catalog.Channel c:live){
            int rank=order.indexOf(c.topic);assertTrue("unknown section "+c.topic,rank>=0);
            assertTrue("sections are ordered",rank>=last);last=rank;
            if("هولندا".equals(c.country)){nl++;assertEquals("قنوات محلية",c.topic);}
        }
        assertEquals(3,nl);
    }

    @Test public void filtersBySectionCountryAndCompanyAndSearchMatchesAliases(){
        Context ctx=RuntimeEnvironment.getApplication();
        List<Catalog.Channel> live=Catalog.live(LiveGate.load(ctx));
        assertTrue(Catalog.filter(live,"أخبار",Catalog.SECTION,"",Collections.emptySet(),Collections.emptyList()).size()>=28);
        assertEquals(3,Catalog.filter(live,"قنوات محلية",Catalog.SECTION,"",Collections.emptySet(),Collections.emptyList()).size());
        assertEquals(3,Catalog.filter(live,"هولندا",Catalog.COUNTRY,"",Collections.emptySet(),Collections.emptyList()).size());
        assertEquals(1,Catalog.filter(live,"Elyssa TV",Catalog.COMPANY,"",Collections.emptySet(),Collections.emptyList()).size());
        assertEquals(1,Catalog.filter(live,Catalog.LIVE,Catalog.SECTION,"عليسة",Collections.emptySet(),Collections.emptyList()).size());
        assertEquals(1,Catalog.filter(live,Catalog.LIVE,Catalog.SECTION,"The Sprawl",Collections.emptySet(),Collections.emptyList()).size());
        assertTrue(Catalog.filter(live,Catalog.LIVE,Catalog.COUNTRY,"تونس",Collections.emptySet(),Collections.emptyList()).size()>=1);
        assertEquals(1,Catalog.filter(live,Catalog.LIVE,Catalog.SECTION,"Bellingham",Collections.emptySet(),Collections.emptyList()).size());
        assertTrue(Catalog.filter(live,Catalog.LIVE,Catalog.SECTION,"",Collections.emptySet(),Collections.emptyList()).size()>=290);
        assertTrue(Catalog.packValues(live,Catalog.COMPANY).contains("Elyssa TV"));
        assertTrue(Catalog.packValues(live,Catalog.COUNTRY).contains("هولندا"));
        assertFalse(Catalog.packValues(live,Catalog.COMPANY).contains("غير محدد"));
    }

    @Test public void zeroThreeZeroLiveFavoritesAndHistoryMigrate(){
        Context ctx=RuntimeEnvironment.getApplication();
        List<Catalog.Channel> live=Catalog.live(LiveGate.load(ctx));
        Set<String> old=new LinkedHashSet<>(Arrays.asList("live:https://tv.elyssatv.com/live/master.m3u8","live:https://live.retrostrange.com/hls/stream.m3u8","qa-3","live:https://gone.example/hls/stream.m3u8"));
        Set<String> migrated=Catalog.migrateIds(old,live);
        assertTrue(migrated.contains("live:elyssa-tv"));
        assertTrue(migrated.contains("live:retrostrange-tv"));
        assertTrue(migrated.contains("qa-3"));
        assertEquals(3,migrated.size());
        assertTrue(Catalog.migrateIds(Collections.singleton("live:elyssa-tv"),live).contains("live:elyssa-tv"));
    }
}
