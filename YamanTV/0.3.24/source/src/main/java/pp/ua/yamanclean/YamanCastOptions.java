package pp.ua.yamanclean;

/**
 * ملف YamanCastOptions: إعدادات مستقبل Cast وخصائص التطبيق للبث.
 */

import android.content.Context;
import com.google.android.gms.cast.CastMediaControlIntent;
import com.google.android.gms.cast.framework.CastOptions;
import com.google.android.gms.cast.framework.OptionsProvider;
import com.google.android.gms.cast.framework.SessionProvider;
import com.google.android.gms.cast.framework.media.CastMediaOptions;
import java.util.Collections;
import java.util.List;

/** Google's hosted Default Media Receiver. There is no Yaman receiver site or account. */
public final class YamanCastOptions implements OptionsProvider {
    @Override public CastOptions getCastOptions(Context context) {
        return new CastOptions.Builder()
            .setReceiverApplicationId(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID)
            .setCastMediaOptions(new CastMediaOptions.Builder().setNotificationOptions(null).build())
            .build();
    }
    @Override public List<SessionProvider> getAdditionalSessionProviders(Context context) {
        return Collections.emptyList();
    }
}
