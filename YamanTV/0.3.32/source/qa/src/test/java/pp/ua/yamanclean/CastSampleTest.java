package pp.ua.yamanclean;

import com.google.android.gms.cast.CastMediaControlIntent;
import com.google.android.gms.cast.MediaInfo;
import com.google.android.gms.cast.MediaLoadRequestData;
import com.google.android.gms.cast.MediaMetadata;
import com.google.android.gms.cast.framework.CastState;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
public class CastSampleTest {
    @Test public void usesGoogleDefaultReceiverWithNoThirdPartyRegistration(){
        YamanCastOptions provider=new YamanCastOptions();
        assertEquals(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID,provider.getCastOptions(RuntimeEnvironment.getApplication()).getReceiverApplicationId());
        assertTrue(provider.getAdditionalSessionProviders(RuntimeEnvironment.getApplication()).isEmpty());
    }
    @Test public void loadIsFixedLicensedHttpsHlsAndCarriesNoCredentials(){
        MediaLoadRequestData request=CastSample.request();MediaInfo media=request.getMediaInfo();
        assertNotNull(media);assertEquals(CastSample.URL,media.getContentId());
        assertTrue(media.getContentId().startsWith("https://test-streams.mux.dev/"));
        assertEquals(MediaInfo.STREAM_TYPE_BUFFERED,media.getStreamType());
        assertEquals("application/x-mpegURL",media.getContentType());
        assertEquals("Big Buck Bunny",media.getMetadata().getString(MediaMetadata.KEY_TITLE));
        assertEquals(CastSample.CREDIT,media.getMetadata().getString(MediaMetadata.KEY_SUBTITLE));
        assertNull(request.getCredentials());assertNull(request.getCustomData());
    }
    @Test public void buttonShowsOnlyKnownCastStatesAndPlaybackNeedsConnectedUnrestrictedSession(){
        assertFalse(CastSample.showPicker(CastState.NO_DEVICES_AVAILABLE));
        assertTrue(CastSample.showPicker(CastState.NOT_CONNECTED));
        assertTrue(CastSample.showPicker(CastState.CONNECTING));
        assertTrue(CastSample.showPicker(CastState.CONNECTED));
        assertFalse(CastSample.allowLoad(false,CastState.NO_DEVICES_AVAILABLE));
        assertFalse(CastSample.allowLoad(false,CastState.NOT_CONNECTED));
        assertFalse(CastSample.allowLoad(false,CastState.CONNECTING));
        assertTrue(CastSample.allowLoad(false,CastState.CONNECTED));
        assertFalse(CastSample.allowLoad(true,CastState.CONNECTED));
    }
}
