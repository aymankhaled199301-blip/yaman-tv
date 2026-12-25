package pp.ua.yamanclean;

/**
 * ملف CastSample: تجهيزات إرسال البث إلى Chromecast (طلب تحميل وسائط لجهاز Cast).
 */

import com.google.android.gms.cast.MediaInfo;
import com.google.android.gms.cast.MediaLoadRequestData;
import com.google.android.gms.cast.MediaMetadata;
import com.google.android.gms.cast.framework.CastState;

/** A separate, licensed technical sample. Never accept a live URL, catalog entry, or local file here. */
final class CastSample {
    static final String URL = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8";
    static final String CREDIT = "© 2008 Blender Foundation / www.bigbuckbunny.org · CC BY 3.0";
    static MediaLoadRequestData request() {
        MediaMetadata metadata = new MediaMetadata(MediaMetadata.MEDIA_TYPE_MOVIE);
        metadata.putString(MediaMetadata.KEY_TITLE, "Big Buck Bunny");
        metadata.putString(MediaMetadata.KEY_SUBTITLE, CREDIT);
        MediaInfo info = new MediaInfo.Builder(URL)
            .setContentType("application/x-mpegURL")
            .setStreamType(MediaInfo.STREAM_TYPE_BUFFERED)
            .setMetadata(metadata)
            .build();
        return new MediaLoadRequestData.Builder().setMediaInfo(info).setAutoplay(true).build();
    }
    static boolean showPicker(int state) {
        return state==CastState.NOT_CONNECTED || state==CastState.CONNECTING || state==CastState.CONNECTED;
    }
    static boolean allowLoad(boolean restricted, int state) {
        return !restricted && state==CastState.CONNECTED;
    }
    private CastSample() {}
}
