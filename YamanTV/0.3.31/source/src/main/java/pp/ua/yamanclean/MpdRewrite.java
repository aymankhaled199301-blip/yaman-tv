package pp.ua.yamanclean;

/**
 * ملف MpdRewrite: يعترض طلب ملف b(MPD) ويستبدل معرّف Widevine بمعرّف ClearKey.
 *
 * 0.3.31: قنوات مثل STARZPLAY ملف MPD عندها معلَّم Widevine فقط (بدون ClearKey)،
 * وExoPlayer يرشّح جلسات التشفير حسب المعرّف الموجود في الملف، فلا يصل طلب المفتاح
 * إلى جسر ClearKey أبداً. الحل: نقرأ نص MPD ونستبدل
 *   edef8ba9-79d6-4ace-a3c8-27dcd51d21ed (Widevine)
 * بـ
 *    e2719d58-a985-b3c9-781a-b030af78d30e (ClearKey)
 * ثم نمرّر النص المعدّل للمشغّل بدل الأصلي، فينشئ جلسة ClearKey ويطلب المفتاح عبرها.
 */

import android.net.Uri;

import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.TransferListener;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

@UnstableApi
final class MpdRewrite implements DataSource {

    private static final String WIDEVINE = "edef8ba9-79d6-4ace-a3c8-27dcd51d21ed";
    private static final String CLEARKEY = "e2719d58-a985-b3c9-781a-b030af78d30e";

    private final DataSource.Factory upstreamFactory;
    private final String manifestUrl;

    private DataSource upstream;
    private ByteArrayInputStream body;
    private Uri uri;
    private long bytesRemaining;

    MpdRewrite(DataSource.Factory upstreamFactory, String manifestUrl) {
        this.upstreamFactory = upstreamFactory;
        this.manifestUrl = manifestUrl;
    }

    @Override
    public void addTransferListener(TransferListener transferListener) {
        // لا شيء: الاستماع للتحميل غير مطلوب لملف صغير نعدّله
    }

    @Override
    public long open(DataSpec dataSpec) throws IOException {
        uri = dataSpec.uri;
        String requested = uri.toString();
        boolean isManifest = requested.equals(manifestUrl)
                || requested.split("\\?", 2)[0].equals(manifestUrl.split("\\?", 2)[0]);
        if (!isManifest) {
            upstream = upstreamFactory.createDataSource();
            return upstream.open(dataSpec);
        }
        // قراءة الملف كاملاً عبر مصدر الشبكة العادي
        DataSource src = upstreamFactory.createDataSource();
        byte[] raw = readAll(src, dataSpec);
        String text = new String(raw, StandardCharsets.UTF_8);
        String lower = text.toLowerCase();
        if (lower.contains(WIDEVINE)) {
            text = text.replace(WIDEVINE, CLEARKEY).replace(WIDEVINE.toUpperCase(), CLEARKEY);
        }
        byte[] fixed = text.getBytes(StandardCharsets.UTF_8);
        body = new ByteArrayInputStream(fixed);
        bytesRemaining = fixed.length;
        return bytesRemaining;
    }

    private static byte[] readAll(DataSource src, DataSpec spec) throws IOException {
        long len = src.open(spec);
        if (len > 8 * 1024 * 1024) len = 8 * 1024 * 1024; // حد آمن 8 ميجا
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        long total = 0;
        while ((n = src.read(buf, 0, buf.length)) != C.RESULT_END_OF_INPUT) {
            out.write(buf, 0, n);
            total += n;
            if (len > 0 && total >= len) break;
            if (total > 8 * 1024 * 1024) break;
        }
        src.close();
        return out.toByteArray();
    }

    @Override
    public int read(byte[] buffer, int offset, int length) throws IOException {
        if (body == null) return upstream != null ? upstream.read(buffer, offset, length) : C.RESULT_END_OF_INPUT;
        if (length == 0) return 0;
        if (bytesRemaining <= 0) return C.RESULT_END_OF_INPUT;
        int n = body.read(buffer, offset, (int) Math.min(length, bytesRemaining));
        if (n <= 0) return C.RESULT_END_OF_INPUT;
        bytesRemaining -= n;
        return n;
    }

    @Nullable
    @Override
    public Uri getUri() {
        return uri;
    }

    @Override
    public void close() throws IOException {
        body = null;
        if (upstream != null) {
            try { upstream.close(); } finally { upstream = null; }
        }
    }
}
