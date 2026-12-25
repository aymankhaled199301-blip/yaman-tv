package pp.ua.yamanclean;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;

import java.util.List;

/**
 * موجّه المشغّلين:
 * - القنوات العادية → VLC (VlcPlayback)
 * - القنوات المشفّرة بـClearKey (drm=clearkey + keys) → ExoPlayer + MediaDrm (ClearKeyPlayback)
 *
 * يحمل الاثنين في حاوية واحدة ويُظهر المشغّل المناسب فقط.
 */
final class PlayerRouter implements Playback {

    private final VlcPlayback vlc;
    private final ClearKeyPlayback exo;
    private final FrameLayout box;
    private Playback active;

    PlayerRouter(Context c) {
        vlc = new VlcPlayback(c);
        exo = new ClearKeyPlayback(c);
        box = new FrameLayout(c);
        box.addView(vlc.view(), new FrameLayout.LayoutParams(-1, -1));
        box.addView(exo.view(), new FrameLayout.LayoutParams(-1, -1));
        exo.view().setVisibility(View.GONE);
        active = vlc;
    }

    @Override public View view() { return box; }

    @Override public void start(Catalog.Feed feed, long id, Listener l) {
        Playback want = ClearKeyPlayback.needed(feed) ? exo : vlc;
        if (want != active) {
            active.clear();
            active = want;
            vlc.view().setVisibility(want == vlc ? View.VISIBLE : View.GONE);
            exo.view().setVisibility(want == exo ? View.VISIBLE : View.GONE);
        }
        active.start(feed, id, l);
    }

    @Override public void clear() { active.clear(); }
    @Override public void toggle() { active.toggle(); }
    @Override public void pause() { active.pause(); }
    @Override public void seekStart() { active.seekStart(); }
    @Override public void seekNearEdge() { active.seekNearEdge(); }
    @Override public void zoom(boolean fill) { vlc.zoom(fill); exo.zoom(fill); }
    @Override public List<Choice> choices(int type) { return active.choices(type); }

    /** تحرير موارد VLC وإغلاق ExoPlayer عند إغلاق الشاشة. */
    void shutdown() {
        try { exo.clear(); } catch (RuntimeException ignored) { }
        try { vlc.shutdown(); } catch (RuntimeException ignored) { }
    }
}
