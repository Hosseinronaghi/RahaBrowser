package com.raha.browser.tv;

import android.content.ActivityNotFoundException;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.PlayerView;

import org.json.JSONArray;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public class IptvActivity extends AppCompatActivity {
    private record Channel(String name, String url, String group, Map<String,String> headers) {}

    private static final String PREFS = "iptv_sources";
    private static final String KEY_SOURCES = "sources";
    private List<Channel> allChannels = List.of();
    private final List<Channel> visibleChannels = new ArrayList<>();
    private final List<String> savedSources = new ArrayList<>();
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private ArrayAdapter<String> channelAdapter;
    private ArrayAdapter<String> sourceAdapter;
    private EditText source;
    private TextView nowPlaying;
    private ExoPlayer player;
    private int loadGeneration;
    private android.view.View channelsPanel;
    private PlayerChrome chrome;
    private okhttp3.Call loadingCall;
    private java.util.concurrent.Future<?> loadingTask, searchTask;
    private final ExecutorService searchWorker=Executors.newSingleThreadExecutor();
    private final android.os.Handler main=new android.os.Handler(android.os.Looper.getMainLooper());
    private Runnable pendingSearch;
    private int searchVersion;
    private String query="";
    private record Playlist(List<Channel> channels,boolean hls) {}
    private boolean fullScreen;
    private final OkHttpClient client=new OkHttpClient.Builder().connectTimeout(java.time.Duration.ofSeconds(20)).readTimeout(java.time.Duration.ofSeconds(30)).followSslRedirects(false).build();
    private final ActivityResultLauncher<String[]> filePicker = registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::loadFile);

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getOnBackPressedDispatcher().addCallback(this,new androidx.activity.OnBackPressedCallback(true){@Override public void handleOnBackPressed(){if(chrome!=null&&chrome.dismissControls())return;if(fullScreen)setFullscreen(false);else finish();}});
        setContentView(R.layout.activity_iptv);
        FontManager.apply(this, findViewById(android.R.id.content));

        source = findViewById(R.id.iptvSource);
        nowPlaying = findViewById(R.id.iptvNowPlaying);
        ListView channelList = findViewById(R.id.channelList);
        ListView playlistList = findViewById(R.id.playlistList);
        EditText search = findViewById(R.id.channelSearch);
        RatioPlayerView playerView = findViewById(R.id.iptvPlayer);

        channelAdapter = new ArrayAdapter<String>(this, R.layout.tv_list_row, new ArrayList<>()){
            @Override public android.view.View getView(int index,android.view.View recycled,android.view.ViewGroup parent){
                TextView row=(TextView)super.getView(index,recycled,parent);
                row.setTypeface(FontManager.vazirmatn(getContext()));
                if(visibleChannels.get(index)==active)row.setText("▶  "+getItem(index));
                return row;
            }
        };
        sourceAdapter = new ArrayAdapter<>(this, R.layout.tv_list_row, savedSources);
        channelList.setAdapter(channelAdapter);
        playlistList.setAdapter(sourceAdapter);
        loadSavedSources();

        player = new ExoPlayer.Builder(this,new androidx.media3.exoplayer.DefaultRenderersFactory(this).setEnableDecoderFallback(true))
            .setSeekBackIncrementMs(10000).setSeekForwardIncrementMs(10000).setLoadControl(new androidx.media3.exoplayer.DefaultLoadControl.Builder().setBufferDurationsMs(8000,25000,1000,2200).setTargetBufferBytes(32*1024*1024).setPrioritizeTimeOverSizeThresholds(false).build()).build();
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().setMaxVideoSize(Integer.MAX_VALUE,new AppSettings(this).preferredHeight()>0?new AppSettings(this).preferredHeight():Integer.MAX_VALUE).build());
        player.addListener(new androidx.media3.common.Player.Listener(){@Override public void onPlayerError(androidx.media3.common.PlaybackException e){Toast.makeText(IptvActivity.this,getString(R.string.playback_failed,e.getErrorCodeName()),Toast.LENGTH_LONG).show();}});
        player.setAudioAttributes(new androidx.media3.common.AudioAttributes.Builder().setUsage(androidx.media3.common.C.USAGE_MEDIA).setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MOVIE).build(),true);
        channelsPanel=findViewById(R.id.channelsPanel);
        chrome=new PlayerChrome(this,playerView,findViewById(R.id.iptvToolbar),findViewById(R.id.channelsPanel),new AppSettings(this).number("player_hide",3000));
        findViewById(R.id.iptvFullscreen).setOnClickListener(v->setFullscreen(!fullScreen));
        playerView.setKeepScreenOn(true);
        if(playerView.getSubtitleView()!=null)playerView.getSubtitleView().setStyle(new androidx.media3.ui.CaptionStyleCompat(android.graphics.Color.WHITE,0xA0000000,0,androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_OUTLINE,android.graphics.Color.BLACK,FontManager.vazirmatn(this)));
        playerView.setPlayer(player);
        AppSettings settings=new AppSettings(this);
        playerView.aspect(settings.number("player_aspect",0));
        int style=settings.number("subtitle_style",0);
        playerView.styleCaption(style==1?0xffffff00:0xffffffff,style==2?0:Math.round(settings.number("subtitle_opacity",70)*2.55f)<<24,
                settings.decimal("subtitle_size",.0533f),settings.decimal("subtitle_bottom",.08f));
        player.addListener(new androidx.media3.common.Player.Listener(){
            @Override public void onCues(androidx.media3.common.text.CueGroup group){playerView.render(group.cues);}
        });
        chrome.start();
        ((RatioPlayerView)playerView).aspect(new AppSettings(this).number("player_aspect",0));
        player.addListener(new androidx.media3.common.Player.Listener(){
            @Override public void onTimelineChanged(androidx.media3.common.Timeline timeline,int reason){chrome.updateQueue();}
        });

        findViewById(R.id.iptvLoadUrl).setOnClickListener(v -> loadUrl(source.getText().toString(), true));
        findViewById(R.id.iptvLoadFile).setOnClickListener(v -> launchFilePicker());
        findViewById(R.id.iptvBack).setOnClickListener(v -> {if(fullScreen)setFullscreen(false);else finish();});
        playlistList.setOnItemClickListener((p,v,pos,id) -> { source.setText(savedSources.get(pos)); if(savedSources.get(pos).startsWith("content://"))loadFile(Uri.parse(savedSources.get(pos)));else loadUrl(savedSources.get(pos), false); });
        playlistList.setOnItemLongClickListener((p,v,pos,id) -> { savedSources.remove(pos); saveSources(); sourceAdapter.notifyDataSetChanged(); return true; });
        channelList.setOnItemClickListener((p,v,pos,id) -> play(visibleChannels.get(pos)));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int st,int c,int a){}
            public void onTextChanged(CharSequence s,int st,int b,int c){ filterChannels(s.toString()); }
            public void afterTextChanged(Editable e){}
        });
    }

    private void launchFilePicker() {
        try { filePicker.launch(new String[]{"application/x-mpegURL","application/vnd.apple.mpegurl","audio/x-mpegurl","text/plain","*/*"}); }
        catch (ActivityNotFoundException | SecurityException e) { Toast.makeText(this, R.string.file_picker_unavailable, Toast.LENGTH_LONG).show(); }
    }

    private void loadSavedSources() {
        savedSources.clear();
        try {
            JSONArray a = new JSONArray(getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_SOURCES, "[]"));
            for (int i=0;i<a.length();i++) { String v=a.optString(i,""); if(!v.isBlank()) savedSources.add(v); }
        } catch (Exception ignored) {}
        sourceAdapter.notifyDataSetChanged();
    }

    private void rememberSource(String url) {
        savedSources.remove(url);
        savedSources.add(0,url);
        while(savedSources.size()>20) savedSources.remove(savedSources.size()-1);
        saveSources();
        sourceAdapter.notifyDataSetChanged();
    }

    private void saveSources() {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(KEY_SOURCES, new JSONArray(savedSources).toString()).apply();
    }

    private int beginLoad(){
        if(loadingCall!=null)loadingCall.cancel();
        if(loadingTask!=null)loadingTask.cancel(true);
        return ++loadGeneration;
    }
    private void loaded(Playlist result,int generation){
        runOnUiThread(()->{
            if(isDestroyed()||generation!=loadGeneration)return;
            allChannels=result.channels();
            manifest=result.hls()&&!allChannels.isEmpty()?allChannels.get(0):null;
            filterChannels(query);
            if(allChannels.isEmpty())Toast.makeText(this,R.string.no_channels,Toast.LENGTH_SHORT).show();
            else if(result.hls() && getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED))play(allChannels.get(0),true);
        });
    }
    private void loadError(Exception error,int generation){
        runOnUiThread(()->{if(!isDestroyed()&&generation==loadGeneration)Toast.makeText(this,getString(R.string.iptv_load_failed,safeMessage(error)),Toast.LENGTH_LONG).show();});
    }
    private void loadUrl(String value, boolean remember) {
        String url = value == null ? "" : value.trim();
        if (!(url.startsWith("https://") || url.startsWith("http://"))) { Toast.makeText(this, R.string.invalid_url, Toast.LENGTH_SHORT).show(); return; }
        if(remember) rememberSource(url);
        final int generation=beginLoad();
        final okhttp3.Call call;
        try{call=client.newCall(new Request.Builder().url(url).header("User-Agent",PlayerActivity.DEFAULT_USER_AGENT).build());}
        catch(IllegalArgumentException e){loadError(e,generation);return;}
        loadingCall=call;
        loadingTask=executor.submit(() -> {
            try(Response response=call.execute()){
                if(!response.isSuccessful()||response.body()==null)throw new java.io.IOException("HTTP "+response.code());
                loaded(parse(readLimited(response.body().charStream()),response.request().url().toString()),generation);
            }catch(Exception e){loadError(e,generation);}
        });
    }

    private void loadFile(Uri uri) {
        if (uri == null) return;
        try{getContentResolver().takePersistableUriPermission(uri,android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}
        rememberSource(uri.toString());final int generation=beginLoad();
        loadingTask=executor.submit(() -> {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(getContentResolver().openInputStream(uri),java.nio.charset.StandardCharsets.UTF_8))) {
                String text=readLimited(reader);
                loaded(parse(text,uri.toString()),generation);
            } catch (Exception e) { loadError(e,generation); }
        });
    }

    private Playlist parse(String text,String base) {
        List<Channel> channels=new ArrayList<>();
        if(java.util.regex.Pattern.compile("(?m)^[ \t]*#EXT-X-").matcher(text).find())return new Playlist(List.of(new Channel(getString(R.string.iptv_channel),base,"",Map.of())),true);
        if(!text.replace("\uFEFF","").stripLeading().startsWith("#EXTM3U"))return new Playlist(List.of(),false);
        String pendingName = null, pendingGroup = "";
        Map<String,String> pendingHeaders = new HashMap<>();
        for (String raw : text.split("\\r?\\n")) {
            if(Thread.currentThread().isInterrupted())break;
            String line = raw.trim();
            if (line.startsWith("#EXTINF")) {
                int comma=line.indexOf(','); pendingName=comma>=0?line.substring(comma+1).trim():getString(R.string.iptv_channel);
                pendingGroup=attribute(line,"group-title");
                String ua=attribute(line,"user-agent"), ref=attribute(line,"http-referrer");
                if(!ua.isBlank())pendingHeaders.put("User-Agent",ua); if(!ref.isBlank())pendingHeaders.put("Referer",ref);
            } else if(line.startsWith("#EXTVLCOPT:http-user-agent=")) pendingHeaders.put("User-Agent",line.substring(line.indexOf('=')+1).trim());
            else if(line.startsWith("#EXTVLCOPT:http-referrer=")||line.startsWith("#EXTVLCOPT:http-referer=")) pendingHeaders.put("Referer",line.substring(line.indexOf('=')+1).trim());
            else if(!line.isEmpty()&&!line.startsWith("#")) {
                ParsedUrl parsed=parsePipeHeaders(line);
                String resolved;try{resolved=java.net.URI.create(base).resolve(parsed.url()).toString();}catch(Exception e){pendingHeaders.clear();pendingName=null;pendingGroup="";continue;}
                if(!resolved.startsWith("https://")&&!resolved.startsWith("http://")){pendingHeaders.clear();pendingName=null;pendingGroup="";continue;}
                Map<String,String> headers=new HashMap<>(pendingHeaders); headers.putAll(parsed.headers());
                channels.add(new Channel(pendingName==null?parsed.url():pendingName,resolved,pendingGroup,headers));
                pendingName=null; pendingGroup=""; pendingHeaders=new HashMap<>();
                if(channels.size()>=50000)break;
            }
        }
        return new Playlist(channels,false);
    }

    private void filterChannels(String text){
        query=text;
        int version=++searchVersion;
        if(pendingSearch!=null)main.removeCallbacks(pendingSearch);
        if(searchTask!=null)searchTask.cancel(true);
        List<Channel> snapshot=allChannels;
        String term=text.trim().toLowerCase(Locale.ROOT);
        pendingSearch=()->searchTask=searchWorker.submit(()->{
            List<Channel> matches=new ArrayList<>();
            List<String> names=new ArrayList<>();
            for(Channel c:snapshot){
                if(Thread.currentThread().isInterrupted())return;
                if(term.isEmpty()||c.name().toLowerCase(Locale.ROOT).contains(term)||c.group().toLowerCase(Locale.ROOT).contains(term)){
                    matches.add(c);names.add((c.group().isBlank()?"":c.group()+" • ")+c.name());
                }
            }
            main.post(()->{
                if(isFinishing()||isDestroyed()||version!=searchVersion)return;
                visibleChannels.clear();visibleChannels.addAll(matches);
                channelAdapter.setNotifyOnChange(false);channelAdapter.clear();channelAdapter.addAll(names);channelAdapter.notifyDataSetChanged();
            });
        });
        main.postDelayed(pendingSearch,180);
    }

    private void play(Channel channel){play(channel,channel==manifest);}
    private Channel manifest,active;
    private void play(Channel channel,boolean hls) {
        Map<String,String> headers=new HashMap<>(channel.headers());
        String userAgent=headers.remove("User-Agent"); if(userAgent==null||userAgent.isBlank())userAgent=PlayerActivity.DEFAULT_USER_AGENT;
        DefaultDataSource.Factory dataSource=StreamingDataSource.create(this,channel.url(),userAgent,headers);
        DefaultMediaSourceFactory mediaSourceFactory=new DefaultMediaSourceFactory(dataSource);
        MediaItem.Builder item=new MediaItem.Builder().setUri(channel.url());
        String mime=hls?MimeTypes.APPLICATION_M3U8:mimeFor(channel.url()); if(!mime.isBlank())item.setMimeType(mime);
        player.setMediaSource(mediaSourceFactory.createMediaSource(item.build()));
        player.prepare(); player.play();
        active=channel;
        nowPlaying.setText(channel.name());
        channelAdapter.notifyDataSetChanged();
    }

    private record ParsedUrl(String url, Map<String,String> headers) {}
    private ParsedUrl parsePipeHeaders(String raw) {
        int pipe=raw.indexOf('|'); if(pipe<0)return new ParsedUrl(raw,Map.of());
        String url=raw.substring(0,pipe).trim(); Map<String,String> headers=new HashMap<>();
        for(String part:raw.substring(pipe+1).split("&")){int equals=part.indexOf('=');if(equals<=0)continue;String key=Uri.decode(part.substring(0,equals)).trim(),value=Uri.decode(part.substring(equals+1)).trim();if(key.equalsIgnoreCase("user-agent"))headers.put("User-Agent",value);else if(key.equalsIgnoreCase("referer")||key.equalsIgnoreCase("referrer"))headers.put("Referer",value);else if(key.equalsIgnoreCase("origin"))headers.put("Origin",value);else headers.put(key,value);} return new ParsedUrl(url,headers);
    }
    private String attribute(String line,String key){String marker=key+"=\"";int start=line.toLowerCase(Locale.ROOT).indexOf(marker.toLowerCase(Locale.ROOT));if(start<0)return"";start+=marker.length();int end=line.indexOf('"',start);return end>start?line.substring(start,end):"";}
    private String mimeFor(String url){String v=Uri.parse(url).getPath();v=v==null?"":v.toLowerCase(Locale.ROOT);if(v.endsWith(".m3u8"))return MimeTypes.APPLICATION_M3U8;if(v.endsWith(".mpd"))return MimeTypes.APPLICATION_MPD;if(v.endsWith(".ts"))return MimeTypes.VIDEO_MP2T;return"";}
    private String safeMessage(Exception e){return e.getMessage()==null||e.getMessage().isBlank()?e.getClass().getSimpleName():e.getMessage();}

    private String readLimited(java.io.Reader reader)throws java.io.IOException{
        StringBuilder text=new StringBuilder();char[] buf=new char[8192];int n;
        while((n=reader.read(buf))!=-1){if(text.length()+n>8_000_000)throw new java.io.IOException(getString(R.string.playlist_too_large));text.append(buf,0,n);}return text.toString();
    }
    private void setFullscreen(boolean enabled){
        fullScreen=enabled;
        int inset=enabled?0:(int)(14*getResources().getDisplayMetrics().density+.5f);
        findViewById(R.id.iptvRoot).setPadding(inset,inset,inset,inset);
        android.view.View body=findViewById(R.id.iptvBody);
        android.widget.FrameLayout.LayoutParams params=(android.widget.FrameLayout.LayoutParams)body.getLayoutParams();
        params.topMargin=enabled?0:(int)(50*getResources().getDisplayMetrics().density+.5f);
        body.setLayoutParams(params);
        findViewById(R.id.iptvSourceRow).setVisibility(enabled?android.view.View.GONE:android.view.View.VISIBLE);
        nowPlaying.setVisibility(enabled?android.view.View.GONE:android.view.View.VISIBLE);
        findViewById(R.id.iptvLoadFile).setVisibility(enabled?android.view.View.GONE:android.view.View.VISIBLE);
        chrome.setFullscreen(enabled);
    }
    @Override public boolean dispatchKeyEvent(android.view.KeyEvent e){
        int key=e.getKeyCode();
        if(key==android.view.KeyEvent.KEYCODE_CHANNEL_UP||key==android.view.KeyEvent.KEYCODE_CHANNEL_DOWN||
            key==android.view.KeyEvent.KEYCODE_MEDIA_NEXT||key==android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS){
            if(e.getAction()==android.view.KeyEvent.ACTION_DOWN&&e.getRepeatCount()==0&&!visibleChannels.isEmpty()){
                boolean forward=key==android.view.KeyEvent.KEYCODE_CHANNEL_UP||key==android.view.KeyEvent.KEYCODE_MEDIA_NEXT;
                int current=visibleChannels.indexOf(active);
                int next=current<0?0:Math.floorMod(current+(forward?1:-1),visibleChannels.size());
                play(visibleChannels.get(next));
                ((ListView)findViewById(R.id.channelList)).setSelection(next);
            }
            return true;
        }
        return chrome!=null&&chrome.key(e)||super.dispatchKeyEvent(e);}
    @Override public boolean dispatchGenericMotionEvent(android.view.MotionEvent e){if(chrome!=null)chrome.motion(e);return super.dispatchGenericMotionEvent(e);}
    @Override public boolean dispatchTouchEvent(android.view.MotionEvent e){if(chrome!=null)chrome.motion(e);return super.dispatchTouchEvent(e);}
    @Override public void onWindowFocusChanged(boolean has){super.onWindowFocusChanged(has);if(chrome!=null)chrome.suspend(!has);}

    @Override protected void onStop(){super.onStop();if(player!=null)player.pause();}
    @Override protected void onDestroy(){beginLoad();if(chrome!=null)chrome.close();main.removeCallbacksAndMessages(null);searchWorker.shutdownNow();executor.shutdownNow();if(player!=null)player.release();super.onDestroy();}
}
