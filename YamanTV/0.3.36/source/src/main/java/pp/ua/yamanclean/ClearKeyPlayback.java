package pp.ua.yamanclean;

/**
 * ملف ClearKeyPlayback: مشغّل ExoPlayer لكل القنوات. يدعم القنوات العادية (HLS/DASH) والقنوات المشفرة ClearKey عبر MediaDrm (قنوات ART وStarzPlay).
 */

import android.content.Context;
import android.net.Uri;
import android.util.Base64;
import android.view.LayoutInflater;
import android.view.View;

import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.drm.DefaultDrmSessionManager;
import androidx.media3.exoplayer.drm.FrameworkMediaDrm;
import androidx.media3.exoplayer.drm.ExoMediaDrm;
import androidx.media3.exoplayer.drm.LocalMediaDrmCallback;
import androidx.media3.exoplayer.drm.MediaDrmCallback;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * مشغّل القنوات المشفّرة بـClearKey (قنوات ART وStarzPlay وDASH المشفّر).
 *
 * الفكرة:
 * 1) المفتاح يجي في channels.json على شكل "kid:key" (أو مصفوفة منها) ونحوّله إلى جواب JSON
 *    بالشكل اللي يفهمه MediaDrm: {"keys":[{"kty":"oct","k":base64url(key),"kid":base64url(kid)}],"type":"temporary"}.
 * 2) نبني جلسة ClearKey (DefaultDrmSessionManager مع C.CLEARKEY_UUID) ونمررها لمصدر الوسائط،
 *    وإلا ExoPlayer يفتح الـMPD بدون فك تشفير فتطلع شاشة سوداء بلا رسالة.
 * 3) القنوات العادية ما تمر من هنا أبداً — تبقى على VLC (PlayerRouter يقرر).
 */
@UnstableApi final class ClearKeyPlayback implements Playback {

    private final Context context;
    private final PlayerView view;
    private ExoPlayer active;

    ClearKeyPlayback(Context c) {
        context = c;
        view = (PlayerView) LayoutInflater.from(c).inflate(R.layout.local_player, null);
        view.setUseController(false);
        view.setKeepContentOnPlayerReset(false);
        view.setFocusable(false);
    }

    /** هل هذه القناة تحتاج مسار ClearKey بدل VLC؟ */
    static boolean needed(Catalog.Feed feed) {
        if (feed == null || feed.external == null) return false;
        return !feed.external.keys.isEmpty() && "clearkey".equalsIgnoreCase(feed.external.drm);
    }

    @Override public View view() { return view; }

    /** جواب MediaDrm بصيغة W3C ClearKey من قائمة "kid:key". */
    static String keyResponse(List<String> keys) {
        StringBuilder b = new StringBuilder("{\"keys\":[");
        boolean first = true;
        for (String pair : keys) {
            if (pair == null) continue;
            String[] parts = pair.trim().split(":");
            if (parts.length < 2) continue;
            String kid = b64Url(parts[0]);
            String key = b64Url(parts[1]);
            if (kid == null || key == null) continue;
            if (!first) b.append(',');
            first = false;
            b.append("{\"kty\":\"oct\",\"k\":\"").append(key).append("\",\"kid\":\"").append(kid).append("\"}");
        }
        b.append("],\"type\":\"temporary\"}");
        return b.toString();
    }

