package pp.ua.yamanclean;

/**
 * ملف Logos: تحميل شعارات القنوات من روابطها في الكتالوج، مع ذاكرة مؤقتة (LRU) ونسخة على القرص حتى ما تتحمل كل مرة.
 */

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * تحميل شعارات القنوات (روابط في حقل image داخل channels.json) مع ذاكرة مؤقتة على الجهاز.
 *
 * - ذاكرة داخلية LRU للصور المعروضة الآن.
 * - نسخة على القرص (cacheDir/logos) عشان ما يتكرر التحميل في كل فتحة.
 * - التحميل في الخلفية، والعرض على الواجهة الرئيسية فقط.
 */
final class Logos {
    private static final LruCache<String, Bitmap> MEM = new LruCache<>(240);
    private static final ExecutorService POOL = Executors.newFixedThreadPool(4);
    private static final Handler UI = new Handler(Looper.getMainLooper());

    private Logos() { }

    static void load(ImageView view, String url) {
        if (url == null || url.isEmpty()) { view.setImageDrawable(null); return; }
        Bitmap cached = MEM.get(url);
        if (cached != null) { view.setImageBitmap(cached); return; }
        view.setImageDrawable(null);
        view.setTag(url);
        final android.content.Context ctx = view.getContext().getApplicationContext();
        POOL.execute(() -> {
            Bitmap bmp = fromDisk(ctx, url);
            if (bmp == null) {
                bmp = download(url);
                if (bmp != null) saveDisk(ctx, url, bmp);
            }
            if (bmp == null) return;
            MEM.put(url, bmp);
            final Bitmap done = bmp;
            UI.post(() -> {
                Object tag = view.getTag();
                if (url.equals(tag)) view.setImageBitmap(done);
            });
        });
    }

    private static File fileFor(android.content.Context ctx, String url) {
        File dir = new File(ctx.getCacheDir(), "logos");
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, Integer.toHexString(url.hashCode()) + ".img");
    }

    private static Bitmap fromDisk(android.content.Context ctx, String url) {
        try {
            File f = fileFor(ctx, url);
            if (!f.exists() || f.length() == 0) return null;
            return BitmapFactory.decodeFile(f.getAbsolutePath());
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static void saveDisk(android.content.Context ctx, String url, Bitmap bmp) {
        try (FileOutputStream out = new FileOutputStream(fileFor(ctx, url))) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
        } catch (Exception ignored) { }
    }

    private static Bitmap download(String url) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(6000);
            c.setReadTimeout(8000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", "YamanTV/0.3.4");
            try (InputStream in = c.getInputStream()) {
                return BitmapFactory.decodeStream(in);
            }
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
