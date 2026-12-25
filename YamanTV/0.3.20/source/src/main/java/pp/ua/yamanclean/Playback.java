package pp.ua.yamanclean;

/**
 * ملف Playback: واجهة المشغّل المشتركة + LocalMedia (مشغّل ExoPlayer بسيط للعينات والاختبارات).
 */

import android.content.Context;
import android.net.Uri;
import android.view.LayoutInflater;
import android.view.View;
import androidx.media3.common.*;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.*;
import androidx.media3.datasource.okhttp.OkHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;
import java.io.IOException;
import java.util.*;

interface Playback {
    interface Listener { void first(long id); void fail(long id); void update(long id,boolean waiting,boolean playing); void end(long id); }
    final class Choice {
        final String label; final Runnable apply;
        Choice(String l,Runnable a){label=l;apply=a;}
    }
    View view();
    void start(Catalog.Feed feed,long id,Listener l);
    void clear();
    void toggle();
    void pause();
    void seekStart();
    void seekNearEdge();
    void zoom(boolean fill);
    List<Choice> choices(int type);
}

@UnstableApi final class LocalMedia implements Playback {
    private final Context context;
    private final PlayerView view;
    private ExoPlayer active;
    private boolean fixture;
    private int qualityLimit=Integer.MAX_VALUE;
    LocalMedia(Context c){context=c;view=(PlayerView)LayoutInflater.from(c).inflate(R.layout.local_player,null);view.setUseController(false);view.setKeepContentOnPlayerReset(false);view.setFocusable(false);}
    @Override public View view(){return view;}
    @Override public void start(Catalog.Feed feed,long id,Listener l){
        clear();
        fixture=feed.external==null;
        DataSource.Factory factory=feed.external==null?()->new EmbeddedSource(context):providerFactory(feed.external);
        ExoPlayer next=new ExoPlayer.Builder(context).setMediaSourceFactory(new DefaultMediaSourceFactory(factory)).build();
        active=next; view.setPlayer(next);
        next.setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),true);
        if(qualityLimit!=Integer.MAX_VALUE) next.setTrackSelectionParameters(next.getTrackSelectionParameters().buildUpon().setMaxVideoSize(Integer.MAX_VALUE,qualityLimit).build());
        next.addListener(new Player.Listener(){
            @Override public void onRenderedFirstFrame(){if(active==next)l.first(id);}
            @Override public void onPlayerError(PlaybackException e){if(active==next)l.fail(id);}
            @Override public void onIsPlayingChanged(boolean now){if(active==next)l.update(id,next.getPlaybackState()==Player.STATE_BUFFERING,now);}
            @Override public void onPlaybackStateChanged(int s){if(active!=next)return;if(s==Player.STATE_ENDED)l.end(id);else l.update(id,s==Player.STATE_BUFFERING,next.isPlaying());}
        });
        next.setMediaItem(mediaItem(feed)); next.prepare(); next.play();
    }
    static MediaItem mediaItem(Catalog.Feed f){MediaItem.Builder b=new MediaItem.Builder().setUri(f.uri);if(f.adaptive)b.setMimeType(MimeTypes.APPLICATION_M3U8);if(f.adaptive&&f.external==null){b.setSubtitleConfigurations(Collections.singletonList(new MediaItem.SubtitleConfiguration.Builder(Uri.parse(Catalog.VTT)).setMimeType(MimeTypes.TEXT_VTT).setLanguage("ar").setLabel("ترجمة العينة").build()));}return b.build();}
    static DataSource.Factory providerFactory(LiveGate.Entry entry){return new OkHttpDataSource.Factory(LiveGate.client().addInterceptor(chain->{if(!LiveGate.streamRequestAllowed(entry,chain.request().url()))throw new IOException("Unapproved media origin/path");okhttp3.Response reply=chain.proceed(chain.request());if(reply.isRedirect()){reply.close();throw new IOException("Media redirect not allowed");}return reply;}).build()).setUserAgent(LiveGate.AGENT);}
    @Override public void clear(){ExoPlayer old=active;active=null;view.setPlayer(null);if(old!=null)old.release();}
    @Override public void toggle(){if(active==null)return;if(active.getPlayWhenReady())active.pause();else active.play();}
    @Override public void pause(){if(active!=null)active.pause();}
    @Override public void seekStart(){if(active!=null&&active.isCurrentMediaItemSeekable())active.seekTo(0);}
    @Override public void seekNearEdge(){if(active!=null&&active.isCurrentMediaItemSeekable()){long t=active.getDuration();if(t!=C.TIME_UNSET)active.seekTo(Math.max(0,t-2500));}}
    @Override public void zoom(boolean fill){view.setResizeMode(fill?AspectRatioFrameLayout.RESIZE_MODE_ZOOM:AspectRatioFrameLayout.RESIZE_MODE_FIT);}
    @Override public List<Choice> choices(int type){
        ExoPlayer p=active;if(p==null)return Collections.emptyList();List<Choice> items=new ArrayList<>(); Set<String> seen=new HashSet<>();
        for(Tracks.Group group : p.getCurrentTracks().getGroups()){
            if(group.getType()!=type)continue;
            for(int i=0;i<group.length;i++){
                if(!group.isTrackSupported(i))continue;Format f=group.getTrackFormat(i);
                String name=type==C.TRACK_TYPE_VIDEO?(f.height>0?f.height+"p":null):type==C.TRACK_TYPE_AUDIO?("ar".equals(f.language)?(fixture?"العربية (نغمة العينة)":"العربية"):"en".equals(f.language)?(fixture?"English (test tone)":"English"):f.label):f.label!=null?f.label:"الترجمة";
                if(name==null||!seen.add(name))continue;
                final int idx=i;
                if(type==C.TRACK_TYPE_VIDEO)items.add(new Choice(name,()->manualVideo(p,group,idx,f.height)));
                else items.add(new Choice(name,()->{if(active==p)p.setTrackSelectionParameters(p.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(type,false).setOverrideForType(new TrackSelectionOverride(group.getMediaTrackGroup(),idx)).build());}));
            }
        }
        if(type==C.TRACK_TYPE_VIDEO){if(items.size()<2)return Collections.emptyList();items.sort(Comparator.comparingInt(a->Integer.parseInt(a.label.replace("p",""))));int lowest=Integer.parseInt(items.get(0).label.replace("p",""));items.add(0,new Choice("توفير البيانات",()->limit(p,lowest)));items.add(0,new Choice("تلقائية",()->limit(p,Integer.MAX_VALUE)));}
        if(type==C.TRACK_TYPE_AUDIO&&items.size()<2)return Collections.emptyList();
        if(type==C.TRACK_TYPE_TEXT&&!items.isEmpty())items.add(0,new Choice("إيقاف الترجمة",()->{if(active==p)p.setTrackSelectionParameters(p.getTrackSelectionParameters().buildUpon().clearOverridesOfType(type).setTrackTypeDisabled(type,true).build());}));
        return items;
    }
    private void manualVideo(ExoPlayer p,Tracks.Group group,int idx,int height){if(active!=p)return;qualityLimit=height;p.setTrackSelectionParameters(p.getTrackSelectionParameters().buildUpon().setMaxVideoSize(Integer.MAX_VALUE,Integer.MAX_VALUE).setOverrideForType(new TrackSelectionOverride(group.getMediaTrackGroup(),idx)).build());}
    private void limit(ExoPlayer p,int h){if(active!=p)return;qualityLimit=h;p.setTrackSelectionParameters(p.getTrackSelectionParameters().buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO).setMaxVideoSize(Integer.MAX_VALUE,h).build());}
    @UnstableApi static final class EmbeddedSource implements DataSource {
        final AssetDataSource asset;
        EmbeddedSource(Context c){asset=new AssetDataSource(c);}
        @Override public long open(DataSpec spec)throws IOException{if(!Catalog.pathAllowed(spec.uri.toString()))throw new IOException("Unapproved fixture path");return asset.open(spec);}
        @Override public int read(byte[] dst,int offset,int size)throws IOException{return asset.read(dst,offset,size);}
        @Override public void close()throws IOException{asset.close();}
        @Override public Uri getUri(){return asset.getUri();}
        @Override public void addTransferListener(TransferListener l){asset.addTransferListener(l);}
    }
}