    /** يحوّل نص hex إلى base64url بدون حشو كما يتطلب ClearKey. */
    static String b64Url(String hex) {
        String s = hex == null ? "" : hex.trim();
        if (s.length() == 0 || (s.length() & 1) != 0) return null;
        try {
            byte[] out = new byte[s.length() / 2];
            for (int i = 0; i < out.length; i++) {
                out[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
            }
            return Base64.encodeToString(out, Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 0.3.27: حل روابط التحويل (صفحة/iframe) في الخلفية قبل تشغيل المشغّل. */
    private final java.util.concurrent.ExecutorService net = java.util.concurrent.Executors.newSingleThreadExecutor();
    private final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
    private volatile long generation = 0;

    @Override public void start(Catalog.Feed feed, long id, Listener l) {
        clear();
        final long gen = ++generation;
        if (Resolve.direct(feed.uri) || feed.uri == null || !feed.uri.startsWith("http")) { play(feed, id, l, feed.uri); return; }
        final String u = feed.uri, ua = feed.external == null ? null : feed.external.ua, rf = feed.external == null ? null : feed.external.referer;
        net.execute(() -> {
            final String found = Resolve.resolve(u, ua, rf);
            main.post(() -> { if (gen != generation) return; play(feed, id, l, found == null ? u : found); });
        });
    }

    private void play(Catalog.Feed feed, long id, Listener l, String playUrl) {
        // 0.3.7: نفس المشغّل يخدم القنوات العادية (بلا تشفير) والمشفّرة بـClearKey
        DefaultMediaSourceFactory sources = new DefaultMediaSourceFactory(context);
        // 0.3.25: هيدرات السيرفر (User-Agent/Referer) كما في دراما لايف + السماح بالتحويل بين http و https
        androidx.media3.datasource.DefaultHttpDataSource.Factory http = new androidx.media3.datasource.DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true).setConnectTimeoutMs(15000).setReadTimeoutMs(20000);
        if (feed.external != null) {
            if (feed.external.ua != null && !feed.external.ua.isEmpty()) http.setUserAgent(feed.external.ua);
            if (feed.external.referer != null && !feed.external.referer.isEmpty())
                http.setDefaultRequestProperties(java.util.Collections.singletonMap("Referer", feed.external.referer));
        }
        sources.setDataSourceFactory(http);
        boolean encrypted = feed.external != null && !feed.external.keys.isEmpty()
                && "clearkey".equalsIgnoreCase(feed.external.drm);
        if (encrypted) {
            String response = keyResponse(feed.external.keys);
            MediaDrmCallback callback = new LocalMediaDrmCallback(response.getBytes(StandardCharsets.UTF_8));
            // 0.3.29: جسر ClearKey يترجم طلب المفتاح حتى تعمل ملفات Widevine مثل ستارز
            // 0.3.33: يمرّر صندوق PSSH المبني من kid المفتاح (المشغّل يرفض JSON ويريد PSSH)
            final byte[] pssh = MpdRewrite.buildPssh(feed.external.keys);
            ExoMediaDrm.Provider provider = uuid -> {
                try { return new ClearKeyDrm(FrameworkMediaDrm.newInstance(C.CLEARKEY_UUID), pssh); }
                catch (Exception e) { return FrameworkMediaDrm.DEFAULT_PROVIDER.acquireExoMediaDrm(uuid); }
            };
            DefaultDrmSessionManager dsm = new DefaultDrmSessionManager.Builder()
                    .setUuidAndExoMediaDrmProvider(C.CLEARKEY_UUID, provider)
                    .setMultiSession(true)
                    .build(callback);
            sources.setDrmSessionManagerProvider(mediaItem -> dsm);
            // 0.3.31: ملفات MPD المعلّمة Widevine فقط (مثل ستارز) نستبدل معرّف Widevine بمعرّف
            // ClearKey قبل ما يشوفها المشغّل، حتى يفتح جلسة ClearKey ويوصل طلب المفتاح للجسر.
            if (playUrl != null && playUrl.toLowerCase().contains(".mpd")) {
                final androidx.media3.datasource.DefaultHttpDataSource.Factory base = http;
                final String manifest = playUrl;
                final List<String> keys = feed.external.keys;
                sources.setDataSourceFactory(() -> new MpdRewrite(base, manifest, keys));
            }
        }

        ExoPlayer next = new ExoPlayer.Builder(context).setMediaSourceFactory(sources).build();
        active = next;
        view.setPlayer(next);
        next.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true);
        next.addListener(new Player.Listener() {
            @Override public void onRenderedFirstFrame() { if (active == next) l.first(id); }
            @Override public void onPlayerError(PlaybackException e) { if (active == next) { android.util.Log.w("YamanTv", "playback: "+e.getErrorCodeName(), e); l.fail(id);} }
            @Override public void onIsPlayingChanged(boolean now) {
                if (active == next) l.update(id, next.getPlaybackState() == Player.STATE_BUFFERING, now);
            }
            @Override public void onPlaybackStateChanged(int state) { 
                if (active != next) return;
                if (state == Player.STATE_ENDED) l.end(id);
                else l.update(id, state == Player.STATE_BUFFERING, next.isPlaying());
            }
        });

        MediaItem.Builder item = new MediaItem.Builder().setUri(playUrl);
        String u = playUrl == null ? "" : playUrl.toLowerCase();
        if (u.contains(".mpd")) item.setMimeType(MimeTypes.APPLICATION_MPD);
        else if (u.contains(".m3u8")) item.setMimeType(MimeTypes.APPLICATION_M3U8);
        next.setMediaItem(item.build());
        next.prepare();
        next.play();
    }

    @Override public void clear() {
        generation++;
        ExoPlayer old = active;
        active = null;
        view.setPlayer(null);
        if (old != null) old.release();
    }

    @Override public void toggle() { if (active != null) { if (active.getPlayWhenReady()) active.pause(); else active.play(); } }
    @Override public void pause() { if (active != null) active.pause(); }
    @Override public void seekStart() { if (active != null && active.isCurrentMediaItemSeekable()) active.seekTo(0); }
    @Override public void seekNearEdge() {
        if (active != null && active.isCurrentMediaItemSeekable()) {
            long t = active.getDuration();
            if (t != C.TIME_UNSET) active.seekTo(Math.max(0, t - 2500));
        }
    }
    @Override public void zoom(boolean fill) {
        view.setResizeMode(fill ? AspectRatioFrameLayout.RESIZE_MODE_ZOOM : AspectRatioFrameLayout.RESIZE_MODE_FIT);
    }

    @Override public List<Choice> choices(int type) {
        ExoPlayer p = active;
        if (p == null) return Collections.emptyList();
        List<Choice> items = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        int audioNo = 0;
        for (Tracks.Group group : p.getCurrentTracks().getGroups()) {
            if (group.getType() != type) continue;
            for (int i = 0; i < group.length; i++) {
                if (!group.isTrackSupported(i)) continue;
                androidx.media3.common.Format f = group.getTrackFormat(i);
                String name;
                if (type == C.TRACK_TYPE_VIDEO) {
                    name = f.height > 0 ? f.height + "p" : null;
                } else if (type == C.TRACK_TYPE_AUDIO) {
                    // 0.3.34: مسارات الصوت المتعددة — عربي/إنجليزي أو حسب اسم المسار، وإن خلا الاسم نرقّمه
                    audioNo++;
                    String lang = f.language;
                    if ("ar".equalsIgnoreCase(lang)) name = "العربية";
                    else if ("en".equalsIgnoreCase(lang)) name = "English";
                    else if (f.label != null && !f.label.isEmpty()) name = f.label;
                    else if (lang != null && !lang.isEmpty()) name = lang;
                    else name = "الصوت " + audioNo;
                    if (!seen.add(name)) {
                        name = name + " (" + audioNo + ")";
                        seen.add(name);
                    }
                } else {
                    name = f.label != null ? f.label : "الترجمة";
                }
                if (name == null || (type != C.TRACK_TYPE_AUDIO && !seen.add(name))) continue;
                final int idx = i;
                items.add(new Choice(name, () -> {
                    if (active != p) return;
                    p.setTrackSelectionParameters(p.getTrackSelectionParameters().buildUpon()
                            .setTrackTypeDisabled(type, false)
                            .setOverrideForType(new TrackSelectionOverride(group.getMediaTrackGroup(), idx)).build());
                }));
            }
        }
        if (type == C.TRACK_TYPE_VIDEO && items.size() > 1) {
            items.sort(Comparator.comparingInt(a -> Integer.parseInt(a.label.replace("p", ""))));
        }
        if (type == C.TRACK_TYPE_AUDIO) {
            if (items.size() < 2) return Collections.emptyList();
            // خيار الرجوع للتحديد التلقائي
            items.add(0, new Choice("تلقائي", () -> {
                if (active == p) p.setTrackSelectionParameters(p.getTrackSelectionParameters().buildUpon()
                        .clearOverridesOfType(C.TRACK_TYPE_AUDIO).build());
            }));
        } else if (type == C.TRACK_TYPE_TEXT) {
            if (items.isEmpty()) return Collections.emptyList();
            items.add(0, new Choice("إيقاف الترجمة", () -> {
                if (active == p) p.setTrackSelectionParameters(p.getTrackSelectionParameters().buildUpon()
                        .clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build());
            }));
        }
        if (items.size() < 1) return Collections.emptyList();
        return items;
    }
}
