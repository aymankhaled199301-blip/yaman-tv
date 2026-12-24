package pp.ua.yamanclean;

import android.content.Context;
import android.net.Uri;
import android.view.View;

import org.videolan.libvlc.LibVLC;
import org.videolan.libvlc.Media;
import org.videolan.libvlc.MediaPlayer;
import org.videolan.libvlc.util.VLCVideoLayout;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * مشغّل البث المباشر داخل التطبيق باستخدام VLC (LibVLC).
 *
 * لماذا VLC؟ لأنه يفكّ ترميز صيغ أوسع ويتعامل مع روابط البث غير القياسية
 * (HLS بصيغ مختلفة، تحويلات redirect، صفحات iframe) التي ترفضها المشغّلات الأخرى.
 *
 * ملاحظات للمطوّر:
 * - هذه الفئة تنفّذ الواجهة Playback نفسها التي ينفّذها LocalMedia (مشغّل الاختبارات).
 * - الاختبارات الآلية (Robolectric) لا تحمّل مكتبة VLC الأصلية، لذلك MainActivity
 *   يختار LocalMedia في الاختبارات و VlcPlayback على الجهاز.
 */
final class VlcPlayback implements Playback {

    private final Context context;
    private final VLCVideoLayout view;
    private final LibVLC libVLC;
    private MediaPlayer active;
    private Listener listener;
    private long token;
    private boolean firstReported;
    private boolean zoomed;

    VlcPlayback(Context c) {
        context = c;
        // إعدادات VLC: ذاكرة تخزين مؤقت للشبكة مناسبة للبث، وإيقاف رسائل العنوان.
        ArrayList<String> args = new ArrayList<>(Arrays.asList(
                "--network-caching=1200",
                "--live-caching=1200",
                "--no-video-title-show",
                "--no-drop-late-frames",
                "--no-skip-frames"
        ));
        libVLC = new LibVLC(c, args);
        view = new VLCVideoLayout(c);
        view.setFocusable(false);
    }

    @Override public View view() { return view; }

    @Override public void start(Catalog.Feed feed, long id, Listener l) {
        clear();
        listener = l;
        token = id;
        firstReported = false;

        final MediaPlayer mp = new MediaPlayer(libVLC);
        active = mp;
        // ربط سطح العرض داخل التخطيط (بدون ترجمات مدمجة).
        mp.attachViews(view, null, false, false);
        mp.setEventListener(event -> {
            if (active != mp || listener == null) return;
            switch (event.type) {
                case MediaPlayer.Event.Playing:
                    if (!firstReported) { firstReported = true; listener.first(token); }
                    listener.update(token, false, true);
                    break;
                case MediaPlayer.Event.Buffering:
                    listener.update(token, event.getBuffering() < 100f, true);
                    break;
                case MediaPlayer.Event.Paused:
                    listener.update(token, false, false);
                    break;
                case MediaPlayer.Event.EndReached:
                    listener.end(token);
                    break;
                case MediaPlayer.Event.EncounteredError:
                    listener.fail(token);
                    break;
                default:
                    break;
            }
        });

        Media media = new Media(libVLC, Uri.parse(feed.uri));
        media.setHWDecoderEnabled(true, false);
        mp.setMedia(media);
        media.release();
        mp.play();
    }

    @Override public void clear() {
        MediaPlayer old = active;
        active = null;
        listener = null;
        if (old != null) {
            try { old.stop(); } catch (RuntimeException ignored) { }
            try { old.detachViews(); } catch (RuntimeException ignored) { }
            old.release();
        }
    }

    @Override public void toggle() {
        MediaPlayer p = active;
        if (p == null) return;
        if (p.isPlaying()) p.setPause(true); else p.play();
    }

    @Override public void pause() {
        MediaPlayer p = active;
        if (p != null) p.setPause(true);
    }

    @Override public void seekStart() {
        MediaPlayer p = active;
        if (p != null && p.isSeekable()) p.setTime(0);
    }

    @Override public void seekNearEdge() {
        MediaPlayer p = active;
        if (p != null && p.isSeekable()) {
            long len = p.getLength();
            if (len > 0) p.setTime(Math.max(0, len - 2500));
        }
    }

    @Override public void zoom(boolean fill) {
        // VLC يضبط الملء تلقائياً حسب أبعاد الفيديو؛ نحفظ الحالة فقط.
        zoomed = fill;
    }

    @Override public List<Choice> choices(int type) {
        // خيارات المسارات (جودة/صوت/ترجمة) تُدار حالياً تلقائياً من VLC.
        return Collections.emptyList();
    }

    /** تحرير موارد VLC عند إغلاق التطبيق. */
    void shutdown() {
        clear();
        view.release();
        libVLC.release();
    }
}
