package pp.ua.yamanclean;

/**
 * ملف MainActivity: الشاشة الرئيسية — قائمة القنوات (على دفعات)، البحث والتصفية، الأقسام والدول، المفضلة، والمشغّل والسيرفرات.
 */

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.*;
import android.media.AudioManager;
import android.os.*;
import android.provider.Settings;
import android.text.*;
import android.util.*;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.view.accessibility.AccessibilityManager;
import android.widget.*;
import androidx.fragment.app.FragmentActivity;
import androidx.mediarouter.app.MediaRouteButton;
import androidx.media3.common.C;
import com.google.android.gms.cast.framework.*;
import com.google.android.gms.cast.framework.media.RemoteMediaClient;
import com.google.android.gms.common.ConnectionResult;
import com.google.android.gms.common.GoogleApiAvailability;
import androidx.media3.common.util.UnstableApi;
import org.json.JSONException;
import java.util.*;
import java.util.concurrent.*;

@UnstableApi public class MainActivity extends FragmentActivity implements Playback.Listener {
    static final int BLACK=0xff050b10, MOVIE_INK=0xfffbf4e9, MOVIE_MUTED=0xffadc0c9;
    int INK,MUTED,BACK,PANEL,EDGE,ACCENT,BROWSE_RAIL,BROWSE_RULE,RAIL_SELECTED,ROW_SELECTED,DARK,FOCUS,EMBLEM,movieAccent;
    boolean english,day;
    CoolPalette palette=CoolPalette.OCEAN;
    ImageButton headerSettings;
    String tr(String input){return english?UiWords.english(input):input;}
    String num(int n){return english?Integer.toString(n):Catalog.arabic(n);}
    String channelTitle(Catalog.Channel channel){return english&&channel.live==null?channel.english:channel.title;}
    void colors(){
        movieAccent=palette.highlight;
        if(day){INK=0xff182833;MUTED=0xff465d6d;BACK=palette.dayBase;PANEL=0xffffffff;EDGE=0xffadbdc7;ACCENT=palette.dayInk;BROWSE_RAIL=palette.dayPanel;BROWSE_RULE=0xffcbd6de;RAIL_SELECTED=palette.daySelection;ROW_SELECTED=palette.daySelection;DARK=palette.dayPanel;FOCUS=palette.daySelection;EMBLEM=palette.dayPanel;}
        else{INK=0xffedf5fb;MUTED=0xffadc2d1;BACK=palette.nightBase;PANEL=palette.nightPanel;EDGE=0xff445c70;ACCENT=palette.highlight;BROWSE_RAIL=palette.nightPanel;BROWSE_RULE=0xff394c60;RAIL_SELECTED=palette.nightSelection;ROW_SELECTED=palette.nightSelection;DARK=palette.nightPanel;FOCUS=palette.nightSelection;EMBLEM=palette.nightSelection;}
    }
    int languageDirection(){return english?View.LAYOUT_DIRECTION_LTR:View.LAYOUT_DIRECTION_RTL;}
    int languageTextDirection(){return english?View.TEXT_DIRECTION_LTR:View.TEXT_DIRECTION_RTL;}
    String version(){try{return getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(PackageManager.NameNotFoundException e){throw new IllegalStateException(e);}}

    final List<Catalog.Channel> channels=new ArrayList<>();
    final ExecutorService checks=Executors.newSingleThreadExecutor();
    final LiveGate liveGate=new LiveGate();
    final Set<String> saved=new HashSet<>();
    final List<String> recent=new ArrayList<>();
    final Switcher switcher=new Switcher();
    final Handler timer=new Handler(Looper.getMainLooper());
    static final int FIND_PLAY=101, FIND_CHANNEL_FIRST=102, FIND_PACKAGE_ALL=103;
    LinearLayout root, header, columns, groups, rows, stage, screenControls, footer, buttonRow;
    ScrollView groupScroll, channelScroll;
    HorizontalScrollView serverStrip;
    LinearLayout serverRow;
    Catalog.Channel serverChannel;
    int renderedServer=-2;
    FrameLayout videoBox, overlay;
    TextView caption, epgNow, epgNext, retry, packsControl;
    ImageButton playToggle, fullControl, playerSettings;
    EditText search;
    View spinner, chooseVideo, playerTarget;
    SharedPreferences prefs;
    Playback player;
    Catalog.Channel selected;
    String group=Catalog.LIVE,query="";
    boolean countries=false, replaying=false, full=false, pip=false, television, stopping=false;
    String dimension=Catalog.SECTION;
    long actionTime, liveRequest;
    boolean checkingLive, gateDenied, toolsVisible;
    Runnable hideTools;
    TextView footLabel;
    Runnable deadline;
    float gestureStartX,gestureStartY,initialBrightness;
    int initialVolume;
    boolean gestureHandled,gestureRejected,gestureVolumeSide;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        television=isTv();
        if(!television)setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        prefs=getSharedPreferences("unified-browse",MODE_PRIVATE);
        player=createPlayback();
        channels.addAll(Catalog.live(loadChannels()));
        Epg.loadCached(this);
        saved.addAll(Catalog.migrateIds(prefs.getStringSet("favorites",Collections.emptySet()),channels));
        String history=prefs.getString("recent","");if(!history.isEmpty())recent.addAll(Catalog.migrateIds(Arrays.asList(history.split(",")),channels));
        english=prefs.getBoolean("english",false);day=prefs.getBoolean("day",false);palette=CoolPalette.load(prefs.getString("palette",null));
        if(state!=null){group=state.getString("group",Catalog.LIVE);countries=state.getBoolean("countries",false);if(countries)dimension=Catalog.COUNTRY;query=state.getString("query","");}
        drawScene(false);
        refreshEpg();
        refreshRemoteChannels();
    }
    /** The bundled channels.json, unless a good copy of the external file is cached on the device. */
    List<LiveGate.Entry> loadChannels(){
        List<LiveGate.Entry> bundled=LiveGate.load(this);
        String cached=Channels.cached(this);
        if(cached!=null){try{List<LiveGate.Entry> remote=LiveGate.parse(cached);if(!remote.isEmpty())return remote;}catch(JSONException ignored){}}
        return bundled;
    }
    /** Refresh the external channels file in the background; the bundled list stays when it is unreachable. */
    /** 0.3.17: زر تحديث الكتالوج — يسحب channels.json من GitHub فوراً ويعرض النتيجة. */
    void refreshCatalogFromButton(){toast(tr("جارٍ تحديث الكتالوج…"));refreshRemoteChannels(true);}
    /** 0.3.30: يجلب دليل البرامج (epg.json) مرة عند فتح التطبيق في الخلفية ويعيد استخدام الكاش. */
    void refreshEpg(){
        checks.execute(()->{
            boolean updated=Epg.refresh(this);
            if(updated)runOnUiThread(()->{if(!stopping&&!isFinishing()&&!isDestroyed())updateEpg();});
        });
    }
    /** 0.3.30: يحدّث سطري «الآن» و«التالي» تحت اسم القناة؛ يخفيهما إذا ما فيه بيانات. */
    void updateEpg(){
        if(epgNow==null||epgNext==null)return;
        Epg.Guide guide=selected!=null&&selected.live!=null?Epg.forChannel(selected.live.channelId):null;
        String nowLine=guide==null?null:Epg.nowLine(guide,tr("الآن: "));
        String nextLine=guide==null?null:Epg.nextLine(guide,tr("التالي: "));
        if(nowLine==null)epgNow.setVisibility(View.GONE);else{epgNow.setText(nowLine);epgNow.setVisibility(View.VISIBLE);}
        if(nextLine==null)epgNext.setVisibility(View.GONE);else{epgNext.setText(nextLine);epgNext.setVisibility(View.VISIBLE);}
    }
    final Runnable epgTick=new Runnable(){@Override public void run(){if(stopping||isFinishing())return;updateEpg();timer.postDelayed(this,60000);}};
    /** سطر صغير لدليل البرامج تحت اسم القناة. */
    TextView epgLine(){
        TextView t=text("",11,MUTED,false);t.setTextDirection(languageTextDirection());t.setGravity((english?Gravity.LEFT:Gravity.RIGHT)|Gravity.CENTER_VERTICAL);t.setPaddingRelative(d(4),0,d(4),d(1));t.setSingleLine(true);t.setEllipsize(TextUtils.TruncateAt.END);t.setVisibility(View.GONE);return t;
    }
    void refreshRemoteChannels(){
        refreshRemoteChannels(false);
    }
    void refreshRemoteChannels(boolean fromButton){
        checks.execute(()->{
            String json=Channels.fetch(Channels.REMOTE);
            if(json==null){if(fromButton)runOnUiThread(()->toast(tr("ما قدرنا نوصل للكتالوج — تأكد من الإنترنت")));return;}
            List<LiveGate.Entry> parsed;
            try{parsed=LiveGate.parse(json);}catch(JSONException e){return;}
            final List<LiveGate.Entry> fresh=parsed;
            runOnUiThread(()->{if(stopping||isFinishing()||isDestroyed())return;applyRemoteChannels(json,fresh);if(fromButton)toast(tr("تم تحديث الكتالوج"));});
        });
    }
    void applyRemoteChannels(String json,List<LiveGate.Entry> fresh){
        List<Catalog.Channel> next=new ArrayList<>(Catalog.live(fresh));
        if(selected!=null&&selected.live!=null){cancelDeadline();player.clear();switcher.clear();secureLive(false);selected=null;checkingLive=false;gateDenied=false;}
        Channels.cache(this,json);
        channels.clear();channels.addAll(next);
        drawScene(true);
        if(retryId!=null){String want=retryId;retryId=null;for(Catalog.Channel c:channels){if(c.id.equals(want)){selectAndStart(c);break;}}}
    }
    void drawScene(boolean returning){
        int oldRows=channelScroll==null?0:channelScroll.getScrollY(),oldGroups=groupScroll==null?0:groupScroll.getScrollY();
        cancelToolsTimer();colors();
        getWindow().setStatusBarColor(BACK);getWindow().setNavigationBarColor(BACK);
        if(!full){int bars=day?View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR:0;if(day&&Build.VERSION.SDK_INT>=26)bars|=View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;getWindow().getDecorView().setSystemUiVisibility(bars);}
        serverChannel=null;renderedServer=-2;
        root=column(); root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);root.setBackgroundColor(BACK);root.setFocusableInTouchMode(true);setContentView(root);
        header=line();header.setGravity(Gravity.CENTER_VERTICAL);root.addView(header,new LinearLayout.LayoutParams(-1,d(television?49:53)));
        ImageView logo=new ImageView(this);logo.setImageResource(R.drawable.yaman_logo_alpha);logo.setScaleType(ImageView.ScaleType.FIT_CENTER);logo.setContentDescription(tr("شعار يمان تي في"));header.addView(logo,new LinearLayout.LayoutParams(d(42),d(42)));
        TextView word=text("YAMAN TV",television?24:21,INK,true);word.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);word.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);word.setPaddingRelative(d(8),0,d(8),0);header.addView(word,new LinearLayout.LayoutParams(0,-1,1));
        headerSettings=new ImageButton(this);headerSettings.setScaleType(ImageView.ScaleType.CENTER_INSIDE);headerSettings.setBackground(browseGroup(false));headerSettings.setFocusable(true);headerSettings.setFocusableInTouchMode(television);setGlyph(headerSettings,R.drawable.header_settings,tr("الإعدادات"));headerSettings.setImageTintList(android.content.res.ColorStateList.valueOf(INK));headerSettings.setOnClickListener(v->settingsMenu());header.addView(headerSettings,new LinearLayout.LayoutParams(d(48),d(48)));
        // 0.3.17: زر تحديث الكتالوج بجوار زر الإعدادات
        TextView refresh=control("⟳",()->refreshCatalogFromButton());refresh.setTextSize(22);refresh.setTextColor(INK);refresh.setGravity(Gravity.CENTER);refresh.setBackground(browseGroup(false));refresh.setContentDescription(tr("تحديث الكتالوج"));refresh.setFocusable(true);refresh.setFocusableInTouchMode(television);header.addView(refresh,new LinearLayout.LayoutParams(d(44),d(44)));
        search=new EditText(this);search.setSingleLine();search.setTextSize(15);search.setTextColor(INK);search.setHintTextColor(MUTED);search.setHint(tr("ابحث عن قناة بالعربي أو الإنجليزي"));search.setContentDescription(tr("ابحث عن قناة بالعربي أو الإنجليزي"));search.setPaddingRelative(d(13),0,d(13),0);search.setBackground(round(PANEL,12,EDGE));search.setTextDirection(languageTextDirection());search.setGravity((english?Gravity.LEFT:Gravity.RIGHT)|Gravity.CENTER_VERTICAL);root.addView(search,margin(d(45),3,8));
        stage=column(); stage.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        videoBox=new FrameLayout(this);videoBox.setBackground(round(BLACK,12,EDGE));videoBox.setClipToOutline(true);stage.addView(videoBox,new LinearLayout.LayoutParams(-1,d(videoHeight())));
        View playbackView=player.view();if(playbackView.getParent() instanceof ViewGroup)((ViewGroup)playbackView.getParent()).removeView(playbackView);videoBox.addView(playbackView,new FrameLayout.LayoutParams(-1,-1));
        overlay=new FrameLayout(this);overlay.setBackgroundColor(BLACK);videoBox.addView(overlay,new FrameLayout.LayoutParams(-1,-1));
        TextView placeholder=text(tr("اختر قناة للتشغيل"),15,MOVIE_MUTED,true);placeholder.setGravity(Gravity.CENTER);chooseVideo=placeholder;overlay.addView(placeholder,new FrameLayout.LayoutParams(-1,-1));
        spinner=new LoadingArc(); spinner.setContentDescription(tr("جارٍ التحميل"));overlay.addView(spinner,new FrameLayout.LayoutParams(d(38),d(38),Gravity.CENTER));
        retry=control(tr("أعد المحاولة"),()->restart());retry.setBackground(round(DARK,7,EDGE));FrameLayout.LayoutParams retr=new FrameLayout.LayoutParams(d(145),d(43),Gravity.CENTER);retr.topMargin=d(80);overlay.addView(retry,retr);
        playerTarget=new View(this);playerTarget.setId(FIND_PLAY);playerTarget.setContentDescription(tr("عرض أدوات المشغّل"));playerTarget.setFocusable(true);playerTarget.setFocusableInTouchMode(television);playerTarget.setBackground(playerFocus());playerTarget.setOnClickListener(v->setPlayerTools(!toolsVisible,true));videoBox.addView(playerTarget,new FrameLayout.LayoutParams(-1,-1));
        if(!television)playerTarget.setOnTouchListener(this::touch);
        overlay.bringToFront();
        screenControls=column();screenControls.setLayoutDirection(languageDirection());
        FrameLayout.LayoutParams cp=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);cp.bottomMargin=d(12);videoBox.addView(screenControls,cp);
        buttonRow=line();buttonRow.setGravity(Gravity.CENTER);screenControls.addView(buttonRow,new LinearLayout.LayoutParams(-2,-2));
        glyph(buttonRow,english?R.drawable.player_next_rtl:R.drawable.player_previous_rtl,tr("القناة السابقة"),()->{step(-1);refreshToolsTimer();});
        playToggle=glyph(buttonRow,R.drawable.player_play,tr("تشغيل"),()->{toggle();refreshToolsTimer();});playToggle.setId(View.generateViewId());
        glyph(buttonRow,english?R.drawable.player_previous_rtl:R.drawable.player_next_rtl,tr("القناة التالية"),()->{step(1);refreshToolsTimer();});
        fullControl=glyph(buttonRow,R.drawable.player_fullscreen,tr("ملء الشاشة"),()->setFull(!full));
        playerSettings=glyph(buttonRow,R.drawable.player_options,tr("خيارات المشغّل"),this::moreMenu);
        playerSettings.setBackground(playerSettingsFeedback());
        serverStrip=new HorizontalScrollView(this);serverStrip.setLayoutDirection(languageDirection());serverStrip.setHorizontalScrollBarEnabled(false);serverStrip.setOverScrollMode(View.OVER_SCROLL_NEVER);serverStrip.setFocusable(false);serverStrip.setPaddingRelative(d(10),0,d(10),0);
        serverRow=line();serverRow.setLayoutDirection(languageDirection());serverStrip.addView(serverRow,new FrameLayout.LayoutParams(-2,-2));
        FrameLayout.LayoutParams sv=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.RIGHT);sv.topMargin=d(6);videoBox.addView(serverStrip,sv);serverStrip.setVisibility(View.GONE);
        // 0.3.30: تحت الفيديو اسم القناة ثم سطرا «الآن/التالي» من دليل البرامج
        captions=column();captions.setLayoutDirection(languageDirection());stage.addView(captions,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout captionBar=line();captionBar.setGravity(Gravity.CENTER_VERTICAL);LinearLayout.LayoutParams captionParams=new LinearLayout.LayoutParams(-1,d(44));captionParams.topMargin=d(1);captionParams.bottomMargin=d(2);captions.addView(captionBar,captionParams);
        caption=text(television?tr("اضغط موافق على المشغّل لإظهار الأدوات"):tr("المس المشغّل لإظهار الأدوات"),12,MUTED,false);caption.setTextDirection(languageTextDirection());caption.setGravity((english?Gravity.LEFT:Gravity.RIGHT)|Gravity.CENTER_VERTICAL);caption.setMaxLines(2);caption.setEllipsize(TextUtils.TruncateAt.END);captionBar.addView(caption,new LinearLayout.LayoutParams(0,-1,1));
        epgNow=epgLine();epgNext=epgLine();captions.addView(epgNow,new LinearLayout.LayoutParams(-1,-2));captions.addView(epgNext,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout browse=column();browse.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout headings=line();browse.addView(headings,margin(d(44),0,4));TextView channelHeading=text(tr("القنوات"),television?16:15,INK,true);channelHeading.setPaddingRelative(d(4),0,0,0);headings.addView(channelHeading,new LinearLayout.LayoutParams(0,-1,1));packsControl=control(tr("الباقات ▾"),this::packsMenu);packsControl.setContentDescription(tr("خيارات ترتيب الباقات"));packsControl.setBackground(browseGroup(false));packsControl.setTextColor(INK);LinearLayout.LayoutParams gh=new LinearLayout.LayoutParams(d(packWidth()),-1);gh.setMarginStart(d(8));headings.addView(packsControl,gh);
        columns=line();browse.addView(columns,new LinearLayout.LayoutParams(-1,0,1));
        rows=column();GradientDrawable divider=new GradientDrawable();divider.setColor(BROWSE_RULE);divider.setSize(1,d(1));rows.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);rows.setDividerDrawable(divider);rows.setDividerPadding(d(7));channelScroll=new ScrollView(this);channelScroll.setFillViewport(false);channelScroll.setVerticalScrollBarEnabled(false);channelScroll.addView(rows);columns.addView(channelScroll,new LinearLayout.LayoutParams(0,-1,1));
        channelScroll.setOnScrollChangeListener((v,sx,sy,osx,osy)->{if(rowRendered<rowList.size()&&channelScroll.getHeight()>0&&sy+channelScroll.getHeight()>=rows.getHeight()-800)appendRows(PAGE_SIZE,null);});
        groups=column();groupScroll=new ScrollView(this);groupScroll.setFillViewport(false);groupScroll.setVerticalScrollBarEnabled(false);groupScroll.setBackground(round(BROWSE_RAIL,14,0));groups.setPaddingRelative(d(4),d(3),d(4),d(3));groupScroll.addView(groups);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(d(packWidth()),-1);lp.setMarginStart(d(8));columns.addView(groupScroll,lp);
        footer=column();footLabel=text(footerText(),11,MUTED,false);footLabel.setGravity(Gravity.CENTER);footer.addView(footLabel,new LinearLayout.LayoutParams(-1,d(23)));footer.setGravity(Gravity.CENTER); 
        if(television){tvBody=line();root.addView(tvBody,new LinearLayout.LayoutParams(-1,0,1));LinearLayout.LayoutParams r=new LinearLayout.LayoutParams(0,-1,1.18f);r.setMarginEnd(d(16));tvBody.addView(stage,r);tvBody.addView(browse,new LinearLayout.LayoutParams(0,-1,1));}
        else{root.addView(stage,new LinearLayout.LayoutParams(-1,-2));root.addView(browse,new LinearLayout.LayoutParams(-1,0,1));}
        browser=browse;root.addView(footer,new LinearLayout.LayoutParams(-1,d(24)));
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int b,int c){query=s.toString();channelScroll.scrollTo(0,0);drawRows(null);}public void afterTextChanged(Editable e){}});
        if(!query.isEmpty())search.setText(query);
        sizeScene();drawGroups();drawRows(null);present();
        if(television){channelScroll.setNextFocusLeftId(FIND_PACKAGE_ALL);View first=root.findViewById(FIND_CHANNEL_FIRST);if(returning)headerSettings.requestFocus();else if(first!=null)first.requestFocus();}else root.requestFocus();
        if(returning){channelScroll.post(()->channelScroll.scrollTo(0,oldRows));groupScroll.post(()->groupScroll.scrollTo(0,oldGroups));}
    }
    LinearLayout tvBody,browser,captions;
    boolean isTv(){UiModeManager m=(UiModeManager)getSystemService(UI_MODE_SERVICE);return (m!=null&&m.getCurrentModeType()==Configuration.UI_MODE_TYPE_TELEVISION)||getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK);}
    /** يختار المشغّل: VLC على الجهاز، وLocalMedia في الاختبارات الآلية (Robolectric). */
    Playback createPlayback(){
        boolean test="robolectric".equalsIgnoreCase(android.os.Build.FINGERPRINT)||"robolectric".equalsIgnoreCase(android.os.Build.PRODUCT);
        if(test)return new LocalMedia(this);
        // 0.3.7: VLC مؤجّل حتى تكتمل الميزات؛ المشغّل الحالي ExoPlayer (يدعم العادي وClearKey)
        try{return new ClearKeyPlayback(this);}catch(Throwable t){return new LocalMedia(this);}
    }
    int packWidth(){return television?(english?134:111):(english?112:91);}
    int videoHeight(){Configuration c=getResources().getConfiguration();int w=c.screenWidthDp>0?c.screenWidthDp:390;return television?Math.max(155,Math.min(200,Math.round((w-60)*.238f))):Math.max(128,Math.min(206,(w-28)*9/16));}
    void sizeScene(){boolean only=full||pip;int p=only?0:d(television?22:13);root.setPadding(p,only?0:d(television?12:4),p,only?0:d(3));header.setVisibility(only?View.GONE:View.VISIBLE);search.setVisibility(only?View.GONE:View.VISIBLE);browser.setVisibility(only?View.GONE:View.VISIBLE);footer.setVisibility(only?View.GONE:View.VISIBLE);captions.setVisibility(only?View.GONE:View.VISIBLE);
        refreshServerStrip();screenControls.setVisibility(!pip&&toolsVisible?View.VISIBLE:View.GONE);setGlyph(fullControl,full?R.drawable.player_fullscreen_exit:R.drawable.player_fullscreen,full?tr("الخروج من ملء الشاشة"):tr("ملء الشاشة"));stage.setLayoutParams(television?new LinearLayout.LayoutParams(0,-1,1.18f):only?new LinearLayout.LayoutParams(-1,0,1):new LinearLayout.LayoutParams(-1,-2));
        if(television){LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)stage.getLayoutParams();lp.setMarginEnd(only?0:d(16));stage.setLayoutParams(lp);}
        videoBox.setLayoutParams(only?new LinearLayout.LayoutParams(-1,0,1):new LinearLayout.LayoutParams(-1,d(videoHeight())));player.zoom(only);
    }
    @Override public void onConfigurationChanged(Configuration cfg){super.onConfigurationChanged(cfg);sizeScene();}
    @Override public void onSaveInstanceState(Bundle b){b.putString("query",query);b.putString("group",group);b.putBoolean("countries",countries);super.onSaveInstanceState(b);}
    @Override protected void onStart(){super.onStart();stopping=false;timer.removeCallbacks(epgTick);timer.postDelayed(epgTick,60000);}
    @Override protected void onStop(){super.onStop();timer.removeCallbacks(epgTick);if(pip)return;setPlayerTools(false,false);stopping=true;liveRequest++;checkingLive=false;cancelDeadline();player.clear();switcher.clear();secureLive(false);present();}
    @Override protected void onDestroy(){cancelToolsTimer();liveRequest++;checks.shutdownNow();cancelDeadline();if(player!=null)player.clear();super.onDestroy();}
    @Override public void onBackPressed(){if(full){setFull(false);return;} if(toolsVisible){setPlayerTools(false,true);return;} if(!query.isEmpty()){search.setText("");return;}if(!group.equals(Catalog.LIVE)){setGroup(Catalog.LIVE,false);return;}super.onBackPressed();}
    void setFull(boolean value){if(full==value)return; hideKeyboard();full=value;setPlayerTools(television,true); if(!television)setRequestedOrientation(value?ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE:ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);getWindow().getDecorView().setSystemUiVisibility(value?5894:day?(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|(Build.VERSION.SDK_INT>=26?View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0)):0);sizeScene();}
    boolean canPip(){return !television&&(selected==null||selected.live==null)&&Build.VERSION.SDK_INT>=26&&(switcher.phase==Switcher.Phase.PLAYING||switcher.phase==Switcher.Phase.PAUSED||switcher.phase==Switcher.Phase.BUFFERING)&&getPackageManager().hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE);}
    void enterPip(){if(!canPip())return;setPlayerTools(false,false);try{Rect r=new Rect();videoBox.getGlobalVisibleRect(r);enterPictureInPictureMode(new PictureInPictureParams.Builder().setAspectRatio(new Rational(16,9)).setSourceRectHint(r).build());}catch(IllegalStateException|IllegalArgumentException e){toast(tr("النافذة العائمة غير متاحة على هذا الجهاز"));}}
    @Override public void onPictureInPictureModeChanged(boolean active,Configuration cfg){super.onPictureInPictureModeChanged(active,cfg);pip=active;sizeScene();}
    AlertDialog.Builder builder(){
        Configuration cfg=new Configuration(getResources().getConfiguration());cfg.setLocale(Locale.forLanguageTag(english?"en":"ar"));
        int style=day?R.style.Theme_YamanTv_DayDialog:R.style.Theme_YamanTv_NightDialog;ContextThemeWrapper localized=new ContextThemeWrapper(this,style);localized.applyOverrideConfiguration(cfg);return new AlertDialog.Builder(localized,style);
    }
    void settingsMenu(){
        String[] labels={tr("اللغة")+"  ·  "+(english?"English":"العربية"),tr("الثيمات")+"  ·  "+palette.title(english),tr("وضع العرض")+"  ·  "+tr(day?"نهاري":"ليلي"),tr("ترتيب الباقات"),tr("العرض على الشاشة"),tr("رقم النسخة")+"  ·  "+(english?version():"\u2066"+version()+"\u2069")};
        ArrayAdapter<String> rows=new ArrayAdapter<String>(builder().getContext(),android.R.layout.simple_list_item_1,labels){
            @Override public boolean areAllItemsEnabled(){return false;}
            @Override public boolean isEnabled(int position){return position<labels.length-1;}
            @Override public int getViewTypeCount(){return 2;}
            @Override public int getItemViewType(int position){return position==2?1:0;}
            @Override public View getView(int position,View convert,ViewGroup parent){
                TextView row;
                if(position==2){Switch mode=convert instanceof Switch?(Switch)convert:new Switch(getContext());mode.setChecked(!day);mode.setClickable(false);mode.setFocusable(false);mode.setPaddingRelative(d(24),0,d(24),0);mode.setTextSize(16);mode.setThumbTintList(android.content.res.ColorStateList.valueOf(ACCENT));mode.setTrackTintList(android.content.res.ColorStateList.valueOf(EDGE));mode.setText(labels[position]);row=mode;}
                else row=(TextView)super.getView(position,convert,parent);
                row.setTextColor(position==labels.length-1?MUTED:INK);row.setMinHeight(d(48));row.setTextDirection(languageTextDirection());row.setGravity((english?Gravity.LEFT:Gravity.RIGHT)|Gravity.CENTER_VERTICAL);return row;
            }
        };
        AlertDialog d=builder().setCustomTitle(dialogTitle(tr("الإعدادات"))).setAdapter(rows,(dialog,i)->{if(i==0)languageMenu();else if(i==1)themesMenu();else if(i==2)applyPreferences(english,!day,palette);else if(i==3)packsMenu();else if(i==4)displayMenu();}).setNegativeButton(tr("إغلاق"),null).create();openDialog(d);
    }
    void languageMenu(){AlertDialog d=builder().setCustomTitle(dialogTitle(tr("اللغة"))).setSingleChoiceItems(new String[]{"العربية","English"},english?1:0,(dialog,i)->{dialog.dismiss();applyPreferences(i==1,day,palette);}).setNegativeButton(tr("إغلاق"),null).create();openDialog(d);}
    void themesMenu(){
        CoolPalette[] palettes=CoolPalette.values();String[] list=new String[palettes.length];for(int i=0;i<list.length;i++)list[i]=palettes[i].title(english);
        AlertDialog.Builder builder=builder();
        ArrayAdapter<String> choices=new ArrayAdapter<String>(builder.getContext(),android.R.layout.simple_list_item_single_choice,list){
            @Override public View getView(int position,View convert,ViewGroup parent){TextView row=(TextView)super.getView(position,convert,parent);CoolPalette color=palettes[position];GradientDrawable swatch=new GradientDrawable();swatch.setShape(GradientDrawable.OVAL);if(color==CoolPalette.YAMAN){swatch.setOrientation(GradientDrawable.Orientation.LEFT_RIGHT);swatch.setColors(new int[]{0xff18789c,0xff18789c,0xfff07818,0xfff07818});}else swatch.setColor(day?color.dayInk:color.highlight);swatch.setBounds(0,0,d(17),d(17));if(row instanceof CheckedTextView)((CheckedTextView)row).setCheckMarkDrawable((Drawable)null);Drawable check=null;if(position==palette.ordinal()){check=getDrawable(R.drawable.palette_check).mutate();check.setTint(ACCENT);check.setBounds(0,0,d(20),d(20));}row.setCompoundDrawablesRelative(swatch,null,check,null);row.setCompoundDrawablePadding(d(9));row.setMinHeight(d(48));row.setTextColor(INK);row.setTextDirection(languageTextDirection());return row;}
        };
        AlertDialog d=builder.setCustomTitle(dialogTitle(tr("الثيمات"))).setSingleChoiceItems(choices,palette.ordinal(),(dialog,i)->{dialog.dismiss();applyPreferences(english,day,palettes[i]);}).setNegativeButton(tr("إغلاق"),null).create();openDialog(d);
    }
    void applyPreferences(boolean useEnglish,boolean useDay,CoolPalette usePalette){
        if(english!=useEnglish||day!=useDay||palette!=usePalette){english=useEnglish;day=useDay;palette=usePalette;prefs.edit().putBoolean("english",english).putBoolean("day",day).putString("palette",palette.name()).apply();drawScene(true);}
        settingsMenu();
    }
    View dialogTitle(String label){
        LinearLayout bar=column();bar.setLayoutDirection(languageDirection());
        TextView title=text(label,20,INK,true);title.setTextDirection(languageTextDirection());title.setGravity((english?Gravity.LEFT:Gravity.RIGHT)|Gravity.CENTER_VERTICAL);title.setPadding(d(24),d(14),d(24),d(8));bar.addView(title,new LinearLayout.LayoutParams(-1,d(56)));return bar;
    }
    void openDialog(AlertDialog d){d.show();d.getWindow().getDecorView().setLayoutDirection(languageDirection());}

    void packsMenu(){choose(tr("ترتيب الباقات"),Arrays.asList(new Playback.Choice(tr("حسب الأقسام"),()->filterBy(Catalog.SECTION)),new Playback.Choice(tr("حسب البلدان"),()->filterBy(Catalog.COUNTRY)),new Playback.Choice(tr("حسب الشركات"),()->filterBy(Catalog.COMPANY))));}
    void filterBy(String value){dimension=value;countries=Catalog.COUNTRY.equals(value);String keep=(group.equals(Catalog.LIVE)||group.equals(Catalog.ALL)||group.equals(Catalog.FAV)||group.equals(Catalog.RECENT))?group:Catalog.ALL;setGroup(keep,false);}
    void setGroup(String g,boolean refocus){group=g;channelScroll.scrollTo(0,0);drawGroups();drawRows(null);footLabel.setText(footerFor(g));present();if(refocus){for(int i=0;i<groups.getChildCount();i++)if(groups.getChildAt(i).isSelected())groups.getChildAt(i).requestFocus();}}
    String footerFor(String g){if(g.equals(Catalog.LIVE))return tr("بث مباشر للاختبار الخاص  •  الإذن يُراجع عند التشغيل");if(g.equals(Catalog.ALL))return tr("٣٦ عينة محلية  •  البث في قسم منفصل");return tr("يمان TV • نسخة خاصة");}
    boolean isDemoGroup(){return group.equals(Catalog.ALL);}
    String footerText(){return tr(group.equals(Catalog.LIVE)?"بث مباشر • للمشاهدة الخاصة":group.equals(Catalog.ALL)?"٣٦ عينة محلية • ليست قنوات مباشرة":"يمان TV • نسخة خاصة");}
    List<Catalog.Channel> listing(){return Catalog.filter(channels,group,dimension,query,saved,recent);}
    void drawGroups(){groups.removeAllViews();List<String> list=new ArrayList<>();list.add(Catalog.LIVE);list.add(Catalog.ALL);list.add(Catalog.FAV);list.add(Catalog.RECENT);list.addAll(Catalog.packValues(channels,dimension));for(String g:list){TextView tv=control(g.equals(Catalog.LIVE)?tr("بث مباشر"):tr(g),()->setGroup(g,television));tv.setContentDescription(tr("باقة ")+tr(g));tv.setSelected(g.equals(group));tv.setBackground(browseGroup(g.equals(group)));tv.setTextColor(g.equals(group)?ACCENT:INK);if(g.equals(Catalog.ALL))tv.setId(FIND_PACKAGE_ALL);tv.setNextFocusRightId(FIND_CHANNEL_FIRST);groups.addView(tv,margin(d(48),0,1));}}
    /** عدد الصفوف التي تُرسم في الدفعة الواحدة ثم يزيد العدد مع النزول (قوائم بآلاف القنوات). */
    static final int PAGE_SIZE=60;
    List<Catalog.Channel> rowList=Collections.emptyList();
    int rowRendered=0;
    /** يرسم القنوات على دفعات: أول صفحة فوراً والباقي عند التمرير. */
    void drawRows(String retainFocus){
        int y=channelScroll.getScrollY();
        rows.removeAllViews();
        rowList=listing();
        rowRendered=0;
        appendRows(PAGE_SIZE,retainFocus);
        if(rowList.isEmpty()){TextView empty=text(group.equals(Catalog.FAV)?tr("المفضلة فارغة"):tr("لا توجد نتائج"),13,MUTED,false);empty.setGravity(Gravity.CENTER);rows.addView(empty,margin(d(67),0,0));}
        channelScroll.scrollTo(0,y);
    }
    /** يضيف الدفعة التالية من الصفوف. */
    void appendRows(int count,String retainFocus){
        int end=Math.min(rowList.size(),rowRendered+count);
        for(int i=rowRendered;i<end;i++)addRow(rowList.get(i),i==0,retainFocus);
        rowRendered=end;
    }
    void addRow(Catalog.Channel c,boolean first,String retainFocus){boolean active=c==selected;LinearLayout row=line();row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);row.setGravity(Gravity.CENTER_VERTICAL);row.setPaddingRelative(d(2),0,d(2),0);row.setBackground(round(active?ROW_SELECTED:android.graphics.Color.TRANSPARENT,9,0));rows.addView(row,margin(d(television?53:50),0,0));
        boolean favorite=saved.contains(c.id);TextView star=control(favorite?"★":"☆",()->{if(!saved.remove(c.id))saved.add(c.id);prefs.edit().putStringSet("favorites",new HashSet<>(saved)).apply();drawRows(c.id+"-star");});star.setTextColor(favorite?ACCENT:MUTED);star.setTextSize(19);star.setTextDirection(View.TEXT_DIRECTION_LTR);star.setContentDescription((favorite?tr("إزالة من المفضلة "):tr("إضافة للمفضلة "))+channelTitle(c));star.setBackground(focusOnly());star.setNextFocusRightId(FIND_PLAY);row.addView(star,new LinearLayout.LayoutParams(d(television?50:48),-1));
        LinearLayout item=line();item.setGravity(Gravity.CENTER_VERTICAL);item.setFocusable(true);item.setFocusableInTouchMode(television);item.setBackground(focusOnly());item.setSelected(active);item.setContentDescription(tr("تشغيل ")+channelTitle(c));item.setOnClickListener(v->{startChannel(c);if(television)focusedRow(c.id);});if(first)item.setId(FIND_CHANNEL_FIRST);item.setTag(c.id);item.setNextFocusLeftId(FIND_PACKAGE_ALL);row.addView(item,new LinearLayout.LayoutParams(0,-1,1));
        LinearLayout words=column();words.setGravity(Gravity.CENTER_VERTICAL);words.setPaddingRelative(d(4),0,d(5),0);item.addView(words,new LinearLayout.LayoutParams(0,-1,1));TextView name=text(channelTitle(c),television?15:13,active?ACCENT:INK,true);name.setGravity((english?Gravity.LEFT:Gravity.RIGHT)|Gravity.CENTER_VERTICAL);name.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);name.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);name.setSingleLine();name.setEllipsize(TextUtils.TruncateAt.END);words.addView(name);TextView mini=text(c.live==null?tr(c.topic)+" · "+tr(c.country):c.live.demo?tr("تجربة تقنية مباشرة"):c.live.flash?tr("بث مباشر · قد يتضمن ومضات"):tr("بث مباشر · ")+c.topic,10,MUTED,false);mini.setGravity((english?Gravity.LEFT:Gravity.RIGHT)|Gravity.CENTER_VERTICAL);mini.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);mini.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);mini.setSingleLine();mini.setEllipsize(TextUtils.TruncateAt.END);words.addView(mini);
        // 0.3.4: إن كان للقناة شعار (حقل image) نعرضه بدل حرف القسم
        String logoUrl=(c.live!=null&&c.live.image!=null)?c.live.image:"";
        if(!logoUrl.isEmpty()){
            ImageView logo=new ImageView(this);logo.setScaleType(ImageView.ScaleType.CENTER_CROP);logo.setBackground(round(EMBLEM,13,0));logo.setClipToOutline(true);logo.setContentDescription(tr("شعار ")+channelTitle(c));item.addView(logo,new LinearLayout.LayoutParams(d(26),d(26)));Logos.load(logo,logoUrl);
        }else{
            String emblemText=tr(c.topic);TextView emblem=text(emblemText.isEmpty()?"?":emblemText.substring(0,1),13,ACCENT,true);emblem.setGravity(Gravity.CENTER);emblem.setBackground(round(EMBLEM,26,0));item.addView(emblem,new LinearLayout.LayoutParams(d(26),d(26)));
        }View marker=new View(this);if(active)marker.setBackground(round(ACCENT,3,0));LinearLayout.LayoutParams mk=new LinearLayout.LayoutParams(d(2),d(22));mk.setMarginStart(d(5));row.addView(marker,mk);if(television&&retainFocus!=null&&retainFocus.equals(c.id+"-star"))star.requestFocus();
    }
    void focusedRow(String id){View v=rows.findViewWithTag(id);if(v!=null)v.requestFocus();}
    void startChannel(Catalog.Channel c){if(c.live!=null&&c.live.flash){builder().setTitle(tr("تنبيه قبل التشغيل")).setMessage(tr("قد يتضمن هذا البث أضواء وامضة. مصدر البث وعناوين المساهمين متاحة في خيارات المشغّل.")).setPositiveButton(tr("تشغيل البث"),(d,w)->selectAndStart(c)).setNegativeButton(tr("إلغاء"),null).show();return;}selectAndStart(c);}
    void selectAndStart(Catalog.Channel c){hideKeyboard();replaying=false;gateDenied=false;checkingLive=false;liveRequest++;selected=c;actionTime=now();cancelDeadline();player.clear();switcher.clear();secureLive(c.live!=null);drawRows(null);
        switcher.choose(0,c.sources.size(),now());begin();
    }
    void runLiveCheck(Runnable check){checks.execute(check);}
    boolean allowsLive(LiveGate.Entry entry){return liveGate.allows(entry);}
    /* 0.3.22: السماح بالتقاط صور الشاشة — أُلغي منع التصوير (FLAG_SECURE) */
    void secureLive(boolean on){getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);}
    void restart(){if(selected==null)return;if(replaying)playReplay();else startChannel(selected);}
    void playReplay(){if(selected==null||!selected.replay)return;replaying=true;actionTime=now();switcher.choose(0,1,now());begin();}
    void begin(){cancelDeadline();long token=switcher.attempt;present();Catalog.Feed source=replaying?new Catalog.Feed(tr("إعادة عينة"),Catalog.REPLAY,false):selected.sources.get(switcher.index);
        if(!replaying&&source.external!=null&&source.external.directory){checkingLive=true;present();runLiveCheck(()->{boolean permitted=allowsLive(source.external);runOnUiThread(()->{
            if(token!=switcher.attempt||stopping||isFinishing())return;checkingLive=false;
            if(!permitted){gateDenied=true;boolean moved=switcher.onError(token,now());gateDenied=switcher.phase==Switcher.Phase.ERROR;if(moved)advance();else present();return;}
            gateDenied=false;startSource(source,token);
        });});return;}
        startSource(source,token);
    }
    void startSource(Catalog.Feed source,long token){deadline=()->expired(token);timer.postDelayed(deadline,Switcher.DEADLINE_MS);try{player.start(source,token,this);}catch(RuntimeException e){timer.post(()->fail(token));}}
    long now(){return SystemClock.elapsedRealtime();}
    void cancelDeadline(){if(deadline!=null){timer.removeCallbacks(deadline);deadline=null;}}
    void expired(long token){
        if(switcher.timeout(token,now())){
            if(!stopping&&selected!=null&&switcher.index==0&&!selected.sources.isEmpty()&&ClearKeyPlayback.needed(selected.sources.get(0))){
                String msg=(ClearKeyPlayback.lastError.isEmpty()?"انتهت المهلة بدون خطأ: ":"خطأ: ")+ClearKeyPlayback.lastError+"\n"+ClearKeyPlayback.diag;
                builder().setTitle("ClearKey تشخيص").setMessage(msg).setPositiveButton("نسخ",(d,w)->{android.content.ClipboardManager cm=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);cm.setPrimaryClip(android.content.ClipData.newPlainText("ClearKey",msg));toast("تم النسخ");}).setNegativeButton("تم",null).show();
            }
            advance();}else if(token==switcher.attempt&&switcher.phase==Switcher.Phase.CONNECTING){deadline=()->expired(token);timer.postDelayed(deadline,Math.max(1,Switcher.DEADLINE_MS-(now()-switcher.startAt)));}}
    /** 0.3.28: إذا فشلت كل السيرفرات نجدد الروابط من الكتالوج مرة وحدة ونعيد المحاولة. */
    String retryId=null;
    void advance(){
        if(switcher.phase==Switcher.Phase.ERROR){
            cancelDeadline();player.clear();
            if(retryId==null&&selected!=null&&selected.live!=null){retryId=selected.id;toast("فشلت السيرفرات — أجدد الروابط من الكتالوج…");refreshRemoteChannels(false);}
            present();
        }else begin();
    }
    @Override public void first(long token){if(stopping||!switcher.firstFrame(token))return;cancelDeadline();Log.i("YamanTvQA",(selected.live==null?"tap_to_fixture_first_frame_ms=":"tap_to_live_first_frame_ms=")+(now()-actionTime)+", current_source_ms="+(now()-switcher.startAt));if(!replaying){recent.remove(selected.id);recent.add(0,selected.id);if(recent.size()>12)recent.remove(12);prefs.edit().putString("recent",TextUtils.join(",",recent)).apply();}present();}
    @Override public void fail(long token){if(!stopping&&selected!=null&&switcher.index==0&&!selected.sources.isEmpty()&&ClearKeyPlayback.needed(selected.sources.get(0))&&!ClearKeyPlayback.lastError.isEmpty()){String msg=ClearKeyPlayback.lastError;builder().setTitle("ClearKey").setMessage(msg).setPositiveButton("نسخ الخطأ",(d,w)->{android.content.ClipboardManager cm=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);cm.setPrimaryClip(android.content.ClipData.newPlainText("ClearKey",msg));toast("تم النسخ — الصقه في واتساب");}).setNegativeButton("تم",null).show();}if(!stopping&&switcher.onError(token,now()))advance();}
    @Override public void update(long token,boolean waiting,boolean playing){if(!stopping){switcher.onBuffer(token,waiting,playing);if(token==switcher.attempt)present();}}
    @Override public void end(long token){if(token!=switcher.attempt)return;if(!switcher.drawn){fail(token);return;}switcher.end(token);cancelDeadline();present();}
    void toggle(){switch(switcher.phase){case PLAYING:case PAUSED:case BUFFERING:player.toggle();break;default:restart();}}
    void step(int by){List<Catalog.Channel> list=listing();if(list.isEmpty())return;int i=list.indexOf(selected);int j=i<0?(by<0?list.size()-1:0):Math.min(list.size()-1,Math.max(0,i+by));if(list.get(j)!=selected){startChannel(list.get(j));if(television)focusedRow(list.get(j).id);}}
    void manual(int ix){if(selected==null||ix<0||ix>=selected.sources.size())return;replaying=false;actionTime=now();if(selected.live!=null)secureLive(true);switcher.choose(ix,selected.sources.size(),now());begin();}
    void sourceMenu(){if(selected==null){toast(tr("اختر عينة أولاً"));return;}String[] labels=new String[selected.sources.size()];for(int i=0;i<labels.length;i++)labels[i]=tr(selected.sources.get(i).name);builder().setTitle(tr(selected.live==null?"مصادر العينة المحلية":"مصادر القناة")).setSingleChoiceItems(labels,replaying?-1:switcher.index,(d,which)->{d.dismiss();manual(which);}).setNegativeButton(tr("إغلاق"),null).show();}
    void guideMenu(){if(selected!=null&&selected.live!=null){Epg.Guide guide=Epg.forChannel(selected.live.channelId);String nowLine=guide==null?null:Epg.nowLine(guide,tr("الآن: "));String nextLine=guide==null?null:Epg.nextLine(guide,tr("التالي: "));if(nowLine!=null||nextLine!=null){String message=nowLine==null?nextLine:nextLine==null?nowLine:nowLine+"\n"+nextLine;builder().setTitle(tr("دليل البرامج")).setMessage(message).setPositiveButton(tr("تم"),null).show();return;}builder().setTitle(tr("دليل البرامج")).setMessage(tr("لا يوجد دليل برامج موثوق لهذا البث")).setPositiveButton(tr("تم"),null).show();return;}if(selected==null){toast(tr("اختر عينة أولاً"));return;}String[] g=english?new String[]{tr(selected.topic)+" briefing",tr(selected.topic)+" feature",tr(selected.topic)+" roundup"}:Catalog.guide(selected);builder().setTitle(tr("دليل البرامج التجريبي")).setMessage(tr("الآن: ")+g[0]+tr("\nالتالي: ")+g[1]+tr("\nلاحقاً: ")+g[2]+tr("\n\nهذا جدول محلي للمعاينة. تنبيهات البرامج تنتظر دليلاً موثوقاً وموافقتك.")).setPositiveButton(tr("إغلاق"),null).show();}
    void moreMenu(){cancelToolsTimer();List<Playback.Choice> list=new ArrayList<>();list.add(new Playback.Choice(tr("العرض على الشاشة"),this::displayMenu));if(selected==null){choose(tr("خيارات"),list);return;}if(selected.sources.size()>1)list.add(new Playback.Choice(tr("المصادر"),this::sourceMenu));list.add(new Playback.Choice(tr("دليل البرامج"),this::guideMenu));if(selected.live!=null)list.add(new Playback.Choice(tr("المصدر والحقوق"),()->credits(selected.live)));options(list,tr("الجودة وتوفير البيانات"),player.choices(C.TRACK_TYPE_VIDEO));options(list,tr("مسار الصوت"),player.choices(C.TRACK_TYPE_AUDIO));options(list,tr("الترجمة"),player.choices(C.TRACK_TYPE_TEXT));if(canPip())list.add(new Playback.Choice(tr("نافذة عائمة (عينة)"),this::enterPip));if(selected.replay)list.add(new Playback.Choice(tr("إعادة برنامج (عينة)"),this::playReplay));if(switcher.drawn&&!replaying&&selected.live==null){list.add(new Playback.Choice(tr("ارجع لبداية العينة"),player::seekStart));list.add(new Playback.Choice(tr("قرب نهاية العينة"),player::seekNearEdge));}if(!recent.isEmpty())list.add(new Playback.Choice(tr("مسح آخر المشاهدات"),()->{recent.clear();prefs.edit().remove("recent").apply();drawRows(null);}));choose(tr("خيارات المشغّل"),list);}
    void credits(LiveGate.Entry e){String notice=e.demo?tr("بث تقني مباشر للتجربة، وليس قناة تلفزيونية منتظمة."):tr("تشغيل مباشر من مزوّد القناة للاختبار الخاص، بلا إعادة بث أو تسجيل.");if(e.flash)notice+=tr("\nقد تظهر أضواء وامضة.");builder().setTitle(e.name).setMessage(notice+"\n"+e.provider).setNeutralButton(tr("عن المصدر"),(d,i)->providerPage(e.provider)).setPositiveButton(tr("صفحة البث والمساهمين"),(d,i)->providerPage(e.credits)).setNegativeButton(tr("إغلاق"),null).show();}
    void providerPage(String url){try{startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(url)));}catch(ActivityNotFoundException e){toast(tr("لا يوجد متصفح لفتح المصدر"));}}
    void options(List<Playback.Choice> out,String name,List<Playback.Choice> choices){if(!choices.isEmpty())out.add(new Playback.Choice(name,()->choose(name,choices)));}
    void choose(String title,List<Playback.Choice> options){if(options.isEmpty()){toast(tr("لا توجد خيارات إضافية لهذه العينة"));return;}String[] labels=new String[options.size()];for(int i=0;i<labels.length;i++)labels[i]=tr(options.get(i).label);AlertDialog menu=builder().setTitle(title).setItems(labels,(d,i)->options.get(i).apply.run()).setNegativeButton(tr("إغلاق"),null).create();menu.setOnDismissListener(dialog->refreshToolsTimer());openDialog(menu);}
    boolean isSamsungHandset(){return !television&&"samsung".equalsIgnoreCase(Build.MANUFACTURER);}
    boolean canOpenAndroidDisplaySettings(){
        ResolveInfo entry=getPackageManager().resolveActivity(new Intent(Settings.ACTION_CAST_SETTINGS),PackageManager.MATCH_DEFAULT_ONLY);
        return entry!=null&&entry.activityInfo!=null&&entry.activityInfo.enabled&&entry.activityInfo.exported&&entry.activityInfo.applicationInfo!=null&&(entry.activityInfo.applicationInfo.flags&ApplicationInfo.FLAG_SYSTEM)!=0;
    }
    boolean hasCastServices(){return !television&&GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(this)==ConnectionResult.SUCCESS;}
    boolean castRestricted(){return selected!=null&&selected.live!=null;}
    void displayMenu(){
        boolean restricted=castRestricted();
        boolean samsung=isSamsungHandset(),handoff=!restricted&&samsung&&canOpenAndroidDisplaySettings();
        LinearLayout content=column();content.setPadding(d(16),0,d(16),0);content.setLayoutDirection(languageDirection());
        TextView intro=text(tr(restricted?"البث الحالي متاح للمشاهدة داخل التطبيق فقط.":"طريقتان للعرض، وكل واحدة تتطلب جهازاً متوافقاً."),13,MUTED,false);intro.setTextDirection(languageTextDirection());intro.setPadding(d(4),0,d(4),d(12));content.addView(intro,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout halves=line();halves.setLayoutDirection(languageDirection());content.addView(halves,new LinearLayout.LayoutParams(-1,-2));
        View separator=new View(this);separator.setBackgroundColor(BROWSE_RULE);
        boolean castReady=!restricted&&hasCastServices();
        String cast=tr(restricted?"غير متاح لهذا البث.":television?"ابدأ الإرسال من هاتف Android متوافق.":castReady?"جارٍ تجهيز Google Cast…":"يلزم توفر خدمات غوغل بلاي على الهاتف.");
        String smart=tr(restricted?"غير متاح لهذا البث.":handoff?"مشاركة شاشة الهاتف. تظهر الأجهزة في شاشة النظام.":samsung?"تحقق من Smart View في الإعدادات السريعة على جهاز Galaxy.":"لا يوجد اتصال مؤكد لمشاركة الشاشة.");
        LinearLayout castBox=displayHalf("Google Cast",cast);
        LinearLayout smartBox=displayHalf("Smart View",smart);
        if(handoff)addDisplayAction(smartBox,"فتح إعدادات العرض",this::openAndroidDisplaySettings);
        halves.addView(castBox,new LinearLayout.LayoutParams(0,-1,1));
        halves.addView(separator,new LinearLayout.LayoutParams(d(1),-1));
        halves.addView(smartBox,new LinearLayout.LayoutParams(0,-1,1));
        ScrollView scroll=new ScrollView(this);scroll.addView(content);AlertDialog panel=builder().setCustomTitle(dialogTitle(tr("العرض على الشاشة"))).setView(scroll).setNegativeButton(tr("إغلاق"),null).create();openDialog(panel);
        if(castReady)attachCast(panel,castBox);
    }
    LinearLayout displayHalf(String label,String status){
        LinearLayout box=column();box.setPadding(d(9),d(8),d(9),d(8));box.setGravity(Gravity.TOP|Gravity.CENTER_HORIZONTAL);
        TextView name=text(label,15,INK,true);name.setTextDirection(View.TEXT_DIRECTION_LTR);name.setGravity(Gravity.CENTER);box.addView(name,new LinearLayout.LayoutParams(-1,d(32)));
        TextView state=text(status,12,MUTED,false);state.setTextDirection(languageTextDirection());state.setGravity(Gravity.TOP|Gravity.CENTER_HORIZONTAL);state.setPadding(0,d(3),0,d(9));box.addView(state,new LinearLayout.LayoutParams(-1,-2));
        return box;
    }
    TextView addDisplayAction(LinearLayout box,String label,Runnable action){TextView open=control(tr(label),action);open.setTextColor(ACCENT);open.setBackground(browseGroup(true));open.setSingleLine(false);open.setMinimumHeight(d(48));box.addView(open,new LinearLayout.LayoutParams(-1,-2));return open;}
    void attachCast(AlertDialog panel,LinearLayout box){
        TextView state=(TextView)box.getChildAt(1);
        Runnable unavailable=()->{if(panel.isShowing())state.setText(tr("تعذّر بدء Google Cast. أغلق هذه الشاشة وأعد المحاولة."));};
        try{
            CastContext.getSharedInstance(getApplicationContext(),timer::post).addOnSuccessListener(this,framework->{
                if(!panel.isShowing()||castRestricted()||isFinishing())return;
                MediaRouteButton button=new MediaRouteButton(this);button.setContentDescription(tr("اختيار جهاز Google Cast أو التحكم به"));
                button.setMinimumWidth(d(48));button.setMinimumHeight(d(48));button.setBackground(browseGroup(true));button.setVisibility(View.GONE);
                box.addView(button,new LinearLayout.LayoutParams(d(56),d(48)));
                CastButtonFactory.setUpMediaRouteButton(getApplicationContext(),timer::post,button).addOnSuccessListener(this,ignored->{
                    if(!panel.isShowing()||isFinishing())return;
                    TextView sample=addDisplayAction(box,"شغّل عينة Cast",()->playCastSample(framework,panel));
                    TextView credit=text(CastSample.CREDIT,9,MUTED,false);credit.setTextDirection(View.TEXT_DIRECTION_LTR);credit.setGravity(Gravity.CENTER);credit.setPadding(0,d(8),0,0);box.addView(credit,new LinearLayout.LayoutParams(-1,-2));
                    CastStateListener listener=status->{
                        if(!panel.isShowing())return;
                        state.setText(tr(castStatus(status)));
                        button.setVisibility(CastSample.showPicker(status)?View.VISIBLE:View.GONE);
                        boolean ready=CastSample.allowLoad(castRestricted(),status);
                        sample.setVisibility(ready?View.VISIBLE:View.GONE);credit.setVisibility(ready?View.VISIBLE:View.GONE);
                    };
                    try {framework.addCastStateListener(listener);panel.setOnDismissListener(dialog->framework.removeCastStateListener(listener));listener.onCastStateChanged(framework.getCastState());}
                    catch(RuntimeException e){unavailable.run();}
                }).addOnFailureListener(this,e->unavailable.run());
            }).addOnFailureListener(this,e->unavailable.run());
        }catch(RuntimeException e){unavailable.run();}
    }
    static String castStatus(int state){
        switch(state){
            case CastState.NOT_CONNECTED: return "اختر جهاز Google Cast على الشبكة.";
            case CastState.CONNECTING: return "جارٍ الاتصال بجهاز Google Cast…";
            case CastState.CONNECTED: return "متصل. يمكنك تشغيل عينة Cast المصرّح بها.";
            default: return "لم يظهر جهاز Cast متوافق. تأكد أن الجهازين على نفس الواي فاي.";
        }
    }
    void playCastSample(CastContext framework,AlertDialog panel){
        if(castRestricted()||!panel.isShowing()||isFinishing())return;
        try {
            CastSession session=framework.getSessionManager().getCurrentCastSession();
            RemoteMediaClient remote=session!=null&&session.isConnected()?session.getRemoteMediaClient():null;
            if(remote==null){toast(tr("اتصل بجهاز Google Cast أولاً."));return;}
            remote.load(CastSample.request()).setResultCallback(result->{
                if(isFinishing()||isDestroyed()||!panel.isShowing())return;
                if(!result.getStatus().isSuccess()){toast(tr("تعذّر تشغيل عينة Cast على الجهاز."));return;}
                if(!castRestricted())player.pause();
            });
        }catch(RuntimeException e){toast(tr("تعذّر تشغيل عينة Cast على الجهاز."));}
    }
    void openAndroidDisplaySettings(){if((selected!=null&&selected.live!=null)||!isSamsungHandset())return;try{startActivity(new Intent(Settings.ACTION_CAST_SETTINGS));}catch(ActivityNotFoundException|SecurityException e){toast(tr("تحقق من Smart View في الإعدادات السريعة على جهاز Galaxy."));}}
    void present(){refreshServerStrip();Switcher.Phase p=switcher.phase;boolean waiting=checkingLive||p==Switcher.Phase.CONNECTING||p==Switcher.Phase.BUFFERING;boolean err=p==Switcher.Phase.ERROR;boolean ended=p==Switcher.Phase.ENDED;boolean noVideo=p==Switcher.Phase.IDLE||err||(!switcher.drawn&&waiting)||ended;
        overlay.setVisibility(noVideo||waiting?View.VISIBLE:View.GONE);overlay.setBackgroundColor(noVideo?BLACK:0x33050b10);spinner.setVisibility(waiting?View.VISIBLE:View.GONE);chooseVideo.setVisibility(waiting?View.GONE:View.VISIBLE);retry.setVisibility(!checkingLive&&(err||ended||(selected!=null&&p==Switcher.Phase.IDLE))?View.VISIBLE:View.GONE);retry.setText(err?tr("أعد المحاولة"):tr("شغّل من جديد"));
        ((TextView)chooseVideo).setText(err?(gateDenied?tr("لم نتأكد من إتاحة المصدر"):selected!=null&&selected.live!=null?tr("تعذّر تشغيل البث"):tr("تعذّر تشغيل مصادر العينة")):ended?tr("انتهى العرض"):tr(isDemoGroup()?"اختر عينة للتشغيل":"اختر قناة للتشغيل"));setGlyph(playToggle,p==Switcher.Phase.PLAYING?R.drawable.player_pause:R.drawable.player_play,p==Switcher.Phase.PLAYING?tr("إيقاف مؤقت"):tr("تشغيل"));
        if(selected!=null&&selected.live!=null){String liveState=checkingLive?tr("التحقق من إتاحة المصدر"):gateDenied?tr("المصدر غير متاح للتحقق"):p==Switcher.Phase.CONNECTING?tr("جاري فتح البث"):p==Switcher.Phase.ERROR?tr("تعذّر تشغيل البث"):selected.live.demo?tr("تجربة تقنية مباشرة"):tr("بث مباشر");caption.setText(channelTitle(selected)+"  •  "+liveState);}
        else if(selected!=null){String kind=replaying?tr("إعادة تجريبية"):p==Switcher.Phase.CONNECTING?tr("جاري فتح العينة"):p==Switcher.Phase.BUFFERING?tr("جارٍ التخزين المؤقت"):p==Switcher.Phase.ERROR?tr("لم تبدأ العينة"):tr("عينة محلية");String suffix=switcher.index>=0&&!replaying?" · "+num(switcher.index+1)+"/"+num(switcher.count):"";caption.setText(channelTitle(selected)+"  •  "+kind+suffix);}
        updateEpg();
    }
    boolean touch(View v,MotionEvent e){
        AudioManager audio=(AudioManager)getSystemService(AUDIO_SERVICE);
        switch(e.getActionMasked()){
            case MotionEvent.ACTION_DOWN:
                gestureStartX=e.getX();gestureStartY=e.getY();gestureHandled=false;gestureRejected=false;
                // MotionEvent X is measured from the physical left, even in an RTL layout.
                gestureVolumeSide=full?gestureStartX<v.getWidth()*.5f:gestureStartX>v.getWidth()*.5f;
                initialVolume=audio==null?0:audio.getStreamVolume(AudioManager.STREAM_MUSIC);
                float current=getWindow().getAttributes().screenBrightness;
                initialBrightness=current>=0f?current:Settings.System.getInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS,128)/255f;
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                gestureRejected=true;return true;
            case MotionEvent.ACTION_MOVE:
                if(gestureRejected)return true;
                float dy=gestureStartY-e.getY();
                if(!gestureHandled){
                    float dx=Math.abs(gestureStartX-e.getX());
                    if(full&&dx>=d(9)&&dx>=Math.abs(dy)){gestureRejected=true;return true;}
                    if(Math.abs(dy)<d(9))return true;
                    gestureHandled=true;
                }
                float delta=dy/Math.max(1,v.getHeight());
                if(gestureVolumeSide){
                    if(audio!=null){
                        int max=audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),min=Build.VERSION.SDK_INT>=28?audio.getStreamMinVolume(AudioManager.STREAM_MUSIC):0;
                        int requested=Math.max(min,Math.min(max,Math.round(initialVolume+delta*(max-min))));
                        if(requested!=audio.getStreamVolume(AudioManager.STREAM_MUSIC))audio.setStreamVolume(AudioManager.STREAM_MUSIC,requested,AudioManager.FLAG_SHOW_UI);
                    }
                }else{
                    WindowManager.LayoutParams w=getWindow().getAttributes();
                    w.screenBrightness=Math.max(.08f,Math.min(1f,initialBrightness+delta));getWindow().setAttributes(w);
                }
                return true;
            case MotionEvent.ACTION_UP:
                if(!gestureHandled&&!gestureRejected)v.performClick();return true;
            default:return true;
        }
    }
    void cancelToolsTimer(){if(hideTools!=null){timer.removeCallbacks(hideTools);hideTools=null;}}
    void refreshToolsTimer(){cancelToolsTimer();AccessibilityManager a=(AccessibilityManager)getSystemService(ACCESSIBILITY_SERVICE);if(toolsVisible&&!television&&(a==null||!a.isTouchExplorationEnabled())){hideTools=()->{if(!screenControls.hasFocus()&&!serverStrip.hasFocus())setPlayerTools(false,false);};timer.postDelayed(hideTools,5000);}}
    void setPlayerTools(boolean show,boolean returnFocus){toolsVisible=show&&!pip;refreshServerStrip();screenControls.setVisibility(toolsVisible?View.VISIBLE:View.GONE);playerTarget.setContentDescription(toolsVisible?tr("إخفاء أدوات المشغّل"):tr("عرض أدوات المشغّل"));if(television&&returnFocus){if(toolsVisible)playToggle.requestFocus();else playerTarget.requestFocus();}refreshToolsTimer();}
    void refreshServerStrip(){
        if(serverStrip==null)return;
        boolean supports=selected!=null&&selected.sources.size()>1;
        serverStrip.setVisibility(toolsVisible&&!pip&&supports?View.VISIBLE:View.GONE);
        Catalog.Channel shown=supports?selected:null;
        int active=supports&&!replaying?switcher.index:-1;
        if(serverChannel!=shown){
            serverChannel=shown;renderedServer=-2;serverRow.removeAllViews();
            if(shown!=null)for(int i=0;i<shown.sources.size();i++){
                final int ix=i;String n=num(i+1);TextView b=text(n,12,INK,true);
                b.setId(View.generateViewId());b.setGravity(Gravity.CENTER);b.setSingleLine(true);b.setFocusable(true);b.setFocusableInTouchMode(television);
                b.setPaddingRelative(d(7),0,d(7),0);b.setCompoundDrawablePadding(d(3));b.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.player_server,0,0,0);
                String label=tr("السيرفر ")+n+tr("، ")+tr(shown.sources.get(i).name);
                b.setContentDescription(label);if(Build.VERSION.SDK_INT>=26)b.setTooltipText(label);
                b.setAccessibilityDelegate(new View.AccessibilityDelegate(){@Override public void onInitializeAccessibilityNodeInfo(View v,android.view.accessibility.AccessibilityNodeInfo info){super.onInitializeAccessibilityNodeInfo(v,info);info.setClassName(Button.class.getName());}});
                b.setOnClickListener(v->{if(serverChannel==selected&&(replaying||switcher.index!=ix||switcher.phase==Switcher.Phase.ERROR||switcher.phase==Switcher.Phase.ENDED||switcher.phase==Switcher.Phase.IDLE))manual(ix);refreshToolsTimer();});
                b.setNextFocusDownId(playToggle.getId());int diameter=d(television?54:48);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(diameter,diameter);if(i>0)lp.setMarginStart(d(6));serverRow.addView(b,lp);
            }
        }
        if(renderedServer!=active){
            renderedServer=active;for(int i=0;i<serverRow.getChildCount();i++){
                TextView b=(TextView)serverRow.getChildAt(i);boolean on=i==active;int color=on?BLACK:MOVIE_INK;b.setSelected(on);b.setTextColor(color);b.getCompoundDrawablesRelative()[0].mutate().setTint(color);
                StateListDrawable bg=new StateListDrawable();bg.addState(new int[]{android.R.attr.state_focused},serverCircle(on?movieAccent:0xee354b59,on?MOVIE_INK:movieAccent));bg.addState(new int[]{android.R.attr.state_pressed},serverCircle(on?movieAccent:0xee354b59,movieAccent));bg.addState(new int[0],serverCircle(on?movieAccent:0xd9071119,on?movieAccent:0xff5a6971));b.setBackground(bg);
            }
            int target=serverRow.getChildCount()==0?View.NO_ID:serverRow.getChildAt(active>=0&&active<serverRow.getChildCount()?active:0).getId();
            for(int i=0;i<buttonRow.getChildCount();i++)buttonRow.getChildAt(i).setNextFocusUpId(target);
        }
    }
    GradientDrawable serverCircle(int fill,int stroke){GradientDrawable b=new GradientDrawable();b.setShape(GradientDrawable.OVAL);b.setColor(fill);b.setStroke(d(1),stroke);return b;}
    StateListDrawable playerFocus(){StateListDrawable s=new StateListDrawable();s.addState(new int[]{android.R.attr.state_focused},round(android.graphics.Color.TRANSPARENT,8,ACCENT));s.addState(new int[0],round(android.graphics.Color.TRANSPARENT,8,0));return s;}
    final class LoadingArc extends View {final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);LoadingArc(){super(MainActivity.this);p.setColor(movieAccent);p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeWidth(d(3));} @Override protected void onDraw(Canvas c){float pad=d(4);c.drawArc(pad,pad,getWidth()-pad,getHeight()-pad,-90f+(SystemClock.uptimeMillis()%900L)*.4f,255f,false,p);if(isShown())postInvalidateOnAnimation();}}
    void hideKeyboard(){InputMethodManager m=(InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);if(m!=null)m.hideSoftInputFromWindow(search.getWindowToken(),0);search.clearFocus();}
    void toast(String n){Toast.makeText(this,n,Toast.LENGTH_SHORT).show();}
    int d(int x){return Math.round(getResources().getDisplayMetrics().density*x);}
    LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);return l;}
    LinearLayout line(){LinearLayout l=new LinearLayout(this);l.setOrientation(0);return l;}
    TextView text(String s,int sp,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextColor(color);t.setTextSize(sp);t.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);t.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
    TextView control(String label,Runnable a){TextView b=text(label,television?14:12,INK,true);b.setGravity(Gravity.CENTER);b.setSingleLine(true);b.setFocusable(true);b.setFocusableInTouchMode(television);b.setBackground(states(false));b.setOnClickListener(v->a.run());return b;}
    ImageButton glyph(LinearLayout row,int icon,String label,Runnable action){ImageButton b=new ImageButton(this);int size=television?54:48;b.setFocusable(true);b.setFocusableInTouchMode(television);b.setScaleType(ImageView.ScaleType.CENTER_INSIDE);int inset=d(television?11:10);b.setPadding(inset,inset,inset,inset);b.setBackground(glyphBackground(size));b.setOnClickListener(v->action.run());setGlyph(b,icon,label);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(d(size),d(size));if(row.getChildCount()>0)lp.setMarginStart(d(television?12:8));row.addView(b,lp);return b;}
    void setGlyph(ImageButton button,int icon,String label){button.setImageResource(icon);button.setTag(icon);button.setContentDescription(label);if(Build.VERSION.SDK_INT>=26)button.setTooltipText(label);}
    StateListDrawable playerSettingsFeedback(){
        StateListDrawable s=new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused},round(0x50314652,24,movieAccent));
        s.addState(new int[]{android.R.attr.state_pressed},round(0x50314652,24,0));
        s.addState(new int[0],new ColorDrawable(Color.TRANSPARENT));
        return s;
    }
    StateListDrawable glyphBackground(int diameter){StateListDrawable s=new StateListDrawable();s.addState(new int[]{android.R.attr.state_focused},round(0xed314652,diameter,movieAccent));s.addState(new int[]{android.R.attr.state_pressed},round(0xee354b59,diameter,movieAccent));s.addState(new int[0],round(0xcc071119,diameter,0xff5a6971));return s;}
    GradientDrawable round(int color,int radius,int stroke){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(d(radius));if(stroke!=0)g.setStroke(d(1),stroke);return g;}
    StateListDrawable states(boolean selected){StateListDrawable s=new StateListDrawable();s.addState(new int[]{android.R.attr.state_focused},round(selected?ACCENT:0xff344653,9,0xffffd48e));s.addState(new int[]{android.R.attr.state_pressed},round(selected?ACCENT:0xff314652,9,ACCENT));s.addState(new int[0],round(selected?ACCENT:PANEL,9,EDGE));return s;}
    StateListDrawable browseGroup(boolean active){StateListDrawable s=new StateListDrawable();s.addState(new int[]{android.R.attr.state_focused},round(active?RAIL_SELECTED:FOCUS,18,ACCENT));s.addState(new int[]{android.R.attr.state_pressed},round(FOCUS,18,0));s.addState(new int[0],round(active?RAIL_SELECTED:android.graphics.Color.TRANSPARENT,18,0));return s;}
    StateListDrawable focusOnly(){StateListDrawable s=new StateListDrawable();s.addState(new int[]{android.R.attr.state_focused},round(FOCUS,8,ACCENT));s.addState(new int[0],round(android.graphics.Color.TRANSPARENT,8,0));return s;}
    LinearLayout.LayoutParams margin(int height,int top,int bottom){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,height);p.topMargin=d(top);p.bottomMargin=d(bottom);return p;}
}
