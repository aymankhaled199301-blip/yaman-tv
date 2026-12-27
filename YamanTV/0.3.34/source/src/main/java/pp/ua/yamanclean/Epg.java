package pp.ua.yamanclean;

/**
 * ملف Epg: قراءة دليل البرامج (epg.json) من GitHub وتخزين آخر نسخة على الجهاز،
 * وتجهيز سطري «الآن/التالي» للقناة الحالية بتوقيت الجهاز.
 * 0.3.30: يضيف عرض «الآن/التالي» تحت اسم القناة، وإذا ما فيه بيانات للقناة لا يظهر شيء.
 */

import android.content.Context;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import okhttp3.*;
import org.json.*;

final class Epg {
    /** المرايا التي نجربها بالترتيب: GitHub أولاً ثم jsDelivr. */
    static final String[] REMOTE={
        "https://raw.githubusercontent.com/aymankhaled199301-blip/yaman-tv/main/epg.json",
        "https://cdn.jsdelivr.net/gh/aymankhaled199301-blip/yaman-tv@main/epg.json"
    };
    /** اسم نسخة الكاش المحلية داخل مجلد ملفات التطبيق. */
    static final String CACHE="epg-remote.json";
    /** حد حجم دليل البرامج (64 كيلوبايت حالياً، والحد يترك مساحة كبيرة للنمو). */
    static final int MAX_BYTES=4*1024*1024;

    /** برنامج واحد: العنوان ووقت البداية والنهاية (ميلي ثانية). */
    static final class Slot {
        final String title; final long start, end;
        Slot(String t,long s,long e){title=t;start=s;end=e;}
    }

    /** دليل قناة واحدة: اسم القناة والبرنامج الحالي والتالي. */
    static final class Guide {
        final String name; final Slot now, next;
        Guide(String n,Slot now,Slot next){name=n;this.now=now;this.next=next;}
    }

    /** خريطة الدليل في الذاكرة بمفتاح معرّف القناة، تُحدَّث بالكامل عند كل جلب ناجح. */
    private static volatile Map<String,Guide> guides=Collections.emptyMap();

    private Epg(){}

    /** يحلّل ملف epg.json إلى خريطة بالمعرّف. أي مدخل بلا عنوان صالح يُتجاهل بهدوء. */
    static Map<String,Guide> parse(String json)throws JSONException{
        JSONObject root=new JSONObject(json);
        JSONObject channels=root.optJSONObject("channels");
        if(channels==null)return Collections.emptyMap();
        Map<String,Guide> out=new LinkedHashMap<>();
        Iterator<String> keys=channels.keys();
        while(keys.hasNext()){
            String id=keys.next();
            JSONObject item=channels.optJSONObject(id);
            if(item==null)continue;
            Slot now=slot(item.optJSONObject("now")), next=slot(item.optJSONObject("next"));
            if(now==null&&next==null)continue; // قناة بلا برامج: لا نعرض لها شيئاً
            out.put(id,new Guide(item.optString("name","").trim(),now,next));
        }
        return Collections.unmodifiableMap(out);
    }

    /** يقرأ برنامجاً واحداً (now أو next) من كائن JSON. */
    static Slot slot(JSONObject o){
        if(o==null)return null;
        String title=o.optString("title","").trim();
        if(title.isEmpty())return null;
        return new Slot(title,time(o.optString("start","")),time(o.optString("end","")));
    }

    /** يقرأ وقت ISO-8601 مثل 2026-12-26T17:00:00Z ويرجّع ميلي ثانية، أو -1 إذا فشل التحليل. */
    static long time(String value){
        if(value==null)return -1;
        String v=value.trim();
        if(v.isEmpty())return -1;
        String[] patterns={"yyyy-MM-dd'T'HH:mm:ss'Z'","yyyy-MM-dd'T'HH:mm:ssXXX","yyyy-MM-dd'T'HH:mm:ss"};
        for(String pattern:patterns){
            try{
                SimpleDateFormat f=new SimpleDateFormat(pattern,Locale.US);
                if(pattern.endsWith("'Z'"))f.setTimeZone(TimeZone.getTimeZone("UTC"));
                f.setLenient(false);
                return f.parse(v).getTime();
            }catch(Exception ignored){/* نجرّب الصيغة التالية */}
        }
        return -1;
    }

