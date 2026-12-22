package pp.ua.yamanclean;

import java.util.*;

final class Catalog {
    static final String ALL="عينات محلية", FAV="المفضلة", RECENT="آخر مشاهدة", LIVE="بث مباشر";
    static final String[] TOPICS={"أخبار","منوّعات","ثقافة","رياضة","تعليم","طبيعة"};
    static final String[] COUNTRIES={"اليمن","السعودية","الأردن","مصر","المغرب","عُمان"};
    static final String[] LATIN={"News","Mix","Culture","Sports","Learning","Nature"};
    static final String[] LATIN_COUNTRY={"Yemen","Saudi Arabia","Jordan","Egypt","Morocco","Oman"};
    static final String HLS="asset:///fixture/master.m3u8", VTT="asset:///fixture/captions.vtt", REPLAY="asset:///fixture/sample_variety.mp4";
    static final class Feed {
        final String name, uri; final boolean adaptive; final LiveGate.Entry external;
        Feed(String n,String u,boolean a){if(!pathAllowed(u))throw new IllegalArgumentException("Only embedded QA assets allowed");name=n;uri=u;adaptive=a;external=null;}
        Feed(LiveGate.Entry entry){name=entry.name;uri=entry.stream;adaptive=true;external=entry;}
    }
    static final class Channel {
        final String id,title,english,topic,country,latinCountry; final List<Feed> sources; final boolean replay; final LiveGate.Entry live;
        Channel(int n,int c,List<Feed> s){id="qa-"+(n+1);title="عينة "+TOPICS[c]+" "+arabic(n+1);english="Demo "+LATIN[c]+" "+(n+1);topic=TOPICS[c];country=COUNTRIES[(n/6+c)%6];latinCountry=LATIN_COUNTRY[(n/6+c)%6];sources=Collections.unmodifiableList(s);replay=n%3!=1;live=null;}
        Channel(LiveGate.Entry entry,int order){id="live:"+entry.stream;title=entry.name;english=entry.name;topic=entry.category;country=entry.language;latinCountry=entry.language;sources=Collections.singletonList(new Feed(entry));replay=false;live=entry;}
    }
    static List<Channel> fixtures(){List<Channel> list=new ArrayList<>(); for(int i=0;i<36;i++){
        int c=i%6;
        Feed adaptive=new Feed("المصدر الأساسي",HLS,true), alternate=new Feed("المصدر البديل","asset:///fixture/sample_"+(c%3==0?"news":c%3==1?"variety":"culture")+".mp4",false);
        List<Feed> sources=i==0?Arrays.asList(new Feed("اختبار فشل المصدر","asset:///fixture/missing-qa.mp4",false),new Feed("المصدر البديل",HLS,true),new Feed("مصدر محلي ثالث",alternate.uri,false)):i%5==0?Collections.singletonList(adaptive):Arrays.asList(adaptive,alternate);
        list.add(new Channel(i,c,sources));
    } return Collections.unmodifiableList(list);}
    static boolean pathAllowed(String value){return value!=null&&value.matches("asset:///fixture/[A-Za-z0-9_-]+\\.[a-z0-9]+")&&!value.contains("..");}
    static List<Channel> filter(List<Channel> all,String selected,boolean countries,String query,Set<String> saved,List<String> recent){List<Channel> result=new ArrayList<>(); String q=norm(query); for(Channel c:all){boolean include=selected.equals(LIVE)?c.live!=null:selected.equals(FAV)?saved.contains(c.id):selected.equals(RECENT)?recent.contains(c.id):c.live==null&&(selected.equals(ALL)||selected.equals(countries?c.country:c.topic)); if(include&&(q.isEmpty()||norm(c.title+" "+c.english+" "+c.topic+" "+c.country+" "+c.latinCountry).contains(q)))result.add(c);}
        if(selected.equals(RECENT))result.sort(Comparator.comparingInt(c->recent.indexOf(c.id))); return result;}
    static String norm(String t){String u=t.trim().replaceAll("[\\p{Mn}ـ]","").replaceAll("[أإآٱ]","ا").replace('ى','ي').toLowerCase(Locale.ROOT);for(int i=0;i<10;i++)u=u.replace((char)('٠'+i),(char)('0'+i));return u;}
    static String arabic(int n){String s=""+n;for(int j=0;j<10;j++)s=s.replace((char)('0'+j),(char)('٠'+j));return s;}
    static String[] guide(Channel c){return new String[]{"موجز "+c.topic,"نافذة "+c.topic,"جولة "+c.topic};}
}
