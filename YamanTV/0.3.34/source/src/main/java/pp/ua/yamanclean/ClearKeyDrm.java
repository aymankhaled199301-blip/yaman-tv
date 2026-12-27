package pp.ua.yamanclean;

import android.media.DeniedByServerException;
import android.media.MediaCryptoException;
import android.media.MediaDrmException;
import android.media.NotProvisionedException;
import android.os.PersistableBundle;
import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.DrmInitData;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.decoder.CryptoConfig;
import androidx.media3.exoplayer.drm.ExoMediaDrm;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 0.3.29: جسر ClearKey فوق مشغّل النظام.
 *
 * قنوات مثل STARZPLAY تكون ملفاتها معلَّمة Widevine فقط، فيرسل ExoPlayer طلب مفتاح بصيغة Widevine
 * فيرفضه ClearKey. هذا الجسر يستبدل بيانات الطلب بصيغة ClearKey {"kids":[...]} المبنية من المفتاح
 * الموجود في الكتالوج، ثم يمرر كل شيء آخر لمشغّل النظام كما هو (نفس أسلوب ClearKeyDrm في يمان اف ام).
 */
@UnstableApi
final class ClearKeyDrm implements ExoMediaDrm {

    private final ExoMediaDrm base;
    private final byte[] initData;

    /**
     * 0.3.33: مشغّل ClearKey في أندرويد يقرأ الـinitData كصندوق PSSH حقيقي (وليس JSON)،
     * فنمرّر صندوق PSSH المبني من kid المفتاح (MpdRewrite.buildPssh).
     */
    ClearKeyDrm(ExoMediaDrm base, byte[] initData) {
        this.base = base;
        this.initData = initData;
    }

    @Override
    public KeyRequest getKeyRequest(byte[] scope, @Nullable List<DrmInitData.SchemeData> schemeDatas, int keyType, @Nullable HashMap<String, String> optionalParameters) throws NotProvisionedException {
        List<DrmInitData.SchemeData> clear = new ArrayList<>();
        clear.add(new DrmInitData.SchemeData(C.CLEARKEY_UUID, "video/mp4", initData));
        return base.getKeyRequest(scope, clear, keyType, optionalParameters);
    }

    @Override public void setOnEventListener(@Nullable OnEventListener listener) { base.setOnEventListener(listener); }
    @Override public void setOnKeyStatusChangeListener(@Nullable OnKeyStatusChangeListener listener) { base.setOnKeyStatusChangeListener(listener); }
    @Override public void setOnExpirationUpdateListener(@Nullable OnExpirationUpdateListener listener) { base.setOnExpirationUpdateListener(listener); }
    @Override public byte[] openSession() throws MediaDrmException { return base.openSession(); }
    @Override public void closeSession(byte[] sessionId) { base.closeSession(sessionId); }
    @Override public byte[] provideKeyResponse(byte[] scope, byte[] response) throws NotProvisionedException, DeniedByServerException { return base.provideKeyResponse(scope, response); }
    @Override public ProvisionRequest getProvisionRequest() { return base.getProvisionRequest(); }
    @Override public void provideProvisionResponse(byte[] response) throws DeniedByServerException { base.provideProvisionResponse(response); }
    @Override public Map<String, String> queryKeyStatus(byte[] sessionId) { return base.queryKeyStatus(sessionId); }
    @Override public boolean requiresSecureDecoder(byte[] sessionId, String mimeType) { return base.requiresSecureDecoder(sessionId, mimeType); }
    @Override public void acquire() { base.acquire(); }
    @Override public void release() { base.release(); }
    @Override public void restoreKeys(byte[] sessionId, byte[] keySetId) { base.restoreKeys(sessionId, keySetId); }
    @Override public PersistableBundle getMetrics() { return base.getMetrics(); }
    @Override public String getPropertyString(String propertyName) { return base.getPropertyString(propertyName); }
    @Override public byte[] getPropertyByteArray(String propertyName) { return base.getPropertyByteArray(propertyName); }
    @Override public void setPropertyString(String propertyName, String value) { base.setPropertyString(propertyName, value); }
    @Override public void setPropertyByteArray(String propertyName, byte[] value) { base.setPropertyByteArray(propertyName, value); }
    @Override public CryptoConfig createCryptoConfig(byte[] sessionId) throws MediaCryptoException { return base.createCryptoConfig(sessionId); }
    @Override public int getCryptoType() { return base.getCryptoType(); }
}
