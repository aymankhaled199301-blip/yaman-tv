package pp.ua.yamanclean;

/**
 * ملف MpdRewrite: يعترض طلب ملف MPD ويحوّل تعريف التشفير من Widevine إلى ClearKey.
 *
 * 0.3.31: قنوات مثل STARZPLAY ملف MPD عندها معلَّم Widevine فقط (وبلا PSSH)، وExoPlayer
 * يرشّح جلسات التشفير حسب المعرّف الموجود في الملف فلا يصل طلب المفتاح إلى جسر ClearKey.
 * 0.3.32: صار لا يكفي استبدال المعرّف، لأن ExoPlayer يشترط وجود «بيانات» (PSSH) مع
 * الـContentProtection وإلا يرفعه ويقول «Media does not support uuid».
 * الحل:
 *   1) نستبدل edef8ba9-79d6-4ace-a3c8-27dcd51d21ed (Widevine)
 *      بـ e2719d58-a985-b3c9-781a-b030af78d30e (ClearKey).
 *   2) نضيف داخل نفس العنصر وسم <cenc:pssh> يحمل صندوق PSSH صغيراً صحيح البناء بمعرّف
 *      ClearKey و kid المفتاح (المحتوى نفسه لا يستخدمه الجسر، المطلوب فقط أن يكون غير فارغ).
 */

import android.net.Uri;
import android.util.Base64;

import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.TransferListener;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

@UnstableApi
final class MpdRewrite implements DataSource {

    private static final String WIDEVINE = "edef8ba9-79d6-4ace-a3c8-27dcd51d21ed";
    private static final String CLEARKEY = "e2719d58-a985-b3c9-781a-b030af78d30e";

    private final DataSource.Factory upstreamFactory;
    private final String manifestUrl;
    private final String psshBase64;

    private DataSource upstream;
    private ByteArrayInputStream body;
    private Uri uri;
    private long bytesRemaining;

    /** kids: قائمة "kid:key" من الكتالوج (نأخذ kid منها لبناء PSSH). */
    MpdRewrite(DataSource.Factory upstreamFactory, String manifestUrl, List<String> kids) {
        this.upstreamFactory = upstreamFactory;
        this.manifestUrl = manifestUrl;
        this.psshBase64 = Base64.encodeToString(buildPssh(kids), Base64.NO_WRAP);
    }

    /** يبني صندوق PSSH (إصدار 1) بمعرّف ClearKey و kid المفتاح. */
    static byte[] buildPssh(List<String> keys) {
        byte[] uuid = hexToBytes(CLEARKEY.replace("-", ""));
        byte[] kid = null;
        if (keys != null) {
            for (String pair : keys) {
                if (pair == null) continue;
                String[] parts = pair.trim().split(":");
                if (parts.length >= 2) {
                    byte[] k = hexToBytes(parts[0]);
                    if (k != null && k.length == 16) { kid = k; break; }
                }
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int size = kid != null ? (4 + 4 + 4 + 16 + 4 + 16 + 4) : (4 + 4 + 4 + 16 + 4);
        writeInt(out, size);
        out.write('p'); out.write('s'); out.write('s'); out.write('h');
        writeInt(out, 0x01000000); // version=1, flags=0
        out.write(uuid, 0, 16);
        if (kid != null) {
            writeInt(out, 1);
            out.write(kid, 0, 16);
        }
        writeInt(out, 0); // حجم البيانات الإضافية = 0
        return out.toByteArray();
    }

    private static void writeInt(ByteArrayOutputStream out, int v) {
        out.write((v >>> 24) & 0xff);
        out.write((v >>> 16) & 0xff);
        out.write((v >>> 8) & 0xff);
        out.write(v & 0xff);
    }

    @Nullable
    private static byte[] hexToBytes(String hex) {
        if (hex == null) return null;
        String s = hex.trim();
        if (s.length() % 2 != 0) return null;
        byte[] out = new byte[s.length() / 2];
        try {
            for (int i = 0; i < out.length; i++) {
                out[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
            }
            return out;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** يستبدل المعرّف ويضيف cenc:pssh داخل عناصر ContentProtection التي تشير لـClearKey. */
    static String rewrite(String text, String psshBase64) {
        String lower = text.toLowerCase();
        if (lower.contains(WIDEVINE)) {
            text = text.replace(WIDEVINE, CLEARKEY);
        }
        StringBuilder out = new StringBuilder(text.length() + 512);
        int pos = 0;
        final String open = "<ContentProtection";
        while (true) {
            int start = text.indexOf(open, pos);
            if (start < 0) { out.append(text, pos, text.length()); break; }
            int gt = text.indexOf('>', start);
            if (gt < 0) { out.append(text, pos, text.length()); break; }
            String tag = text.substring(start, gt + 1);
            boolean selfClosing = tag.endsWith("/>");
            boolean clearKey = tag.toLowerCase().contains(CLEARKEY);
            out.append(text, pos, start);
            if (clearKey && selfClosing && !tag.contains("pssh")) {
                // نحوّل الوسم إلى وسم مفتوح ثم نضيف PSSH ثم نغلقه
                out.append(tag, 0, tag.length() - 2).append('>');
                out.append("<cenc:pssh>").append(psshBase64).append("</cenc:pssh>");
                out.append("</ContentProtection>");
            } else {
                out.append(tag);
            }
            pos = gt + 1;
        }
        return out.toString();
    }

    @Override
    public void addTransferListener(TransferListener transferListener) {
        // لا شيء: الملف صغير ونعدّله قبل تمريره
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
        DataSource src = upstreamFactory.createDataSource();
        byte[] raw = readAll(src, dataSpec);
        String text = new String(raw, StandardCharsets.UTF_8);
        text = rewrite(text, psshBase64);
        byte[] fixed = text.getBytes(StandardCharsets.UTF_8);
        body = new ByteArrayInputStream(fixed);
        bytesRemaining = fixed.length;
        return bytesRemaining;
    }

    private static byte[] readAll(DataSource src, DataSpec spec) throws IOException {
        long len = src.open(spec);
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