    /** ينسّق الوقت بساعة الجهاز بصيغة 20:00 (أرقام لاتينية ثابتة). */
    static String clock(long millis,TimeZone zone){
        if(millis<0)return "";
        SimpleDateFormat f=new SimpleDateFormat("HH:mm",Locale.US);
        f.setTimeZone(zone);
        return f.format(new Date(millis));
    }

    /** سطر «الآن: العنوان · 20:00–21:00» أو null إذا ما فيه برنامج حالي. */
    static String nowLine(Guide guide,String prefix,TimeZone zone){
        if(guide==null||guide.now==null)return null;
        Slot s=guide.now;String start=clock(s.start,zone),end=clock(s.end,zone);
        if(start.isEmpty())return null;
        return prefix+s.title+" · "+start+(end.isEmpty()?"":"–"+end);
    }

    /** سطر «التالي: العنوان · 21:00» أو null إذا ما فيه برنامج تالي. */
    static String nextLine(Guide guide,String prefix,TimeZone zone){
        if(guide==null||guide.next==null)return null;
        Slot s=guide.next;String start=clock(s.start,zone);
        if(start.isEmpty())return null;
        return prefix+s.title+" · "+start;
    }

    static String nowLine(Guide guide,String prefix){return nowLine(guide,prefix,TimeZone.getDefault());}
    static String nextLine(Guide guide,String prefix){return nextLine(guide,prefix,TimeZone.getDefault());}

    /** دليل قناة بمعرّفها كما في الكتالوج (live_tv_...)، أو null إذا ما له دليل. */
    static Guide forChannel(String channelId){return channelId==null?null:guides.get(channelId);}

    /** عدد القنوات التي عندها دليل في الذاكرة (للاختبارات). */
    static int size(){return guides.size();}

    /** يجلب epg.json من الشبكة (جرّب المرايا بالترتيب). يجب نداءه من خيط خلفي. */
    static String fetch(){
        OkHttpClient client=LiveGate.client().build();
        for(String url:REMOTE){
            HttpUrl u=HttpUrl.parse(url);if(u==null||!u.isHttps())continue;
            Request req=new Request.Builder().url(u).header("User-Agent",LiveGate.AGENT).header("Cache-Control","no-cache").build();
            try(Response r=client.newCall(req).execute()){
                if(r.code()!=200||r.body()==null)continue;
                if(r.body().contentLength()>MAX_BYTES)continue;
                return LiveGate.bounded(r.body().byteStream(),MAX_BYTES);
            }catch(IOException|RuntimeException e){/* نجرّب المرآة التالية */}
        }
        return null;
    }

    /** آخر نسخة محفوظة على الجهاز (أو null). */
    static String cached(Context context){
        File file=new File(context.getFilesDir(),CACHE);
        if(!file.isFile()||file.length()<=0||file.length()>MAX_BYTES)return null;
        try(InputStream in=new FileInputStream(file)){return LiveGate.bounded(in,MAX_BYTES);}catch(IOException e){return null;}
    }

    /** يخزّن آخر نسخة ناجحة على الجهاز لاستخدامها بدون إنترنت. */
    static void cache(Context context,String json){
        if(json==null||json.isEmpty()||json.length()>MAX_BYTES)return;
        File file=new File(context.getFilesDir(),CACHE);
        try(OutputStream out=new FileOutputStream(file)){out.write(json.getBytes(StandardCharsets.UTF_8));}catch(IOException ignored){}
    }

    /** يحمّل النسخة المحفوظة عند فتح التطبيق بسرعة وبدون إنترنت. */
    static void loadCached(Context context){
        String json=cached(context);
        if(json==null)return;
        try{Map<String,Guide> saved=parse(json);if(!saved.isEmpty())guides=saved;}catch(JSONException ignored){}
    }

    /** يجلب الدليل من الشبكة ويستبدل الذاكرة والكاش إذا نجح. يرجع true عند التحديث. */
    static boolean refresh(Context context){
        String json=fetch();
        if(json==null)return false;
        try{
            Map<String,Guide> fresh=parse(json);
            if(fresh.isEmpty())return false;
            guides=fresh;
            cache(context,json);
            return true;
        }catch(JSONException e){return false;}
    }
}
