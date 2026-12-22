package pp.ua.yamanclean;

import android.content.Context;
import android.net.Uri;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.TimeUnit;
import okhttp3.*;
import org.json.*;

/** Fixed, owner-approved trial list; external directory can revoke entries, never add them. */
final class LiveGate {
    static final String DIRECTORY="https://owncast.directory/api/iptv";
    static final int MAX_PLAYLIST_BYTES=1024*1024;
    static final String AGENT="YamanTV-QA/0.2";
    static final class Entry {
        final String name,language,category,provider,credits,stream;
        final boolean directory,flash,demo;
        Entry(JSONObject j)throws JSONException {name=j.getString("name");language=j.getString("language");category=j.getString("category");provider=j.getString("provider");credits=j.getString("live_page");stream=j.getString("stream");directory=j.getBoolean("directory_required");flash=j.getBoolean("flash");demo=j.getBoolean("technical_demo");
            HttpUrl h=HttpUrl.parse(stream), p=HttpUrl.parse(provider), c=HttpUrl.parse(credits);
            if(h==null||!h.isHttps()||h.port()!=443||!allowedMaster(h.encodedPath())||h.query()!=null||h.fragment()!=null||!h.username().isEmpty()||!h.password().isEmpty()||p==null||c==null||!p.isHttps()||!c.isHttps()||name.isEmpty())throw new JSONException("Invalid curated source");}
    }
    private final OkHttpClient directoryClient=client().build();
    static OkHttpClient.Builder client(){return new OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).callTimeout(7,TimeUnit.SECONDS).connectTimeout(4,TimeUnit.SECONDS).readTimeout(5,TimeUnit.SECONDS);}
    static List<Entry> load(Context context){try(InputStream data=context.getAssets().open("live-qa-allowlist.json")){JSONArray all=new JSONArray(bounded(data,25*1024));if(all.length()>16)return Collections.emptyList();List<Entry> out=new ArrayList<>();Set<String> exacts=new HashSet<>();for(int i=0;i<all.length();i++){Entry e=new Entry(all.getJSONObject(i));if(!exacts.add(e.stream))return Collections.emptyList();out.add(e);}return Collections.unmodifiableList(out);}catch(IOException|JSONException e){return Collections.emptyList();}}
    boolean allows(Entry e){if(!e.directory)return true;Request request=new Request.Builder().url(DIRECTORY).header("User-Agent",AGENT).header("Cache-Control","no-cache").build();
        try(Response r=directoryClient.newCall(request).execute()){if(r.code()!=200||r.body()==null||r.body().contentLength()>MAX_PLAYLIST_BYTES)return false;return containsExact(bounded(r.body().byteStream(),MAX_PLAYLIST_BYTES),e.stream);}catch(IOException|RuntimeException fail){return false;}}
    static boolean containsExact(String m3u,String url){try(BufferedReader lines=new BufferedReader(new StringReader(m3u))){if(!"#EXTM3U".equals(lines.readLine()))return false;for(String line;(line=lines.readLine())!=null;)if(line.equals(url))return true;return false;}catch(IOException fail){return false;}}
    static boolean allowedMaster(String path){return path.equals("/hls/stream.m3u8")||path.equals("/live/master.m3u8");}
    static boolean streamRequestAllowed(Entry e,HttpUrl request){HttpUrl selected=HttpUrl.parse(e.stream);if(selected==null)return false;String path=request.encodedPath();return request.isHttps()&&request.host().equals(selected.host())&&request.port()==selected.port()&&request.username().isEmpty()&&request.password().isEmpty()&&request.fragment()==null&&(selected.encodedPath().startsWith("/live/")?path.startsWith("/live/"):path.startsWith("/hls/"))&&path.matches("/(hls|live)/[A-Za-z0-9_./-]+\\.(m3u8|ts|m4s|mp4|aac|vtt)")&&!path.contains("..")&&!path.contains("//");}
    static String bounded(InputStream in,int max)throws IOException{ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[8192];int total=0;for(int n;(n=in.read(b))>=0;){total+=n;if(total>max)throw new IOException("Oversized directory response");out.write(b,0,n);}return new String(out.toByteArray(),StandardCharsets.UTF_8);}
}
