package pp.ua.yamanclean;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 0.3.27: حل روابط التحويل — إذا كان السيرفر صفحة/iframe بدل بث مباشر،
 * نقرأ الصفحة ونستخرج منها أول رابط بث (m3u8 أو mpd) بنفس أسلوب دراما لايف.
 */
final class Resolve {
    private Resolve() {}

    private static final Pattern STREAM = Pattern.compile("(?i)(https?://[^\\s\"'<>\\\\]+?\\.(?:m3u8|mpd)[^\\s\"'<>\\\\]*)");
    private static final Pattern IFRAME = Pattern.compile("(?i)<(?:iframe|source|video)[^>]+src\\s*=\\s*[\"']([^\"']+)[\"']");

    /** هل الرابط بث مباشر جاهز؟ */
    static boolean direct(String url) {
        if (url == null) return false;
        String u = url.toLowerCase();
        return u.contains(".m3u8") || u.contains(".mpd");
    }

    /** يحاول استخراج رابط بث من صفحة أو iframe؛ يرجع null إذا ما لقى. */
    static String resolve(String url, String ua, String referer) {
        try {
            String found = scan(url, ua, referer, 0);
            if (found != null) return found;
        } catch (Exception ignored) {}
        return null;
    }

    private static String scan(String url, String ua, String referer, int depth) {
        if (url == null || depth > 2) return null;
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setInstanceFollowRedirects(true);
            c.setConnectTimeout(12000);
            c.setReadTimeout(15000);
            c.setRequestProperty("Accept", "*/*");
            if (ua != null && !ua.isEmpty()) c.setRequestProperty("User-Agent", ua);
            if (referer != null && !referer.isEmpty()) c.setRequestProperty("Referer", referer);
            c.connect();
            if (c.getResponseCode() != 200) return null;
            InputStream in = c.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n, total = 0;
            while ((n = in.read(buf)) > 0 && total < 400000) { out.write(buf, 0, n); total += n; }
            in.close();
            String body = out.toString("UTF-8");

            Matcher m = STREAM.matcher(body);
            if (m.find()) return m.group(1).replace("&amp;", "&");

            Matcher f = IFRAME.matcher(body);
            if (f.find()) {
                String src = f.group(1);
                if (src.startsWith("//")) src = "https:" + src;
                if (src.startsWith("/")) { URL base = new URL(url); src = base.getProtocol() + "://" + base.getHost() + src; }
                if (direct(src)) return src;
                return scan(src, ua, referer, depth + 1);
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.disconnect();
        }
        return null;
    }
}
