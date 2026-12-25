package pp.ua.yamanclean;

/**
 * ملف LiveGate: قراءة ملف القنوات (channels.json) والمحافظة على الحقول: الاسم، القسم، الدولة، الشعار image، وdrm/keys للقنوات المشفرة، والسيرفرات servers.
 */

import android.content.Context;
import android.net.Uri;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.TimeUnit;
import okhttp3.*;
import org.json.*;

/**
 * Curated channel list (channels.json, schema 1) for the private live section.
 * One channel carries one or more servers; every server keeps the strict origin and path rules.
 * The external directory can revoke entries, never add them.
 */
final class LiveGate {
    static final String DIRECTORY="https://owncast.directory/api/iptv";
    static final String ASSET="channels.json";
    // 0.3.4: الكتالوج صار 11 ألف قناة (~8MB) بدل 64 قناة، فارتفعت الحدود
    static final int MAX_PLAYLIST_BYTES=1024*1024, MAX_CHANNELS=30000, MAX_SERVERS=64, MAX_CHANNEL_BYTES=48*1024*1024;
    static final String AGENT="YamanTV-QA/0.3";
    /**
     * قناة واحدة بسيرفر واحد كما تظهر في channels.json (schema 1).
     * 0.3.4: صار الحقل image شعار القناة، وdrm/keys بيانات فك التشفير (ClearKey) للقنوات المشفرة.
     */
    static final class Entry {
        final String channelId,name,serverName,language,category,country,company,provider,credits,stream,aliases,image,drm;
        final List<String> keys;
        /** 0.3.25: هيدرات اختيارية لكل سيرفر كما في كتالوج دراما لايف: User-Agent و Referer. */
        final String ua, referer;
        final boolean directory,flash,demo;
        Entry(JSONObject channel,JSONObject server)throws JSONException{
            channelId=channel.getString("id");name=channel.getString("name");
            String label=server.optString("name","").trim();serverName=label.isEmpty()?"المصدر":label;
            language=channel.optString("language","").trim();
            category=channel.optString("section",channel.optString("category","")).trim();
            country=channel.optString("country","").trim();
            company=channel.optString("company","").trim();
            aliases=joinAliases(channel.optJSONArray("aliases"));
            provider=channel.optString("provider","");credits=channel.optString("live_page","");stream=server.getString("stream");
            image=channel.optString("image","").trim();
            drm=channel.optString("drm","").trim();
            keys=readKeys(channel.opt("keys"));
            // 0.3.25: قراءة الهيدرات من السيرفر (agent/ua/user_agent + referer/headers) وتجاهل القيم العامة مثل Mozilla/VLC
            String u=server.optString("ua",server.optString("user_agent",server.optString("agent",""))).trim();
            if(u.equalsIgnoreCase("Mozilla")||u.equalsIgnoreCase("VLC")||u.equalsIgnoreCase("primary")||u.equalsIgnoreCase("none"))u="";
            ua=u;
            String rf=server.optString("referer",server.optString("headers","")).trim();
            referer=rf.equalsIgnoreCase("Mozilla")||rf.equalsIgnoreCase("VLC")? "":rf;
            directory=channel.optBoolean("directory_required",false);flash=channel.optBoolean("flash",false);demo=channel.optBoolean("technical_demo",false);
            HttpUrl h=HttpUrl.parse(stream);
            // 0.3.4: نقبل http و https وأي مسار (الكتالوج المدمج يأتي من مصادر متعددة)
            if(name.isEmpty()||channelId.isEmpty()||h==null||!(h.isHttps()||"http".equals(h.scheme())))
                throw new JSONException("Invalid curated source");
        }
        /** مفاتيح ClearKey تأتي نصاً واحداً "kid:key" أو مصفوفة نصوص؛ نوحّدها إلى قائمة. */
        static List<String> readKeys(Object raw){
            List<String> out=new ArrayList<>();
            if(raw instanceof JSONArray){JSONArray a=(JSONArray)raw;for(int i=0;i<a.length();i++){String v=a.optString(i,"").trim();if(!v.isEmpty())out.add(v);}}
            else if(raw instanceof String){
                for(String part:((String)raw).split("[,\\s]+")){String v=part.trim();if(!v.isEmpty())out.add(v);}
            }
            return Collections.unmodifiableList(out);
        }
        static String joinAliases(JSONArray a)throws JSONException{
            if(a==null)return "";StringBuilder b=new StringBuilder();
            for(int i=0;i<a.length()&&i<12;i++){String s=a.optString(i,"").trim();if(s.isEmpty())continue;if(b.length()>0)b.append(" | ");b.append(s);}
            return b.toString();
        }
    }
    private final OkHttpClient directoryClient=client().build();
    static OkHttpClient.Builder client(){return new OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).callTimeout(7,TimeUnit.SECONDS).connectTimeout(4,TimeUnit.SECONDS).readTimeout(5,TimeUnit.SECONDS);}
    /** Parse a channels.json document into one entry per server. Strict: any invalid record rejects the whole file. */
    static List<Entry> parse(String json)throws JSONException{
        JSONObject root=new JSONObject(json);
        if(root.optInt("schema",0)!=1)throw new JSONException("Unsupported channel file schema");
        JSONArray all=root.getJSONArray("channels");
        if(all.length()>MAX_CHANNELS)throw new JSONException("Too many channels");
        List<Entry> out=new ArrayList<>();Set<String> ids=new HashSet<>(),streams=new HashSet<>();
        for(int i=0;i<all.length();i++){
            JSONObject channel=all.getJSONObject(i);
            JSONArray servers=channel.optJSONArray("servers");
            if(servers==null||servers.length()==0)continue;   // a channel without servers is a removed channel
            if(servers.length()>MAX_SERVERS)throw new JSONException("Too many servers");
            // 0.3.18: معرّف مكرر أو سيرفر تالف يتخطاه بدل رفض الملف كله
            String cid=channel.optString("id","");
            if(cid.isEmpty()||!ids.add(cid)){cid=cid+"-"+i;if(!ids.add(cid))continue;try{channel.put("id",cid);}catch(JSONException ignored){}}
            for(int s=0;s<servers.length();s++){
                try{Entry e=new Entry(channel,servers.getJSONObject(s));streams.add(e.stream);out.add(e);}catch(JSONException|RuntimeException bad){/* تخطي سيرفر تالف */}
            }
        }
        if(out.isEmpty())throw new JSONException("No channels");
        return Collections.unmodifiableList(out);
    }
    static List<Entry> load(Context context){try(InputStream data=context.getAssets().open(ASSET)){return parse(bounded(data,MAX_CHANNEL_BYTES));}catch(IOException|JSONException e){return Collections.emptyList();}}
    boolean allows(Entry e){if(!e.directory)return true;Request request=new Request.Builder().url(DIRECTORY).header("User-Agent",AGENT).header("Cache-Control","no-cache").build();
        try(Response r=directoryClient.newCall(request).execute()){if(r.code()!=200||r.body()==null||r.body().contentLength()>MAX_PLAYLIST_BYTES)return false;return containsExact(bounded(r.body().byteStream(),MAX_PLAYLIST_BYTES),e.stream);}catch(IOException|RuntimeException fail){return false;}}
    static boolean containsExact(String m3u,String url){try(BufferedReader lines=new BufferedReader(new StringReader(m3u))){if(!"#EXTM3U".equals(lines.readLine()))return false;for(String line;(line=lines.readLine())!=null;)if(line.equals(url))return true;return false;}catch(IOException fail){return false;}}
    static boolean allowedMaster(String path){return path.equals("/hls/stream.m3u8")||path.equals("/live/master.m3u8");}
    static boolean streamRequestAllowed(Entry e,HttpUrl request){HttpUrl selected=HttpUrl.parse(e.stream);if(selected==null)return false;String path=request.encodedPath();return request.isHttps()&&request.host().equals(selected.host())&&request.port()==selected.port()&&request.username().isEmpty()&&request.password().isEmpty()&&request.fragment()==null&&(selected.encodedPath().startsWith("/live/")?path.startsWith("/live/"):path.startsWith("/hls/"))&&path.matches("/(hls|live)/[A-Za-z0-9_./-]+\\.(m3u8|ts|m4s|mp4|aac|vtt)")&&!path.contains("..")&&!path.contains("//");}
    static String bounded(InputStream in,int max)throws IOException{ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[8192];int total=0;for(int n;(n=in.read(b))>=0;){total+=n;if(total>max)throw new IOException("Oversized directory response");out.write(b,0,n);}return new String(out.toByteArray(),StandardCharsets.UTF_8);}
}
