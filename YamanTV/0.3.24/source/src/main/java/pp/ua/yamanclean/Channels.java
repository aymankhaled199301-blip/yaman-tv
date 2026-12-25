package pp.ua.yamanclean;

/**
 * ملف Channels: سحب كتالوج القنوات (channels.json) من GitHub وتخزين آخر نسخة على الجهاز. لا يوجد كتالوج داخل التطبيق.
 */

import android.content.Context;
import java.io.*;
import okhttp3.*;

/** The external channel list: channels.json fetched over HTTPS, with the last good copy cached on the device. */
final class Channels {
    /** Mirrors tried in order. The repo is private today, so both fail closed and the bundled asset is used. */
    static final String[] REMOTE={
        "https://raw.githubusercontent.com/aymankhaled199301-blip/yaman-tv/main/channels.json",
        "https://cdn.jsdelivr.net/gh/aymankhaled199301-blip/yaman-tv@main/channels.json"
    };
    static final String CACHE="channels-remote.json";
    private Channels(){}
    static String fetch(String[] urls){
        for(String url:urls){
            HttpUrl u=HttpUrl.parse(url);if(u==null||!u.isHttps())continue;
            Request request=new Request.Builder().url(u).header("User-Agent",LiveGate.AGENT).header("Cache-Control","no-cache").build();
            try(Response response=LiveGate.client().build().newCall(request).execute()){
                if(response.code()!=200||response.body()==null)continue;
                if(response.body().contentLength()>LiveGate.MAX_CHANNEL_BYTES)continue;
                return LiveGate.bounded(response.body().byteStream(),LiveGate.MAX_CHANNEL_BYTES);
            }catch(IOException|RuntimeException e){/* try the next mirror */}
        }
        return null;
    }
    static String cached(Context context){
        File file=new File(context.getFilesDir(),CACHE);
        if(!file.isFile()||file.length()<=0||file.length()>LiveGate.MAX_CHANNEL_BYTES)return null;
        try(InputStream in=new FileInputStream(file)){return LiveGate.bounded(in,LiveGate.MAX_CHANNEL_BYTES);}catch(IOException e){return null;}
    }
    static void cache(Context context,String json){
        if(json==null||json.isEmpty()||json.length()>LiveGate.MAX_CHANNEL_BYTES)return;
        File file=new File(context.getFilesDir(),CACHE);
        try(OutputStream out=new FileOutputStream(file)){out.write(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));}catch(IOException ignored){}
    }
}
