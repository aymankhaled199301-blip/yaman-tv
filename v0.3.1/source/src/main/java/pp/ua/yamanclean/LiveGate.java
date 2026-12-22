package pp.ua.yamanclean;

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
    static final int MAX_PLAYLIST_BYTES=1024*1024, MAX_CHANNELS=64, MAX_SERVERS=8, MAX_CHANNEL_BYTES=160*1024;
    static final String AGENT="YamanTV-QA/0.3";
    static final class Entry {
        final String channelId,name,serverName,language,category,country,company,provider,credits,stream,aliases;
        final boolean directory,flash,demo;
        Entry(JSONObject channel,JSONObject server)throws JSONException{
            channelId=channel.getString("id");name=channel.getString("name");
            serverName=server.optString("name","").trim();if(serverName.isEmpty())serverName="المصدر";
            language=channel.optString("language","").trim();
            category=channel.optString("section",channel.optString("category","")).trim();
            country=channel.optString("country","").trim();
            company=channel.optString("company","").trim();
            aliases=joinAliases(channel.optJSONArray("aliases"));
            provider=channel.getString("provider");credits=channel.getString("live_page");stream=server.getString("stream");
            directory=channel.optBoolean("directory_required",false);flash=channel.optBoolean("flash",false);demo=channel.optBoolean("technical_demo",false);
            HttpUrl h=HttpUrl.parse(stream), p=HttpUrl.parse(provider), c=HttpUrl.parse(credits);
            if(name.isEmpty()||!channelId.matches("[a-z0-9][a-z0-9-]{0,48}")||aliases.length()>400||category.length()>60||country.length()>40||company.length()>60||serverName.length()>60
                ||h==null||!h.isHttps()||h.port()!=443||!allowedMaster(h.encodedPath())||h.query()!=null||h.fragment()!=null||!h.username().isEmpty()||!h.password().isEmpty()
                ||p==null||c==null||!p.isHttps()||!c.isHttps())throw new JSONException("Invalid curated source");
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
            if(!ids.add(channel.getString("id")))throw new JSONException("Duplicate channel id");
            for(int s=0;s<servers.length();s++){
                Entry e=new Entry(channel,servers.getJSONObject(s));
                if(!streams.add(e.stream))throw new JSONException("Duplicate stream");
                out.add(e);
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
