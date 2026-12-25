package pp.ua.yamanclean;

/**
 * ملف Catalog: نموذج القناة والمصدر (Feed)، والفلترة بالمفضلة/القسم/الدولة/البحث، والترتيب.
 */

import java.util.*;

final class Catalog {
    static final String ALL="عينات محلية", FAV="المفضلة", RECENT="آخر مشاهدة", LIVE="بث مباشر";
    static final String SECTION="section", COUNTRY="country", COMPANY="company";
    static final String UNKNOWN="غير محدد";
    static final String[] TOPICS={"أخبار","منوّعات","ثقافة","رياضة","تعليم","طبيعة"};
    static final String[] COUNTRIES={"اليمن","السعودية","الأردن","مصر","المغرب","عُمان"};
    static final String[] LATIN={"News","Mix","Culture","Sports","Learning","Nature"};
    static final String[] LATIN_COUNTRY={"Yemen","Saudi Arabia","Jordan","Egypt","Morocco","Oman"};
    static final String HLS="asset:///fixture/master.m3u8", VTT="asset:///fixture/captions.vtt", REPLAY="asset:///fixture/sample_variety.mp4";
    static final class Feed {
        final String name, uri; final boolean adaptive; final LiveGate.Entry external;
        Feed(String n,String u,boolean a){if(!pathAllowed(u))throw new IllegalArgumentException("Only embedded QA assets allowed");name=n;uri=u;adaptive=a;external=null;}
        Feed(LiveGate.Entry entry){name=entry.serverName;uri=entry.stream;adaptive=true;external=entry;}
    }
    static final class Channel {
        final String id,title,english,topic,country,latinCountry,company,aliases; final List<Feed> sources; final boolean replay; final LiveGate.Entry live;
        Channel(int n,int c,List<Feed> s){id="qa-"+(n+1);title="عينة "+TOPICS[c]+" "+arabic(n+1);english="Demo "+LATIN[c]+" "+(n+1);topic=TOPICS[c];country=COUNTRIES[(n/6+c)%6];latinCountry=LATIN_COUNTRY[(n/6+c)%6];company="";aliases="";sources=Collections.unmodifiableList(s);replay=n%3!=1;live=null;}
        Channel(LiveGate.Entry entry,List<Feed> feeds){id="live:"+entry.channelId;title=entry.name;english=entry.name;topic=entry.category;country=entry.country;latinCountry=entry.language;company=entry.company;aliases=entry.aliases;sources=Collections.unmodifiableList(new ArrayList<>(feeds));replay=false;live=entry;}
    }
    static List<Channel> fixtures(){List<Channel> list=new ArrayList<>(); for(int i=0;i<36;i++){
        int c=i%6;
        Feed adaptive=new Feed("المصدر الأساسي",HLS,true), alternate=new Feed("المصدر البديل","asset:///fixture/sample_"+(c%3==0?"news":c%3==1?"variety":"culture")+".mp4",false);
        List<Feed> sources=i==0?Arrays.asList(new Feed("اختبار فشل المصدر","asset:///fixture/missing-qa.mp4",false),new Feed("المصدر البديل",HLS,true),new Feed("مصدر محلي ثالث",alternate.uri,false)):i%5==0?Collections.singletonList(adaptive):Arrays.asList(adaptive,alternate);
        list.add(new Channel(i,c,sources));
    } return Collections.unmodifiableList(list);}
    /** Group the loaded servers by channel id (first-seen order); each channel keeps all its servers as feeds. */
    static List<Channel> live(List<LiveGate.Entry> entries){
        LinkedHashMap<String,List<LiveGate.Entry>> byId=new LinkedHashMap<>();
        for(LiveGate.Entry e:entries){List<LiveGate.Entry> group=byId.get(e.channelId);if(group==null){group=new ArrayList<>();byId.put(e.channelId,group);}group.add(e);}
        List<Channel> out=new ArrayList<>();
        for(List<LiveGate.Entry> group:byId.values()){List<Feed> feeds=new ArrayList<>();for(LiveGate.Entry e:group)feeds.add(new Feed(e));out.add(new Channel(group.get(0),feeds));}
        return out;
    }
    static boolean pathAllowed(String value){return value!=null&&value.matches("asset:///fixture/[A-Za-z0-9_-]+\\.[a-z0-9]+")&&!value.contains("..");}
    static String dimensionValue(Channel c,String dimension){
        if(COMPANY.equals(dimension))return c.company==null?"":c.company;
        if(COUNTRY.equals(dimension))return c.country==null?"":c.country;
        return c.topic==null?"":c.topic;
    }
    /** Packs shown in the rail for one dimension: every distinct value across live and sample channels, in channel order. */
    static List<String> packValues(List<Channel> all,String dimension){
        LinkedHashSet<String> values=new LinkedHashSet<>();
        for(Channel c:all){String v=dimensionValue(c,dimension);if(!v.isEmpty()&&!UNKNOWN.equals(v))values.add(v);}
        // 0.3.15: ترتيب الباقات أبجدياً (أقسام/دول) بدل ترتيب ورودها في الملف
        java.util.List<String> sorted=new ArrayList<>(values);
        final java.text.Collator ar=java.text.Collator.getInstance(new Locale("ar"));
        ar.setStrength(java.text.Collator.PRIMARY);
        sorted.sort(ar::compare);
        return sorted;
    }
    static boolean matches(Channel c,String q){return norm(c.title+" "+c.english+" "+c.topic+" "+c.country+" "+c.latinCountry+" "+c.company+" "+c.aliases).contains(q);}
    static List<Channel> filter(List<Channel> all,String selected,boolean countries,String query,Set<String> saved,List<String> recent){return filter(all,selected,countries?COUNTRY:SECTION,query,saved,recent);}
    static List<Channel> filter(List<Channel> all,String selected,String dimension,String query,Set<String> saved,List<String> recent){
        List<Channel> result=new ArrayList<>(); String q=norm(query);
        for(Channel c:all){
            boolean include;
            if(selected.equals(LIVE))include=c.live!=null;
            else if(selected.equals(FAV))include=saved.contains(c.id);
            else if(selected.equals(RECENT))include=recent.contains(c.id);
            else if(selected.equals(ALL))include=c.live==null;
            else include=dimensionValue(c,dimension).equals(selected);
            if(include&&(q.isEmpty()||matches(c,q)))result.add(c);
        }
        // 0.3.15: ترتيب أبجدي عربي حسب اسم القناة (الأرقام واللاتيني يتخلطون حسب لوحة المفاتيح)
        if(selected.equals(RECENT)){result.sort(Comparator.comparingInt(c->recent.indexOf(c.id)));}
        else{
            final java.text.Collator ar=java.text.Collator.getInstance(new Locale("ar"));
            ar.setStrength(java.text.Collator.PRIMARY);
            result.sort((a,b)->a.title==null?1:(b.title==null?-1:ar.compare(a.title,b.title)));
        }
        return result;}
    static String norm(String t){String u=t.trim().replaceAll("[\\p{Mn}ـ]","").replaceAll("[أإآٱ]","ا").replace('ى','ي').toLowerCase(Locale.ROOT);for(int i=0;i<10;i++)u=u.replace((char)('٠'+i),(char)('0'+i));return u;}
    static String arabic(int n){String s=""+n;for(int j=0;j<10;j++)s=s.replace((char)('0'+j),(char)('٠'+j));return s;}
    static String[] guide(Channel c){return new String[]{"موجز "+c.topic,"نافذة "+c.topic,"جولة "+c.topic};}
    /** 0.3.0 saved live ids were "live:<stream>"; 0.3.1 ids are "live:<channelId>". Map the old ones so favorites and history survive the update. */
    static Set<String> migrateIds(Collection<String> old,List<Channel> all){
        Set<String> out=new LinkedHashSet<>();
        for(String id:old){
            if(id==null||id.isEmpty())continue;
            if(!id.startsWith("live:")){out.add(id);continue;}
            boolean found=false;
            for(Channel c:all){if(c.live==null||!c.live.channelId.equals(id.substring(5)))continue;out.add(c.id);found=true;break;}
            if(found)continue;
            String stream=id.substring(5);
            for(Channel c:all){
                if(c.live==null)continue;
                for(Feed f:c.sources)if(f.external!=null&&stream.equals(f.uri)){out.add(c.id);found=true;break;}
                if(found)break;
            }
        }
        return out;
    }
}
