package com.raha.browser.tv;

import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.res.ResourcesCompat;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;
import androidx.media3.ui.CaptionStyleCompat;
import androidx.media3.ui.PlayerView;
import androidx.media3.ui.SubtitleView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public class PlayerActivity extends AppCompatActivity {
    public static final String DEFAULT_USER_AGENT = "Mozilla/5.0 (Linux; Android 13; Android TV) AppleWebKit/537.36 Chrome/124.0 Safari/537.36 RahaTVBrowser/1.1";
    public static final String EXTRA_URL = "url";
    public static final String EXTRA_REFERER = "referer";
    public static final String EXTRA_USER_AGENT = "user_agent";
    public static final String EXTRA_COOKIE = "cookie";
    public static final String EXTRA_MAX_HEIGHT = "max_height";
    public static final String EXTRA_TITLE = "title";
    public static final String EXTRA_MIME_TYPE = "mime_type";
    public static final String EXTRA_HEADERS_JSON = "headers_json";

    SoundClock clock;
    private Listening listening;
    private PlayerChrome chrome;
    private PlaybackHealth health;
    private final android.os.Handler timer=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable sleep=this::stopForSleep;
    private void stopForSleep(){if(player!=null){player.pause();finish();}}
    private String aspectKey(){
        String host=Uri.parse(mediaUrl).getHost();
        return host!=null&&mediaUrl.startsWith("http")&&!getIntent().getBooleanExtra("private",false)?"aspect:"+host:"player_aspect";
    }
    private AppSettings prefs;
    private float subtitleBottom;
    private int subtitleOpacity;
    private ExoPlayer player;
    private RatioPlayerView playerView;
    private String mediaUrl;
    private String mediaMime;
    private final List<MediaItem.SubtitleConfiguration> externalSubtitles = new ArrayList<>();
    private float subtitleSize = 0.0533f;
    private int resizeModeIndex = 0;
    private int subtitleStyleIndex;
    private String decoderName="";
    private int droppedFrames, rebufferCount;
    private long prepareAt, firstFrameMs, rebufferAt, rebufferMs;
    private long resumePosition;
    private CaptionDesk desk;
    private String exportText;
    String tr(String fa,String en){
        return "fa".equals(getResources().getConfiguration().getLocales().get(0).getLanguage())?fa:en;
    }
    private final ActivityResultLauncher<String> exportPicker=registerForActivityResult(
        new ActivityResultContracts.CreateDocument("text/plain"),uri->{
            String copy=exportText;exportText=null;
            if(uri!=null&&copy!=null)this.subtitleWorker.execute(()->{
                try(var out=getContentResolver().openOutputStream(uri)){
                    out.write(copy.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                }catch(Exception ex){runOnUiThread(()->Toast.makeText(this,R.string.subtitle_load_failed,Toast.LENGTH_LONG).show());}
            });
        });
    void saveCopy(String text){
        exportText=text;
        try{exportPicker.launch("subtitle-utf8."+(text.startsWith("WEBVTT")?"vtt":text.contains("[Events]")?"ass":"srt"));}
        catch(RuntimeException e){exportText=null;Toast.makeText(this,R.string.file_picker_unavailable,Toast.LENGTH_LONG).show();}
    }
    private final java.util.concurrent.ExecutorService subtitleWorker=java.util.concurrent.Executors.newSingleThreadExecutor();


    private final ActivityResultLauncher<String[]> subtitlePicker = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), this::attachSubtitle);

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mediaUrl = getIntent().getStringExtra(EXTRA_URL);
        if (mediaUrl == null || mediaUrl.isBlank()) { finish(); return; }
        mediaMime = getIntent().getStringExtra(EXTRA_MIME_TYPE);
        if(getIntent().getBooleanExtra("private",false))getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        if (isImage(mediaUrl, mediaMime)) { gallery=new Gallery(this,mediaUrl,subtitleWorker); return; }

        setContentView(R.layout.activity_player);
        FontManager.apply(this, findViewById(android.R.id.content));
        playerView = findViewById(R.id.playerView);
        TextView title = findViewById(R.id.playerTitle);
        String displayTitle=getIntent().getStringExtra(EXTRA_TITLE);
        title.setText(displayTitle!=null?displayTitle:Uri.parse(mediaUrl).getHost());
        findViewById(R.id.playerStop).setOnClickListener(v->{player.pause();finish();});
        findViewById(R.id.playerBack).setOnClickListener(v -> finish());
        findViewById(R.id.playerSubtitle).setOnClickListener(v -> subtitleMenu());
        findViewById(R.id.playerSettings).setOnClickListener(v -> showPlayerSettings());

        prefs=new AppSettings(this);
        subtitleSize=prefs.decimal("subtitle_size",.0533f);
        subtitleBottom=prefs.decimal("subtitle_bottom",.08f);
        subtitleOpacity=prefs.number("subtitle_opacity",60);
        subtitleStyleIndex=prefs.number("subtitle_style",0);
        resizeModeIndex=Math.max(0,Math.min(6,prefs.number(aspectKey(),prefs.number("player_aspect",0))));
        buildPlayer();
        applySubtitleStyle();
        applyResize();
        chrome=new PlayerChrome(this,playerView,findViewById(R.id.playerToolbar),null,prefs.number("player_hide",3000));
        findViewById(R.id.playerFullscreen).setOnClickListener(v->chrome.setFullscreen(!chrome.isFullscreen()));
        getOnBackPressedDispatcher().addCallback(this,new androidx.activity.OnBackPressedCallback(true){
            @Override public void handleOnBackPressed(){if(chrome.dismissControls())return;if(chrome.isFullscreen())chrome.setFullscreen(false);else finish();}
        });
        chrome.start();chrome.updateQueue();
        if(getIntent().getBooleanExtra("web_next",false))chrome.webNext(()->{
            setResult(RESULT_OK,new android.content.Intent().putExtra("next",true));finish();
        });
        if(prefs.flag("player_fullscreen",true))chrome.setFullscreen(true);
    }

    private void buildPlayer() {
        int maxHeight = getIntent().getIntExtra(EXTRA_MAX_HEIGHT, new AppSettings(this).preferredHeight());
        DefaultTrackSelector trackSelector = new DefaultTrackSelector(this);
        DefaultTrackSelector.Parameters.Builder parameters = trackSelector.buildUponParameters()
                .setAllowVideoMixedMimeTypeAdaptiveness(false)
                .setAllowVideoNonSeamlessAdaptiveness(false)
                .setExceedRendererCapabilitiesIfNecessary(false);
        if (maxHeight > 0) parameters.setMaxVideoSize(Integer.MAX_VALUE, maxHeight);
        parameters.setPreferredTextLanguage("fa");
        trackSelector.setParameters(parameters);

        DefaultLoadControl loadControl=PlaybackHealth.buffers(this,false);

        Map<String,String> headers = parseHeaders(getIntent().getStringExtra(EXTRA_HEADERS_JSON));
        put(headers, "Referer", getIntent().getStringExtra(EXTRA_REFERER));
        put(headers, "Origin", originOf(getIntent().getStringExtra(EXTRA_REFERER)));
        put(headers, "Cookie", getIntent().getStringExtra(EXTRA_COOKIE));
        headers.putIfAbsent("Accept", "*/*");
        headers.putIfAbsent("Connection", "keep-alive");

        String userAgent = value(EXTRA_USER_AGENT, headers.getOrDefault("User-Agent", DEFAULT_USER_AGENT));
        headers.remove("User-Agent");
        DefaultDataSource.Factory dataSource = StreamingDataSource.create(this,mediaUrl,userAgent,headers);
        clock=new SoundClock(this);
        player = new ExoPlayer.Builder(this,clock)
                .setSeekBackIncrementMs(10000).setSeekForwardIncrementMs(10000)
                .setTrackSelector(trackSelector)
                .setLoadControl(loadControl)
                .setMediaSourceFactory(new androidx.media3.exoplayer.source.DefaultMediaSourceFactory(dataSource))
                .build();
        health=new PlaybackHealth(player);
        playerView.setPlayer(player);
        playerView.setUseController(false);
        playerView.setControllerAutoShow(false);
        player.setAudioAttributes(new androidx.media3.common.AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),true);
        player.setHandleAudioBecomingNoisy(true);
        player.addAnalyticsListener(new androidx.media3.exoplayer.analytics.AnalyticsListener(){
            @Override public void onVideoDecoderInitialized(EventTime eventTime,String name,long timestamp,long duration){decoderName=name;}
            @Override public void onDroppedVideoFrames(EventTime eventTime,int count,long elapsedMs){droppedFrames+=count;}
        });
        if(prefs.flag("player_resume",true)&&!getIntent().getBooleanExtra("private",false))resumePosition=new MediaHistory(this).position(mediaUrl);
        desk=new CaptionDesk(this,player,playerView,subtitleWorker,prefs);
        desk.movie(mediaUrl);
        player.addListener(new Player.Listener() {
            @Override public void onCues(androidx.media3.common.text.CueGroup group){desk.nativeCues(group.cues);}
            @Override public void onTimelineChanged(androidx.media3.common.Timeline timeline,int reason){
                if(chrome!=null)chrome.updateQueue();
            }
            @Override public void onPlayWhenReadyChanged(boolean play,int reason){
                cancelNext();
                if(!play&&foreground&&reason==Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM
                        &&prefs.number("queue_end",0)==2&&player.hasNextMediaItem()&&chrome!=null){
                    beforeCountdown=((TextView)findViewById(R.id.playerTitle)).getText();
                    pendingNext=5;chrome.reveal();countdown.run();
                }
            }
            @Override public void onMediaItemTransition(MediaItem item,int reason){
                cancelNext();resetLoop();
                if(item==null||item.localConfiguration==null)return;
                String next=item.localConfiguration.uri.toString();
                if(!next.equals(mediaUrl)){
                    if(reason==Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)savePosition(0);
                    playerView.render(java.util.Collections.emptyList());
                    mediaUrl=next;mediaMime=null;
                    desk.movie(next);externalSubtitles.clear();
                    player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                        .clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT,false).build());
                    subtitleGeneration++;
                    resetMetrics();
                }
                var titles=getIntent().getStringArrayListExtra("local_titles");
                int index=player.getCurrentMediaItemIndex();
                var captions=getIntent().getStringArrayListExtra("sidecars");
                if(captions!=null&&index>=0&&index<captions.size()&&!captions.get(index).isEmpty()
                        &&item.localConfiguration.subtitleConfigurations.isEmpty()){
                    int token=subtitleGeneration;
                    playerView.post(()->{
                        if(!isDestroyed()&&!isFinishing()&&token==subtitleGeneration&&player.getCurrentMediaItemIndex()==index)
                            {desk.select(0);attachSubtitle(Uri.parse(captions.get(index)));}
                    });
                }
                if(titles!=null && index>=0 && index<titles.size())((TextView)findViewById(R.id.playerTitle)).setText(titles.get(index));
                if(chrome!=null)chrome.updateQueue();
            }
            @Override public void onVideoSizeChanged(androidx.media3.common.VideoSize size){originalSize(size);}
            @Override public void onRenderedFirstFrame(){if(firstFrameMs<0){
                    firstFrameMs=android.os.SystemClock.elapsedRealtime()-prepareAt;
                    if(!getIntent().getBooleanExtra("private",false)){
                        String url=mediaUrl;
                        playerView.postDelayed(()->{
                            if(!isFinishing()&&!isDestroyed()&&url.equals(mediaUrl)&&player!=null&&player.isPlaying())
                                HomePreviews.capture(PlayerActivity.this,url,playerView.getVideoSurfaceView());
                        },1500);
                    }
                }}
            @Override public void onPlaybackStateChanged(int state){
                if(state==Player.STATE_ENDED&&chrome!=null){savePosition(0);chrome.reveal();}
                long now=android.os.SystemClock.elapsedRealtime();
                if(state==Player.STATE_BUFFERING&&firstFrameMs>=0&&player.getPlayWhenReady()&&rebufferAt==0){rebufferAt=now;rebufferCount++;}
                else if(state!=Player.STATE_BUFFERING&&rebufferAt!=0){rebufferMs+=now-rebufferAt;rebufferAt=0;}
            }
            @Override public void onPlayerError(PlaybackException error) {
                if(isFinishing()||isDestroyed()||health.recover(error))return;
                new TvDialog(PlayerActivity.this)
                    .setMessage(getString(R.string.playback_failed,error.getErrorCodeName()))
                    .setPositiveButton(R.string.retry_play,(dialog,which)->{
                        if(player==null)return;
                        if(error.errorCode==PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW)player.seekToDefaultPosition();
                        player.prepare();player.play();
                    }).setNegativeButton(android.R.string.cancel,null).show();
            }
        });
        listening=new Listening(this,player,playerView,subtitleWorker);
        listening.prefer(prefs.number("audio_language",0));
        setMediaItem(true);
    }

    private int subtitleGeneration;
    private void resetMetrics(){
        prepareAt=android.os.SystemClock.elapsedRealtime();
        firstFrameMs=-1;rebufferAt=0;rebufferMs=0;rebufferCount=0;droppedFrames=0;
    }

    private void setMediaItem(boolean play) {
        long position = player == null ? 0 : player.getCurrentPosition();
        MediaItem.Builder builder = new MediaItem.Builder().setUri(Uri.parse(mediaUrl));
        String mime = mediaMime == null || mediaMime.isBlank() ? inferMime(mediaUrl) : normalizeMime(mediaMime);
        if (mime != null && !mime.isBlank() && !mime.endsWith("/*")) builder.setMimeType(mime);
        if (!externalSubtitles.isEmpty()){
            builder.setSubtitleConfigurations(externalSubtitles);
            player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT,false).build());
        }
        resetMetrics();
        if(player.getCurrentMediaItem()!=null){
            player.replaceMediaItem(player.getCurrentMediaItemIndex(),builder.build());
            if(!player.isCurrentMediaItemLive())player.seekTo(position);
        }else{
            var urls=getIntent().getStringArrayListExtra("local_queue");
            int index=getIntent().getIntExtra("local_index",-1);
            long start=resumePosition>0?resumePosition:C.TIME_UNSET;
            if(urls!=null && index>=0 && index<urls.size() && mediaUrl.equals(urls.get(index))){
                List<MediaItem> items=new ArrayList<>();
                for(String url:urls)items.add(MediaItem.fromUri(url));
                items.set(index,builder.build());
                player.setMediaItems(items,index,start);
            }else player.setMediaItem(builder.build(),start);
        }
        player.prepare();
        player.setPlayWhenReady(play);
    }

    private boolean resumeAfterPicker;
    private void attachSubtitle(Uri uri) {
        if(player==null)return;
        if(resumeAfterPicker)player.play();
        resumeAfterPicker=false;
        if (uri == null) return;

        subtitleGeneration++;
        String mime=null;try{mime=getContentResolver().getType(uri);}catch(RuntimeException ignored){}
        String name=uri.toString();
        try(android.database.Cursor c=getContentResolver().query(uri,new String[]{android.provider.OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst())if(!c.isNull(0))name=c.getString(0);}catch(Exception ignored){}
        if(mime==null || !java.util.Set.of(MimeTypes.TEXT_VTT,MimeTypes.APPLICATION_TTML,MimeTypes.APPLICATION_SUBRIP,MimeTypes.TEXT_SSA).contains(mime))mime=subtitleMime(name);
        if(!MimeTypes.APPLICATION_TTML.equals(mime)){
            desk.read(uri);
            return;
        }
        desk.clear();
        MediaItem.SubtitleConfiguration config = new MediaItem.SubtitleConfiguration.Builder(uri)
                .setMimeType(mime)
                .setLanguage(Locale.getDefault().getLanguage())
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .setLabel(getString(R.string.external_subtitle))
                .build();
        externalSubtitles.clear();
        externalSubtitles.add(config);
        setMediaItem(player.getPlayWhenReady());
        Toast.makeText(this, R.string.subtitle_loaded, Toast.LENGTH_SHORT).show();
    }

    @Override public boolean dispatchKeyEvent(android.view.KeyEvent e){if(beforeCountdown!=null&&e.getAction()==0){cancelNext();if(e.getKeyCode()==android.view.KeyEvent.KEYCODE_BACK)return true;}return gallery!=null&&gallery.key(e)||chrome!=null&&chrome.key(e)||super.dispatchKeyEvent(e);}
    @Override public boolean dispatchGenericMotionEvent(android.view.MotionEvent e){if(chrome!=null)chrome.motion(e);return super.dispatchGenericMotionEvent(e);}
    @Override public boolean dispatchTouchEvent(android.view.MotionEvent e){if(chrome!=null)chrome.motion(e);return super.dispatchTouchEvent(e);}
    @Override public void onWindowFocusChanged(boolean has){super.onWindowFocusChanged(has);if(chrome!=null)chrome.suspend(!has);}
    private void menu(int title,int[] entries,java.util.function.IntConsumer action){
        String[] labels=new String[entries.length];for(int i=0;i<entries.length;i++)labels[i]=getString(entries[i]);
        new TvDialog(this).setTitle(title).setItems(labels,(d,w)->action.accept(w)).show();
    }
    void pickSubtitle(){try{resumeAfterPicker=player.getPlayWhenReady();subtitlePicker.launch(new String[]{"*/*"});}catch(android.content.ActivityNotFoundException | SecurityException e){Toast.makeText(this,R.string.file_picker_unavailable,Toast.LENGTH_LONG).show();}}
    private void subtitleMenu(){
        new TvDialog(this).setTitle(R.string.subtitle_track).setItems(new String[]{
            getString(R.string.subtitle_track),getString(R.string.add_subtitle),
            tr("زیرنویس اول · کدگذاری و هماهنگی","Primary · encoding & sync"),
            tr("زیرنویس دوم","Second subtitle"),getString(R.string.subtitle_timing),
            getString(R.string.subtitle_size),getString(R.string.subtitle_style),getString(R.string.subtitle_position),
            getString(R.string.subtitle_opacity),tr("قلم و سایه","Typeface & shadow")},(d,i)->{
            switch(i){
                case 0 -> chooseTrack(C.TRACK_TYPE_TEXT);
                case 1 -> {desk.select(0);pickSubtitle();}
                case 2,3 -> desk.tools(i-2);
                case 4 -> desk.timing();
                case 5 -> chooseSubtitleSize();
                case 6 -> chooseSubtitleStyle();
                case 7 -> chooseSubtitlePosition();
                case 8 -> chooseSubtitleOpacity();
                case 9 -> new TvDialog(this).setItems(new String[]{"Vazirmatn",tr("قلم سیستم","System font"),tr("تغییر سایه","Toggle shadow"),tr("تغییر فاصلهٔ خطوط","Toggle line spacing")},(dialog,w)->{
                    if(w<2)prefs.put("caption_system",w==1);
                    else {String k=w==2?"caption_shadow":"caption_space";prefs.put(k,!prefs.flag(k,w==2));}
                    applySubtitleStyle();previewSubtitle();
                }).show();
            }
        }).show();
    }
    private long pointA=-1,pointB=-1;
    private int pendingNext;
    private boolean foreground;
    private final Runnable checkLoop=new Runnable(){
        public void run(){
            if(player==null||pointB<0||!foreground)return;
            if(player.isPlaying()&&player.getCurrentPosition()>=pointB)player.seekTo(pointA);
            timer.postDelayed(this,120);
        }
    };
    private void resetLoop(){
        timer.removeCallbacks(checkLoop);pointA=pointB=-1;
    }
    private final Runnable countdown=new Runnable(){
        public void run(){
            if(!foreground||player==null||player.getPlayWhenReady()||!player.hasNextMediaItem())return;
            if(pendingNext<=0){player.seekToNextMediaItem();player.play();return;}
            ((TextView)findViewById(R.id.playerTitle)).setText(getString(R.string.next_seconds,pendingNext--));
            timer.postDelayed(this,1000);
        }
    };
    private CharSequence beforeCountdown;
    private void cancelNext(){
        timer.removeCallbacks(countdown);
        if(beforeCountdown!=null){
            ((TextView)findViewById(R.id.playerTitle)).setText(beforeCountdown);
            beforeCountdown=null;
        }
    }
    private void queueOptions(){
        new TvDialog(this).setTitle(R.string.queue_options).setItems(new String[]{
            tr("رد کردن تیتراژ","Skip intro"),
            tr("تکرار بخشی از فیلم","Loop segment")+" · "+(pointA<0?"A":pointB<0?"B":"×"),
            tr("پخش قسمت بعدی","Next episode"),
            tr("بزرگ‌نمایی تصویر","Picture zoom")},(dialog,x)->{
            if(x==2){
                new TvDialog(this).setSingleChoiceItems(new String[]{tr("خودکار","Automatic"),tr("توقف","Pause"),tr("شمارش معکوس ۵ ثانیه","5 second countdown")},
                    prefs.number("queue_end",0),(d,w)->{
                        d.dismiss();prefs.put("queue_end",w);
                        player.setPauseAtEndOfMediaItems(w!=0&&!listening.music());
                    }).show();return;
            }
            if(x==3){
                new TvDialog(this).setItems(new String[]{"100%","110%","125%","150%","175%","200%"},(d,w)->{
                    var surface=playerView.getVideoSurfaceView();
                    if(surface!=null){
                        float scale=new float[]{1,1.1f,1.25f,1.5f,1.75f,2}[w];
                        surface.setScaleX(scale);surface.setScaleY(scale);
                    }
                }).show();return;
            }
            if(!player.isCurrentMediaItemSeekable()){Toast.makeText(this,tr("قابل جابه‌جایی نیست","Not seekable"),Toast.LENGTH_SHORT).show();return;}
            if(x==0)new TvDialog(this).setItems(new String[]{"30 s","60 s","90 s","120 s"},(d,w)->player.seekTo(player.getCurrentPosition()+(w+1)*30000L)).show();
            else if(pointA<0){pointA=player.getCurrentPosition();Toast.makeText(this,"A ✓",Toast.LENGTH_SHORT).show();}
            else if(pointB<0&&player.getCurrentPosition()>pointA+500){
                pointB=player.getCurrentPosition();player.seekTo(pointA);checkLoop.run();Toast.makeText(this,"A ↔ B",Toast.LENGTH_SHORT).show();
            }else{resetLoop();Toast.makeText(this,R.string.subtitle_off,Toast.LENGTH_SHORT).show();}
        }).show();
    }

    private void showPlayerSettings(){
        menu(R.string.player_settings,new int[]{R.string.video_options,R.string.audio_options,R.string.subtitle_track,R.string.player_behavior,R.string.playback_info,R.string.queue_options},w->{
            if(w==0)menu(R.string.video_options,new int[]{R.string.video_track,R.string.aspect_ratio},i->{if(i==0)chooseTrack(C.TRACK_TYPE_VIDEO);else chooseResizeMode();});
            else if(w==1)menu(R.string.audio_options,new int[]{R.string.audio_track,R.string.playback_speed,R.string.sound_tools},i->{if(i==2)listening.menu();else if(i==0)chooseTrack(C.TRACK_TYPE_AUDIO);else if(!player.isCurrentMediaItemLive())chooseSpeed();else Toast.makeText(this,R.string.live_speed_unavailable,Toast.LENGTH_SHORT).show();});
            else if(w==2)subtitleMenu();
            else if(w==3)menu(R.string.player_behavior,new int[]{R.string.controls_timeout,R.string.start_fullscreen,R.string.resume_playback,R.string.sleep_timer},i->{
                if(i==0)new TvDialog(this).setTitle(R.string.controls_timeout).setItems(new String[]{"3 s","5 s","10 s",getString(R.string.never_hide)},(d,x)->{int ms=new int[]{3000,5000,10000,0}[x];prefs.put("player_hide",ms);chrome.setTimeout(ms);}).show();
                else if(i==3)new TvDialog(this).setTitle(R.string.sleep_timer).setItems(new String[]{getString(R.string.subtitle_off),"15 min","30 min","60 min","90 min"},(d,x)->{
                    timer.removeCallbacks(sleep);
                    if(x>0)timer.postDelayed(sleep,new int[]{0,15,30,60,90}[x]*60000L);
                }).show();
                else {String key=i==1?"player_fullscreen":"player_resume";boolean enabled=prefs.flag(key,true);new TvDialog(this).setTitle(i==1?R.string.start_fullscreen:R.string.resume_playback).setSingleChoiceItems(new String[]{getString(android.R.string.yes),getString(android.R.string.no)},enabled?0:1,(d,x)->{prefs.put(key,x==0);d.dismiss();}).show();}
            });
            else if(w==5)queueOptions();else showDiagnostics();
        });
    }
    private void chooseSubtitlePosition(){
        menu(R.string.subtitle_position,new int[]{R.string.subtitle_low,R.string.subtitle_middle,R.string.subtitle_high},i->{subtitleBottom=new float[]{.04f,.08f,.16f}[i];prefs.put("subtitle_bottom",subtitleBottom);applySubtitleStyle();previewSubtitle();});
    }
    private void chooseSubtitleOpacity(){
        new TvDialog(this).setTitle(R.string.subtitle_opacity).setItems(new String[]{"0%","35%","70%","100%"},(d,w)->{subtitleOpacity=new int[]{0,35,70,100}[w];prefs.put("subtitle_opacity",subtitleOpacity);applySubtitleStyle();previewSubtitle();}).show();
    }
    private final Runnable clearSubtitlePreview=()->{if(player!=null&&playerView.getSubtitleView()!=null){desk.refresh();desk.nativeCues(player.getCurrentCues().cues);playerView.getSubtitleView().setCues(player.getCurrentCues().cues);}};
    private void previewSubtitle(){
        SubtitleView view=playerView.getSubtitleView();if(view==null)return;
        view.removeCallbacks(clearSubtitlePreview);
        playerView.render(java.util.List.of(new androidx.media3.common.text.Cue.Builder().setText(getString(R.string.subtitle_preview)).build()));
        view.postDelayed(clearSubtitlePreview,2000);
    }
    private void applyResize(){
        playerView.aspect(resizeModeIndex);
        originalSize(player.getVideoSize());
    }
    private void originalSize(androidx.media3.common.VideoSize size){
        var params=playerView.getLayoutParams();
        if(!(params instanceof android.widget.FrameLayout.LayoutParams frame))return;
        frame.gravity=android.view.Gravity.CENTER;
        frame.width=resizeModeIndex==6&&size.width>0?Math.min(getResources().getDisplayMetrics().widthPixels,Math.round(size.width*size.pixelWidthHeightRatio)):-1;
        frame.height=resizeModeIndex==6&&size.height>0?Math.min(getResources().getDisplayMetrics().heightPixels,size.height):-1;
        playerView.setLayoutParams(frame);
    }

    private void chooseSpeed() {
        String[] labels = {"0.25×","0.5×","0.75×","1×","1.25×","1.5×","1.75×","2×","2.5×","3×"};
        float[] speeds = {.25f,.5f,.75f,1f,1.25f,1.5f,1.75f,2f,2.5f,3f};
        new TvDialog(this).setTitle(R.string.playback_speed).setItems(labels, (d,w) -> player.setPlaybackSpeed(speeds[w])).show();
    }

    private void chooseResizeMode() {
        String[] labels = {getString(R.string.fit),getString(R.string.fill),getString(R.string.zoom),"16:9","4:3","21:9",getString(R.string.original_pixels)};
        new TvDialog(this).setTitle(R.string.aspect_ratio).setSingleChoiceItems(labels, resizeModeIndex, (d,w) -> { resizeModeIndex=w; prefs.put(aspectKey(),w); applyResize(); d.dismiss(); }).show();
    }

    private void chooseSubtitleSize() {
        String[] labels = {getString(R.string.small), getString(R.string.medium), getString(R.string.large), getString(R.string.extra_large)};
        float[] sizes = {.042f,.0533f,.066f,.08f};
        new TvDialog(this).setTitle(R.string.subtitle_size).setItems(labels, (d,w) -> { subtitleSize=sizes[w]; prefs.put("subtitle_size",subtitleSize); applySubtitleStyle(); previewSubtitle(); }).show();
    }

    private void chooseSubtitleStyle() {
        String[] labels = {getString(R.string.subtitle_white_black), getString(R.string.subtitle_yellow_black), getString(R.string.subtitle_white_transparent)};
        new TvDialog(this).setTitle(R.string.subtitle_style).setItems(labels, (d,w) -> {prefs.put("subtitle_style",w);applySubtitleStyle(w);previewSubtitle();}).show();
    }

    private void applySubtitleStyle() { applySubtitleStyle(subtitleStyleIndex); }
    private void applySubtitleStyle(int styleIndex) {
        subtitleStyleIndex=styleIndex;
        SubtitleView subtitleView = playerView.getSubtitleView();
        if (subtitleView == null) return;
        Typeface typeface = prefs.flag("caption_system",false)?Typeface.DEFAULT:FontManager.vazirmatn(this);
        int foreground = styleIndex == 1 ? Color.YELLOW : Color.WHITE;
        int background = styleIndex == 2 ? Color.TRANSPARENT : (Math.round(subtitleOpacity*2.55f)<<24);
        subtitleView.setApplyEmbeddedStyles(false);
        subtitleView.setApplyEmbeddedFontSizes(false);
        subtitleView.setFractionalTextSize(subtitleSize);
        subtitleView.setBottomPaddingFraction(subtitleBottom);
        playerView.styleCaption(foreground,background,subtitleSize,subtitleBottom);
        subtitleView.setStyle(new CaptionStyleCompat(foreground, background, Color.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_OUTLINE, Color.BLACK, typeface));
    }

    private void chooseTrack(int type){
        List<String> labels=new ArrayList<>();List<androidx.media3.common.TrackSelectionOverride> choices=new ArrayList<>();
        labels.add(getString(R.string.quality_auto));choices.add(null);
        if(type==C.TRACK_TYPE_TEXT){labels.add(getString(R.string.subtitle_off));choices.add(null);}
        for(androidx.media3.common.Tracks.Group group:player.getCurrentTracks().getGroups()){
            if(group.getType()!=type)continue;
            for(int i=0;i<group.length;i++){
                if(!group.isTrackSupported(i))continue;
                androidx.media3.common.Format f=group.getTrackFormat(i);
                String label=f.label!=null?f.label:f.language!=null?f.language:"";
                if(f.height>0)label+=" "+f.height+"p";
                if(f.bitrate>0)label+=" "+(f.bitrate/1000)+" kbps";
                if(label.isBlank())label=Integer.toString(i+1);
                labels.add(label);choices.add(new androidx.media3.common.TrackSelectionOverride(group.getMediaTrackGroup(),i));
            }
        }
        new TvDialog(this).setItems(labels.toArray(new String[0]),(d,w)->{
            if(type==C.TRACK_TYPE_TEXT)desk.clear();
            androidx.media3.common.TrackSelectionParameters.Builder params=player.getTrackSelectionParameters().buildUpon().clearOverridesOfType(type).setTrackTypeDisabled(type,type==C.TRACK_TYPE_TEXT&&w==1);
            if(choices.get(w)!=null)params.setOverrideForType(choices.get(w));player.setTrackSelectionParameters(params.build());
        }).show();
    }
    private void showDiagnostics(){
        androidx.media3.common.Format f=player.getVideoFormat();
        String info=getString(R.string.first_frame)+": "+(firstFrameMs<0?"—":firstFrameMs+" ms")+"\n"+getString(R.string.rebuffer)+": "+rebufferCount+" / "+(rebufferMs+(rebufferAt==0?0:android.os.SystemClock.elapsedRealtime()-rebufferAt))+" ms\n"+getString(R.string.decoder_label)+": "+decoderName+"\n"+getString(R.string.dropped_frames)+": "+droppedFrames+"\n"+getString(R.string.buffer_label)+": "+player.getTotalBufferedDuration()+" ms";
        if(f!=null)info+="\n"+f.width+"×"+f.height+" / "+f.codecs
                +(f.frameRate>0?" / "+Math.round(f.frameRate)+" fps":"")+(f.bitrate>0?" / "+(f.bitrate/1000)+" kbps":"");
        new TvDialog(this).setTitle(R.string.playback_info).setMessage(info).setPositiveButton(android.R.string.ok,null).show();
    }
    private Gallery gallery;
    private final ActivityResultLauncher<String[]> musicPicker=registerForActivityResult(
        new ActivityResultContracts.OpenDocument(),uri->{if(gallery!=null)gallery.music(uri);});
    void pickMusic(){
        try{musicPicker.launch(new String[]{"audio/*"});}
        catch(RuntimeException e){Toast.makeText(this,R.string.file_picker_unavailable,Toast.LENGTH_LONG).show();}
    }

    private String subtitleMime(String raw) {
        String value = raw.toLowerCase(Locale.ROOT);
        if(value.endsWith(".ass")||value.endsWith(".ssa"))return MimeTypes.TEXT_SSA;
        if (value.contains(".vtt")) return MimeTypes.TEXT_VTT;
        if (value.contains(".ttml") || value.contains(".xml")) return MimeTypes.APPLICATION_TTML;
        return MimeTypes.APPLICATION_SUBRIP;
    }

    private String inferMime(String rawUrl) {
        String url = String.valueOf(Uri.parse(rawUrl).getPath()).toLowerCase(Locale.ROOT);
        if (url.endsWith(".m3u8")) return MimeTypes.APPLICATION_M3U8;
        if (url.endsWith(".mpd")) return MimeTypes.APPLICATION_MPD;
        if (url.endsWith(".mp3")) return MimeTypes.AUDIO_MPEG;
        if (url.endsWith(".mp4") || url.endsWith(".m4v")) return MimeTypes.VIDEO_MP4;
        if (url.endsWith(".webm")) return MimeTypes.VIDEO_WEBM;
        if (url.endsWith(".ts") || url.endsWith(".m2ts")) return MimeTypes.VIDEO_MP2T;
        return null;
    }

    private String normalizeMime(String mime) {
        if (mime.equalsIgnoreCase("application/x-mpegURL") || mime.equalsIgnoreCase("application/vnd.apple.mpegurl") || mime.equalsIgnoreCase("audio/x-mpegurl")) return MimeTypes.APPLICATION_M3U8;
        if (mime.equalsIgnoreCase("application/dash+xml")) return MimeTypes.APPLICATION_MPD;
        return mime;
    }

    private boolean isImage(String url, String mime) {
        if (mime != null && mime.startsWith("image/")) return true;
        return url.toLowerCase(Locale.ROOT).matches(".*\\.(jpg|jpeg|png|webp|gif|bmp|heic|heif|avif)(\\?.*)?$");
    }

    private String originOf(String referer) {
        try { Uri uri = Uri.parse(referer); if (uri.getScheme() == null || uri.getAuthority() == null) return null; return uri.getScheme() + "://" + uri.getAuthority(); }
        catch (Exception e) { return null; }
    }

    private String value(String key, String fallback) { String v=getIntent().getStringExtra(key); return v==null||v.isBlank()?fallback:v; }
    private void put(Map<String,String> map, String key, String value) { if (value != null && !value.isBlank()) map.put(key, value); }

    private Map<String,String> parseHeaders(String json) {
        Map<String,String> headers = new HashMap<>();
        if (json == null || json.isBlank()) return headers;
        try { JSONObject object = new JSONObject(json); Iterator<String> keys = object.keys(); while (keys.hasNext()) { String key=keys.next(); String value=object.optString(key,""); if(!key.isBlank()&&!value.isBlank()) headers.put(key,value); } }
        catch (Exception ignored) {}
        return headers;
    }

    static String headersToJson(Map<String,String> headers) { return new JSONObject(headers == null ? Map.of() : headers).toString(); }


    @Override protected void onStart(){super.onStart();foreground=true;checkLoop.run();if(gallery!=null)gallery.start();}
    private void savePosition(long position){
        if(prefs.flag("player_resume",true)&&!getIntent().getBooleanExtra("private",false))
            new MediaHistory(this).save(mediaUrl,((TextView)findViewById(R.id.playerTitle)).getText().toString(),position,player.getDuration());
    }
    @Override protected void onStop(){
        super.onStop();foreground=false;cancelNext();timer.removeCallbacks(checkLoop);if(gallery!=null)gallery.stop();
        if(player!=null){
            if(!player.isCurrentMediaItemLive()&&player.isCurrentMediaItemSeekable()&&!player.getCurrentTimeline().isEmpty()&&player.getPlayerError()==null)
                savePosition(player.getPlaybackState()==Player.STATE_ENDED?0:player.getCurrentPosition());
            health.cancel();if(listening==null||!listening.background||isFinishing())player.pause();
        }
    }
    @Override protected void onDestroy() { timer.removeCallbacksAndMessages(null);if(health!=null)health.release();if(chrome!=null)chrome.close();if(playerView!=null&&playerView.getSubtitleView()!=null)playerView.getSubtitleView().removeCallbacks(clearSubtitlePreview);if(gallery!=null)gallery.close();if(listening!=null)listening.close();subtitleWorker.shutdownNow(); if (player != null) { player.release(); player = null; } if(desk!=null)desk.clear();super.onDestroy(); }
}
