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
    private String subtitleOriginal;
    private String subtitleMimeType;
    private int subtitleOffsetMs;

    private final java.util.concurrent.ExecutorService subtitleWorker=java.util.concurrent.Executors.newSingleThreadExecutor();


    private final ActivityResultLauncher<String[]> subtitlePicker = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), this::attachSubtitle);

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mediaUrl = getIntent().getStringExtra(EXTRA_URL);
        if (mediaUrl == null || mediaUrl.isBlank()) { finish(); return; }
        mediaMime = getIntent().getStringExtra(EXTRA_MIME_TYPE);
        if(getIntent().getBooleanExtra("private",false))getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        if (isImage(mediaUrl, mediaMime)) { showImage(mediaUrl); return; }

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
        subtitleOpacity=prefs.number("subtitle_opacity",70);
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
        player = new ExoPlayer.Builder(this, new androidx.media3.exoplayer.DefaultRenderersFactory(this).setEnableDecoderFallback(true))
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
        player.addListener(new Player.Listener() {
            @Override public void onCues(androidx.media3.common.text.CueGroup group){playerView.render(group.cues);}
            @Override public void onTimelineChanged(androidx.media3.common.Timeline timeline,int reason){
                if(chrome!=null)chrome.updateQueue();
            }
            @Override public void onMediaItemTransition(MediaItem item,int reason){
                if(item==null||item.localConfiguration==null)return;
                String next=item.localConfiguration.uri.toString();
                if(!next.equals(mediaUrl)){
                    if(reason==Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)savePosition(0);
                    playerView.render(java.util.Collections.emptyList());
                    mediaUrl=next;mediaMime=null;
                    subtitleOriginal=null;externalSubtitles.clear();subtitleOffsetMs=0;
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
                            attachSubtitle(Uri.parse(captions.get(index)));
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

        int generation=++subtitleGeneration;
        String mime=null;try{mime=getContentResolver().getType(uri);}catch(RuntimeException ignored){}
        String name=uri.toString();
        try(android.database.Cursor c=getContentResolver().query(uri,new String[]{android.provider.OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst())if(!c.isNull(0))name=c.getString(0);}catch(Exception ignored){}
        if(mime==null || !java.util.Set.of(MimeTypes.TEXT_VTT,MimeTypes.APPLICATION_TTML,MimeTypes.APPLICATION_SUBRIP,MimeTypes.TEXT_SSA).contains(mime))mime=subtitleMime(name);
        subtitleMimeType=mime;
        if(MimeTypes.APPLICATION_SUBRIP.equals(mime)||MimeTypes.TEXT_VTT.equals(mime)){
            subtitleWorker.execute(()->{
                try(java.io.InputStream in=getContentResolver().openInputStream(uri)){
                    java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();byte[] buffer=new byte[8192];int n;
                    while((n=in.read(buffer))!=-1){if(bytes.size()+n>4_000_000)throw new java.io.IOException("Subtitle too large");bytes.write(buffer,0,n);}
                    String text=SubtitleTiming.decode(bytes.toByteArray());
                    runOnUiThread(()->{if(isDestroyed()||generation!=subtitleGeneration)return;subtitleOriginal=text;subtitleOffsetMs=0;applySubtitleOffset();});
                }catch(Exception e){runOnUiThread(()->Toast.makeText(this,R.string.subtitle_load_failed,Toast.LENGTH_LONG).show());}
            });return;
        }
        subtitleOriginal=null;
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

    @Override public boolean dispatchKeyEvent(android.view.KeyEvent e){return chrome!=null&&chrome.key(e)||super.dispatchKeyEvent(e);}
    @Override public boolean dispatchGenericMotionEvent(android.view.MotionEvent e){if(chrome!=null)chrome.motion(e);return super.dispatchGenericMotionEvent(e);}
    @Override public boolean dispatchTouchEvent(android.view.MotionEvent e){if(chrome!=null)chrome.motion(e);return super.dispatchTouchEvent(e);}
    @Override public void onWindowFocusChanged(boolean has){super.onWindowFocusChanged(has);if(chrome!=null)chrome.suspend(!has);}
    private void menu(int title,int[] entries,java.util.function.IntConsumer action){
        String[] labels=new String[entries.length];for(int i=0;i<entries.length;i++)labels[i]=getString(entries[i]);
        new TvDialog(this).setTitle(title).setItems(labels,(d,w)->action.accept(w)).show();
    }
    private void pickSubtitle(){try{resumeAfterPicker=player.getPlayWhenReady();subtitlePicker.launch(new String[]{"*/*"});}catch(android.content.ActivityNotFoundException | SecurityException e){Toast.makeText(this,R.string.file_picker_unavailable,Toast.LENGTH_LONG).show();}}
    private void subtitleMenu(){
        menu(R.string.subtitle_track,new int[]{R.string.subtitle_track,R.string.add_subtitle,R.string.subtitle_size,R.string.subtitle_style,R.string.subtitle_position,R.string.subtitle_opacity,R.string.subtitle_timing},i->{
                switch(i){case 0->chooseTrack(C.TRACK_TYPE_TEXT);case 1->pickSubtitle();case 2->chooseSubtitleSize();case 3->chooseSubtitleStyle();case 4->chooseSubtitlePosition();case 5->chooseSubtitleOpacity();default->chooseSubtitleOffset();}
            });
    }
    private void showPlayerSettings(){
        menu(R.string.player_settings,new int[]{R.string.video_options,R.string.audio_options,R.string.subtitle_track,R.string.player_behavior,R.string.playback_info},w->{
            if(w==0)menu(R.string.video_options,new int[]{R.string.video_track,R.string.aspect_ratio},i->{if(i==0)chooseTrack(C.TRACK_TYPE_VIDEO);else chooseResizeMode();});
            else if(w==1)menu(R.string.audio_options,new int[]{R.string.audio_track,R.string.playback_speed},i->{if(i==0)chooseTrack(C.TRACK_TYPE_AUDIO);else if(!player.isCurrentMediaItemLive())chooseSpeed();else Toast.makeText(this,R.string.live_speed_unavailable,Toast.LENGTH_SHORT).show();});
            else if(w==2)subtitleMenu();
            else if(w==3)menu(R.string.player_behavior,new int[]{R.string.controls_timeout,R.string.start_fullscreen,R.string.resume_playback,R.string.sleep_timer},i->{
                if(i==0)new TvDialog(this).setTitle(R.string.controls_timeout).setItems(new String[]{"3 s","5 s","10 s",getString(R.string.never_hide)},(d,x)->{int ms=new int[]{3000,5000,10000,0}[x];prefs.put("player_hide",ms);chrome.setTimeout(ms);}).show();
                else if(i==3)new TvDialog(this).setTitle(R.string.sleep_timer).setItems(new String[]{getString(R.string.subtitle_off),"15 min","30 min","60 min","90 min"},(d,x)->{
                    timer.removeCallbacks(sleep);
                    if(x>0)timer.postDelayed(sleep,new int[]{0,15,30,60,90}[x]*60000L);
                }).show();
                else {String key=i==1?"player_fullscreen":"player_resume";boolean enabled=prefs.flag(key,true);new TvDialog(this).setTitle(i==1?R.string.start_fullscreen:R.string.resume_playback).setSingleChoiceItems(new String[]{getString(android.R.string.yes),getString(android.R.string.no)},enabled?0:1,(d,x)->{prefs.put(key,x==0);d.dismiss();}).show();}
            });
            else showDiagnostics();
        });
    }
    private void chooseSubtitlePosition(){
        menu(R.string.subtitle_position,new int[]{R.string.subtitle_low,R.string.subtitle_middle,R.string.subtitle_high},i->{subtitleBottom=new float[]{.04f,.08f,.16f}[i];prefs.put("subtitle_bottom",subtitleBottom);applySubtitleStyle();previewSubtitle();});
    }
    private void chooseSubtitleOpacity(){
        new TvDialog(this).setTitle(R.string.subtitle_opacity).setItems(new String[]{"0%","35%","70%","100%"},(d,w)->{subtitleOpacity=new int[]{0,35,70,100}[w];prefs.put("subtitle_opacity",subtitleOpacity);applySubtitleStyle();previewSubtitle();}).show();
    }
    private final Runnable clearSubtitlePreview=()->{if(player!=null&&playerView.getSubtitleView()!=null){playerView.render(player.getCurrentCues().cues);playerView.getSubtitleView().setCues(player.getCurrentCues().cues);}};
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
        String[] labels = {"0.5×","0.75×","1×","1.25×","1.5×","2×"};
        float[] speeds = {.5f,.75f,1f,1.25f,1.5f,2f};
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
        Typeface typeface = FontManager.vazirmatn(this);
        int foreground = styleIndex == 1 ? Color.YELLOW : Color.WHITE;
        int background = styleIndex == 2 ? Color.TRANSPARENT : (Math.round(subtitleOpacity*2.55f)<<24);
        subtitleView.setApplyEmbeddedStyles(false);
        subtitleView.setApplyEmbeddedFontSizes(false);
        subtitleView.setFractionalTextSize(subtitleSize);
        subtitleView.setBottomPaddingFraction(subtitleBottom);
        playerView.styleCaption(foreground,background,subtitleSize,subtitleBottom);
        subtitleView.setStyle(new CaptionStyleCompat(foreground, background, Color.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_OUTLINE, Color.BLACK, typeface));
    }

    private void chooseSubtitleOffset(){
        if(subtitleOriginal==null){Toast.makeText(this,R.string.subtitle_timing_hint,Toast.LENGTH_LONG).show();return;}
        String[] labels={"−1 s","−0.10 s","0","+0.10 s","+1 s"};
        int[] delta={-1000,-100,0,100,1000};
        new TvDialog(this).setTitle(getString(R.string.subtitle_timing)+" ("+subtitleOffsetMs+" ms)").setItems(labels,(d,w)->{subtitleOffsetMs=w==2?0:Math.max(-60000,Math.min(60000,subtitleOffsetMs+delta[w]));applySubtitleOffset();}).show();
    }
    private final List<java.io.File> subtitleFiles=new ArrayList<>();
    private void applySubtitleOffset(){
        int generation=++subtitleGeneration;
        String original=subtitleOriginal;
        long offset=subtitleOffsetMs;
        subtitleWorker.execute(()->{
            java.io.File temp=null;
            try{
                temp=java.io.File.createTempFile("subtitle-",".txt",getCacheDir());
                try(java.io.OutputStream out=new java.io.FileOutputStream(temp)){
                    out.write(SubtitleTiming.shift(original,offset).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                }
                java.io.File ready=temp;
                runOnUiThread(()->{
                    if(isDestroyed()||isFinishing()||generation!=subtitleGeneration){ready.delete();return;}
                    subtitleFiles.add(ready);
                    externalSubtitles.clear();
                    externalSubtitles.add(new MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(ready))
                        .setMimeType(subtitleMimeType).setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                        .setLabel(getString(R.string.external_subtitle)).build());
                    setMediaItem(player.getPlayWhenReady());
                });
            }catch(Exception e){
                if(temp!=null)temp.delete();
                runOnUiThread(()->{if(!isDestroyed()&&generation==subtitleGeneration)Toast.makeText(this,R.string.subtitle_load_failed,Toast.LENGTH_LONG).show();});
            }
        });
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
    private ArrayList<String> photos;
    private int photoIndex,photoGeneration;
    private boolean slideshow;
    private ImageView image;
    private final Runnable advance=()->stepImage(1);
    private void stepImage(int delta){
        timer.removeCallbacks(advance);
        photoIndex=Math.floorMod(photoIndex+delta,photos.size());
        decodeImage(photos.get(photoIndex));
        if(slideshow)timer.postDelayed(advance,5000);
    }
    private void showImage(String url) {
        android.widget.FrameLayout frame=new android.widget.FrameLayout(this);frame.setBackgroundColor(Color.BLACK);
        image=new ImageView(this);image.setScaleType(ImageView.ScaleType.FIT_CENTER);frame.addView(image,new android.widget.FrameLayout.LayoutParams(-1,-1));
        android.widget.Button back=new android.widget.Button(this);back.setText(R.string.back);back.setOnClickListener(v->finish());frame.addView(back,new android.widget.FrameLayout.LayoutParams(-2,-2,android.view.Gravity.TOP|android.view.Gravity.START));setContentView(frame);
        photos=getIntent().getStringArrayListExtra("photos");
        photoIndex=getIntent().getIntExtra("photo",0);
        if(photos==null||photos.isEmpty())photos=new ArrayList<>(List.of(url));
        if(photos.size()>1){
            android.widget.LinearLayout controls=new android.widget.LinearLayout(this);
            controls.setLayoutDirection(android.view.View.LAYOUT_DIRECTION_LTR);
            for(int delta=-1;delta<=1;delta++){
                int step=delta;
                android.widget.Button b=new android.widget.Button(this);
                b.setText(step==0?R.string.slideshow:step<0?R.string.video_prev:R.string.video_next);
                b.setOnClickListener(v->{
                    if(step==0){slideshow=!slideshow;b.setText(slideshow?R.string.pause_slides:R.string.slideshow);}
                    stepImage(step);
                });controls.addView(b);
            }
            frame.addView(controls,new android.widget.FrameLayout.LayoutParams(-2,-2,android.view.Gravity.BOTTOM|android.view.Gravity.CENTER_HORIZONTAL));
        }
        FontManager.apply(this,frame);
        decodeImage(url);
    }
    private void decodeImage(String url){
        int generation=++photoGeneration;
        subtitleWorker.execute(()->{
            try{
                if(generation!=photoGeneration)return;Uri uri=Uri.parse(url);android.graphics.BitmapFactory.Options options=new android.graphics.BitmapFactory.Options();options.inJustDecodeBounds=true;
                try(java.io.InputStream in=getContentResolver().openInputStream(uri)){android.graphics.BitmapFactory.decodeStream(in,null,options);}
                options.inSampleSize=1;while(options.outWidth/options.inSampleSize>1920||options.outHeight/options.inSampleSize>1080)options.inSampleSize*=2;options.inJustDecodeBounds=false;
                android.graphics.Bitmap bitmap;try(java.io.InputStream in=getContentResolver().openInputStream(uri)){bitmap=android.graphics.BitmapFactory.decodeStream(in,null,options);}
                runOnUiThread(()->{if(!isDestroyed()&&generation==photoGeneration){image.setImageBitmap(bitmap);if(bitmap==null)Toast.makeText(this,R.string.no_media,Toast.LENGTH_SHORT).show();}else if(bitmap!=null)bitmap.recycle();});
            }catch(Exception e){runOnUiThread(()->Toast.makeText(this,R.string.no_media,Toast.LENGTH_SHORT).show());}
        });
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
        return url.toLowerCase(Locale.ROOT).matches(".*\\.(jpg|jpeg|png|webp|gif|bmp)(\\?.*)?$");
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


    @Override protected void onStart(){super.onStart();if(slideshow)timer.postDelayed(advance,5000);}
    private void savePosition(long position){
        if(prefs.flag("player_resume",true)&&!getIntent().getBooleanExtra("private",false))
            new MediaHistory(this).save(mediaUrl,((TextView)findViewById(R.id.playerTitle)).getText().toString(),position,player.getDuration());
    }
    @Override protected void onStop(){
        super.onStop();timer.removeCallbacks(advance);
        if(player!=null){
            if(!player.isCurrentMediaItemLive()&&player.isCurrentMediaItemSeekable()&&!player.getCurrentTimeline().isEmpty()&&player.getPlayerError()==null)
                savePosition(player.getPlaybackState()==Player.STATE_ENDED?0:player.getCurrentPosition());
            health.cancel();player.pause();
        }
    }
    @Override protected void onDestroy() { timer.removeCallbacksAndMessages(null);if(health!=null)health.release();if(chrome!=null)chrome.close();if(playerView!=null&&playerView.getSubtitleView()!=null)playerView.getSubtitleView().removeCallbacks(clearSubtitlePreview);subtitleWorker.shutdownNow(); if (player != null) { player.release(); player = null; } for(java.io.File file:subtitleFiles)file.delete();super.onDestroy(); }
}
