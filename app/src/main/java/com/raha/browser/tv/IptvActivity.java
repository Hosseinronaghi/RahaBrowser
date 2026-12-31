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
    private record Channel(String name, String url, String group, String guideId,String logo, Map<String,String> headers) {}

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
    private String query="",group="";
    private int mode;
    private Channel last;
    private final List<String> favorites=new ArrayList<>(),recent=new ArrayList<>();
    private final Guide guide=new Guide();
    private final StationIcons icons=new StationIcons();
    private static String key(Channel c){
        return java.util.UUID.nameUUIDFromBytes(c.url().getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
    }
    private void readList(String name,List<String> items){
        try{
            JSONArray data=new JSONArray(getSharedPreferences(PREFS,0).getString(name,"[]"));
            for(int i=0;i<data.length();i++)items.add(data.getString(i));
        }catch(org.json.JSONException ignored){}
    }
    private void saveList(String name,List<String> items){
        getSharedPreferences(PREFS,0).edit().putString(name,new JSONArray(items).toString()).apply();
    }
    private void star(Channel c){
        if(c==null)return;
        String id=key(c);
        if(!favorites.remove(id))favorites.add(id);
        saveList("stars",favorites);updateStar();filterChannels(query);
    }
    private void updateStar(){
        android.widget.ImageButton b=findViewById(R.id.tvFav);
        b.setEnabled(active!=null);
        b.setImageResource(active!=null&&favorites.contains(key(active))?R.drawable.ic_star:R.drawable.ic_star_empty);
    }
    private record Playlist(List<Channel> channels,boolean hls,String guide) {}
    private boolean fullScreen;
    private PlaybackHealth health;
    private String digits="",replacing,submitted;
    private final Runnable tune=()->{
        if(digits.isEmpty())return;
        int n=Integer.parseInt(digits)-1;digits="";
        if(n>=0&&n<visibleChannels.size()){
            play(visibleChannels.get(n));
            ((ListView)findViewById(R.id.channelList)).setSelection(n);
        }else Toast.makeText(this,R.string.tv_empty,Toast.LENGTH_SHORT).show();
    };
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
                Channel station=visibleChannels.get(index);
                row.setActivated(station.equals(active));
                icons.bind(row,station.logo());
                row.setText((station.equals(active)?"▶  ":"")+(index+1)+"   "+(favorites.contains(key(station))?"★  ":"")+getItem(index));
                return row;
            }
        };
        sourceAdapter = new ArrayAdapter<String>(this,R.layout.tv_list_row,savedSources){
            @Override public android.view.View getView(int index,android.view.View recycled,android.view.ViewGroup parent){
                TextView row=(TextView)super.getView(index,recycled,parent);
                Uri uri=Uri.parse(getItem(index));
                row.setText("content".equals(uri.getScheme())?uri.getLastPathSegment():uri.getHost()+"  ·  "+(index+1));
                row.setTypeface(FontManager.vazirmatn(getContext()));
                return row;
            }
        };
        channelList.setAdapter(channelAdapter);
        playlistList.setAdapter(sourceAdapter);
        readList("stars",favorites);readList("recent",recent);
        loadSavedSources();updateStar();
        findViewById(R.id.tvMenu).setOnClickListener(v->menu());
        findViewById(R.id.tvFav).setOnClickListener(v->star(active));
        channelList.setOnItemLongClickListener((parent,v,index,id)->{star(visibleChannels.get(index));return true;});

        player = new ExoPlayer.Builder(this,new androidx.media3.exoplayer.DefaultRenderersFactory(this).setEnableDecoderFallback(true))
            .setSeekBackIncrementMs(10000).setSeekForwardIncrementMs(10000).setLoadControl(PlaybackHealth.buffers(this,true)).build();
        health=new PlaybackHealth(player);
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().setMaxVideoSize(Integer.MAX_VALUE,new AppSettings(this).preferredHeight()>0?new AppSettings(this).preferredHeight():Integer.MAX_VALUE).build());
        player.addListener(new androidx.media3.common.Player.Listener(){
            @Override public void onPlayerError(androidx.media3.common.PlaybackException e){
                if(isDestroyed()||isFinishing())return;
                if(health.recover(e))return;
                new TvDialog(IptvActivity.this).setMessage(getString(R.string.playback_failed,e.getErrorCodeName()))
                    .setPositiveButton(R.string.retry_play,(d,i)->{player.prepare();player.play();})
                    .setNegativeButton(android.R.string.cancel,null).show();
            }
        });
        player.setAudioAttributes(new androidx.media3.common.AudioAttributes.Builder().setUsage(androidx.media3.common.C.USAGE_MEDIA).setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MOVIE).build(),true);
        channelsPanel=findViewById(R.id.channelsPanel);
        chrome=new PlayerChrome(this,playerView,findViewById(R.id.iptvToolbar),findViewById(R.id.channelsPanel),new AppSettings(this).number("player_hide",3000));
        findViewById(R.id.iptvFullscreen).setOnClickListener(v->setFullscreen(!fullScreen));
        playerView.setKeepScreenOn(false);
        if(playerView.getSubtitleView()!=null)playerView.getSubtitleView().setStyle(new androidx.media3.ui.CaptionStyleCompat(android.graphics.Color.WHITE,0xA0000000,0,androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_OUTLINE,android.graphics.Color.BLACK,FontManager.vazirmatn(this)));
        playerView.setPlayer(player);
        AppSettings settings=new AppSettings(this);
        playerView.aspect(settings.number("player_aspect",0));
        int style=settings.number("subtitle_style",0);
        playerView.styleCaption(style==1?0xffffff00:0xffffffff,style==2?0:Math.round(settings.number("subtitle_opacity",60)*2.55f)<<24,
                settings.decimal("subtitle_size",.0533f),settings.decimal("subtitle_bottom",.08f));
        player.addListener(new androidx.media3.common.Player.Listener(){
            @Override public void onIsPlayingChanged(boolean playing){playerView.setKeepScreenOn(playing);}
            @Override public void onCues(androidx.media3.common.text.CueGroup group){playerView.render(group.cues);}
        });
        chrome.start();
        player.addListener(new androidx.media3.common.Player.Listener(){
            @Override public void onTimelineChanged(androidx.media3.common.Timeline timeline,int reason){chrome.updateQueue();}
        });

        findViewById(R.id.iptvLoadUrl).setOnClickListener(v -> loadUrl(source.getText().toString(), true));
        findViewById(R.id.iptvLoadFile).setOnClickListener(v -> launchFilePicker());
        findViewById(R.id.iptvBack).setOnClickListener(v -> {if(fullScreen)setFullscreen(false);else finish();});
        playlistList.setOnItemClickListener((p,v,pos,id) -> { source.setText(savedSources.get(pos)); if(savedSources.get(pos).startsWith("content://"))loadFile(Uri.parse(savedSources.get(pos)));else loadUrl(savedSources.get(pos), false); });
        playlistList.setOnItemLongClickListener((p,v,pos,id) -> { manageSource(savedSources.get(pos)); return true; });
        channelList.setOnItemClickListener((p,v,pos,id) -> play(visibleChannels.get(pos)));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int st,int c,int a){}
            public void onTextChanged(CharSequence s,int st,int b,int c){ filterChannels(s.toString()); }
            public void afterTextChanged(Editable e){}
        });
    }

    private void choose(int[] ids,java.util.function.IntConsumer onPick){
        String[] names=new String[ids.length];
        for(int i=0;i<ids.length;i++)names[i]=getString(ids[i]);
        new TvDialog(this).setItems(names,(d,i)->onPick.accept(ids[i])).show();
    }
    private void manageSource(String url){
        boolean file=url.startsWith("content://");
        choose(file?new int[]{R.string.tv_refresh,R.string.tv_delete}:new int[]{R.string.tv_refresh,R.string.tv_edit,R.string.tv_delete},id->{
            if(id==R.string.tv_refresh){
                if(file)loadFile(Uri.parse(url));else loadUrl(url,false);
            }else if(id==R.string.tv_delete){
                if(url.equals(submitted)||url.equals(replacing))beginLoad();savedSources.remove(url);saveSources();sourceAdapter.notifyDataSetChanged();
                if(source.getText().toString().equals(url))source.setText("");
            }else{
                EditText edit=new EditText(this);edit.setSingleLine();edit.setText(url);
                new TvDialog(this).setTitle(id).setView(edit).setNegativeButton(android.R.string.cancel,null)
                    .setPositiveButton(android.R.string.ok,(d,i)->{
                        String next=edit.getText().toString().trim();
                        if(okhttp3.HttpUrl.parse(next)==null){Toast.makeText(this,R.string.invalid_url,Toast.LENGTH_SHORT).show();return;}
                        source.setText(next);loadUrl(next,true);replacing=url;
                    }).show();
            }
        });
    }
    private void menu(){
        choose(new int[]{R.string.tv_all,R.string.tv_saved,R.string.tv_recent,R.string.tv_group,R.string.tv_last,
            R.string.tv_guide,R.string.tv_link,R.string.tv_xtream},id->{
            if(id==R.string.tv_last){if(last!=null)play(last);else Toast.makeText(this,R.string.tv_empty,Toast.LENGTH_SHORT).show();return;}
            if(id==R.string.tv_xtream){xtream();return;}
            if(id==R.string.tv_link){
                EditText url=new EditText(this);url.setSingleLine();url.setHint(R.string.tv_link);
                url.setText(guideUrl);
                new TvDialog(this).setTitle(id).setView(url).setNegativeButton(android.R.string.cancel,null)
                    .setPositiveButton(android.R.string.ok,(d,i)->{guideUrl=url.getText().toString().trim();programme();}).show();
                return;
            }
            if(id==R.string.tv_guide){programme();return;}
            if(id==R.string.tv_group){
                java.util.TreeSet<String> groups=new java.util.TreeSet<>();
                for(Channel c:allChannels)if(!c.group().isBlank())groups.add(c.group());
                if(groups.isEmpty()){Toast.makeText(this,R.string.tv_empty,Toast.LENGTH_SHORT).show();return;}
                String[] labels=groups.toArray(new String[0]);
                new TvDialog(this).setTitle(id).setItems(labels,(d,i)->{group=labels[i];mode=3;filterChannels(query);}).show();
                return;
            }
            mode=id==R.string.tv_all?0:id==R.string.tv_saved?1:2;
            filterChannels(query);
        });
    }
    private String guideUrl="";
    private void programme(){
        Channel station=active;
        if(station==null||station.guideId().isBlank()||!guideUrl.startsWith("https://")){
            Toast.makeText(this,R.string.tv_guide_empty,Toast.LENGTH_LONG).show();return;
        }
        guide.read(guideUrl,station.guideId(),result->runOnUiThread(()->{
            if(!isFinishing()&&!isDestroyed()&&station==active&&getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))
                new TvDialog(this).setTitle(station.name()).setMessage(result.isBlank()?getString(R.string.tv_guide_empty):result)
                    .setPositiveButton(android.R.string.ok,null).show();
        }));
    }
    private void xtream(){
        android.widget.LinearLayout fields=new android.widget.LinearLayout(this);
        fields.setOrientation(android.widget.LinearLayout.VERTICAL);
        EditText server=new EditText(this),login=new EditText(this),pass=new EditText(this);
        server.setHint(R.string.tv_server);login.setHint(R.string.tv_user);pass.setHint(R.string.tv_pass);
        pass.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        for(EditText f:new EditText[]{server,login,pass}){f.setSingleLine();fields.addView(f);}
        new TvDialog(this).setTitle(R.string.tv_xtream).setView(fields).setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(android.R.string.ok,(d,i)->{
                okhttp3.HttpUrl base=okhttp3.HttpUrl.parse(server.getText().toString().trim());
                if(base==null||!base.isHttps()||login.length()==0||pass.length()==0){
                    Toast.makeText(this,R.string.invalid_url,Toast.LENGTH_SHORT).show();return;
                }
                loadUrl(base.newBuilder().encodedPath("/get.php").query(null)
                    .addQueryParameter("username",login.getText().toString())
                    .addQueryParameter("password",pass.getText().toString())
                    .addQueryParameter("type","m3u_plus").addQueryParameter("output","ts").build().toString(),false);
            }).show();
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
        submitted=null;replacing=null;digits="";main.removeCallbacks(tune);return ++loadGeneration;
    }
    private void loaded(Playlist result,int generation){
        runOnUiThread(()->{
            if(isFinishing()||isDestroyed()||generation!=loadGeneration)return;
            if(result.channels().isEmpty()){Toast.makeText(this,R.string.no_channels,Toast.LENGTH_SHORT).show();return;}
            if(submitted!=null){
                if(replacing!=null)savedSources.remove(replacing);
                rememberSource(submitted);
            }
            ((EditText)findViewById(R.id.channelSearch)).setText("");
            guideUrl=result.guide();allChannels=result.channels();mode=0;group="";visibleChannels.clear();channelAdapter.clear();
            manifest=result.hls()&&!allChannels.isEmpty()?allChannels.get(0):null;
            filterChannels(query);
            if(result.hls() && getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED))play(allChannels.get(0),true);
        });
    }
    private void loadError(Exception error,int generation){
        runOnUiThread(()->{if(!isDestroyed()&&generation==loadGeneration)Toast.makeText(this,getString(R.string.iptv_load_failed,safeMessage(error)),Toast.LENGTH_LONG).show();});
    }
    private void loadUrl(String value, boolean remember) {
        String url = value == null ? "" : value.trim();
        if (!(url.startsWith("https://") || url.startsWith("http://"))) { Toast.makeText(this, R.string.invalid_url, Toast.LENGTH_SHORT).show(); return; }
        final int generation=beginLoad();if(remember)submitted=url;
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
        final int generation=beginLoad();submitted=uri.toString();
        loadingTask=executor.submit(() -> {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(getContentResolver().openInputStream(uri),java.nio.charset.StandardCharsets.UTF_8))) {
                String text=readLimited(reader);
                loaded(parse(text,uri.toString()),generation);
            } catch (Exception e) { loadError(e,generation); }
        });
    }

    private Playlist parse(String text,String base) {
        List<Channel> channels=new ArrayList<>();
        if(java.util.regex.Pattern.compile("(?m)^[ \t]*#EXT-X-").matcher(text).find())return new Playlist(List.of(new Channel(getString(R.string.iptv_channel),base,"","","",Map.of())),true,"");
        if(!text.replace("\uFEFF","").stripLeading().startsWith("#EXTM3U"))return new Playlist(List.of(),false,"");
        String pendingName = null, pendingGroup = "", guideId="", logo="";
        Map<String,String> pendingHeaders = new HashMap<>();
        for (String raw : text.split("\\r?\\n")) {
            if(Thread.currentThread().isInterrupted())break;
            String line = raw.trim();
            if (line.startsWith("#EXTINF")) {
                pendingHeaders.clear();int comma=ChannelText.separator(line); pendingName=comma>=0?line.substring(comma+1).trim():getString(R.string.iptv_channel);
                pendingGroup=attribute(line,"group-title");guideId=attribute(line,"tvg-id");logo=attribute(line,"tvg-logo");
                String ua=attribute(line,"user-agent"), ref=attribute(line,"http-referrer");
                if(!ua.isBlank())pendingHeaders.put("User-Agent",ua); if(!ref.isBlank())pendingHeaders.put("Referer",ref);
            } else if(line.startsWith("#EXTGRP:"))pendingGroup=line.substring(8).trim();
            else if(line.startsWith("#EXTVLCOPT:http-origin="))pendingHeaders.put("Origin",line.substring(line.indexOf('=')+1).trim());
            else if(line.startsWith("#EXTVLCOPT:http-user-agent=")) pendingHeaders.put("User-Agent",line.substring(line.indexOf('=')+1).trim());
            else if(line.startsWith("#EXTVLCOPT:http-referrer=")||line.startsWith("#EXTVLCOPT:http-referer=")) pendingHeaders.put("Referer",line.substring(line.indexOf('=')+1).trim());
            else if(!line.isEmpty()&&!line.startsWith("#")) {
                ParsedUrl parsed=parsePipeHeaders(line);
                String resolved;try{resolved=java.net.URI.create(base).resolve(parsed.url()).toString();}catch(Exception e){pendingHeaders.clear();pendingName=null;pendingGroup="";continue;}
                if(!resolved.startsWith("https://")&&!resolved.startsWith("http://")){pendingHeaders.clear();pendingName=null;pendingGroup="";continue;}
                Map<String,String> headers=new HashMap<>(pendingHeaders); headers.putAll(parsed.headers());
                channels.add(new Channel(pendingName==null||pendingName.isBlank()?getString(R.string.iptv_channel)+" "+(channels.size()+1):pendingName,resolved,pendingGroup,guideId,logo,headers));
                pendingName=null; pendingGroup="";guideId="";logo=""; pendingHeaders=new HashMap<>();
                if(channels.size()>=50000)break;
            }
        }
        String header=text.substring(0,Math.min(text.length(),4096)).split("\n",2)[0];
        String guide=attribute(header,"url-tvg");
        if(guide.isBlank())guide=attribute(header,"x-tvg-url");
        return new Playlist(channels,false,guide.startsWith("https://")?guide:"");
    }

    private void filterChannels(String text){
        digits="";main.removeCallbacks(tune);
        query=text;
        int version=++searchVersion;
        if(pendingSearch!=null)main.removeCallbacks(pendingSearch);
        if(searchTask!=null)searchTask.cancel(true);
        List<Channel> snapshot=allChannels;
        int filter=mode;
        String category=group;
        var stars=new java.util.HashSet<>(favorites);
        var history=new ArrayList<>(recent);
        String term=ChannelText.fold(text);
        pendingSearch=()->searchTask=searchWorker.submit(()->{
            List<Channel> matches=new ArrayList<>();
            List<String> names=new ArrayList<>();
            for(Channel c:snapshot){
                if(Thread.currentThread().isInterrupted())return;
                if(filter==1&&!stars.contains(key(c))||filter==2&&!history.contains(key(c))||filter==3&&!category.equals(c.group()))continue;
                if(term.isEmpty()||ChannelText.fold(c.name()).contains(term)||ChannelText.fold(c.group()).contains(term)){
                    matches.add(c);names.add((c.group().isBlank()?"":c.group()+" • ")+c.name());
                }
            }
            if(filter==2){
                matches.sort(java.util.Comparator.comparingInt(c->history.indexOf(key(c))));
                names.clear();for(Channel c:matches)names.add(c.name());
            }
            main.post(()->{
                if(isFinishing()||isDestroyed()||version!=searchVersion)return;
                ((EditText)findViewById(R.id.channelSearch)).setHint(matches.isEmpty()?getString(R.string.tv_empty):getString(mode==1?R.string.tv_saved:mode==2?R.string.tv_recent:R.string.search_channels)+" · "+matches.size());
                visibleChannels.clear();visibleChannels.addAll(matches);
                channelAdapter.setNotifyOnChange(false);channelAdapter.clear();channelAdapter.addAll(names);channelAdapter.notifyDataSetChanged();
            });
        });
        main.postDelayed(pendingSearch,180);
    }

    private void play(Channel channel){play(channel,channel==manifest);}
    private Channel manifest,active;
    private void play(Channel channel,boolean hls) {
        try{startChannel(channel,hls);}catch(IllegalArgumentException ex){
            Toast.makeText(this,R.string.invalid_url,Toast.LENGTH_SHORT).show();
        }
    }
    private void startChannel(Channel channel,boolean hls){
        Map<String,String> headers=new HashMap<>(channel.headers());
        String userAgent=headers.remove("User-Agent"); if(userAgent==null||userAgent.isBlank())userAgent=PlayerActivity.DEFAULT_USER_AGENT;
        DefaultDataSource.Factory dataSource=StreamingDataSource.create(this,channel.url(),userAgent,headers);
        DefaultMediaSourceFactory mediaSourceFactory=new DefaultMediaSourceFactory(dataSource);
        MediaItem.Builder item=new MediaItem.Builder().setUri(channel.url());
        String mime=hls?MimeTypes.APPLICATION_M3U8:mimeFor(channel.url()); if(!mime.isBlank())item.setMimeType(mime);
        health.cancel();player.setMediaSource(mediaSourceFactory.createMediaSource(item.build()));
        player.prepare(); player.play();
        if(!channel.equals(active))last=active;
        active=channel;
        String id=key(channel);recent.remove(id);recent.add(0,id);
        if(recent.size()>20)recent.remove(20);
        saveList("recent",recent);updateStar();
        nowPlaying.setText(channel.name());
        channelAdapter.notifyDataSetChanged();
        if(mode==2)filterChannels(query);
    }

    private record ParsedUrl(String url, Map<String,String> headers) {}
    private ParsedUrl parsePipeHeaders(String raw) {
        int pipe=raw.indexOf('|'); if(pipe<0)return new ParsedUrl(raw,Map.of());
        String url=raw.substring(0,pipe).trim(); Map<String,String> headers=new HashMap<>();
        for(String part:raw.substring(pipe+1).split("&")){int equals=part.indexOf('=');if(equals<=0)continue;String key=Uri.decode(part.substring(0,equals)).trim(),value=Uri.decode(part.substring(equals+1)).trim();if(key.equalsIgnoreCase("user-agent"))headers.put("User-Agent",value);else if(key.equalsIgnoreCase("referer")||key.equalsIgnoreCase("referrer"))headers.put("Referer",value);else if(key.equalsIgnoreCase("origin"))headers.put("Origin",value);} return new ParsedUrl(url,headers);
    }
    private String attribute(String line,String key){String marker=key+"=\"";int start=line.toLowerCase(Locale.ROOT).indexOf(marker.toLowerCase(Locale.ROOT));if(start<0)return"";start+=marker.length();int end=line.indexOf('"',start);return end>start?line.substring(start,end):"";}
    private String mimeFor(String url){String v=Uri.parse(url).getPath();v=v==null?"":v.toLowerCase(Locale.ROOT);if(v.endsWith(".m3u8"))return MimeTypes.APPLICATION_M3U8;if(v.endsWith(".mpd"))return MimeTypes.APPLICATION_MPD;if(v.endsWith(".ts"))return MimeTypes.VIDEO_MP2T;return"";}
    private String safeMessage(Exception e){return e.getMessage()!=null&&e.getMessage().matches("HTTP [0-9]{3}")?e.getMessage():e.getClass().getSimpleName();}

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
        if(key>=android.view.KeyEvent.KEYCODE_0&&key<=android.view.KeyEvent.KEYCODE_9
              &&!(getCurrentFocus() instanceof EditText)&&!visibleChannels.isEmpty()){
            if(e.getAction()==0&&e.getRepeatCount()==0){
                if(digits.length()==5)digits="";
                digits+=key-android.view.KeyEvent.KEYCODE_0;
                main.removeCallbacks(tune);main.postDelayed(tune,900);
                Toast.makeText(this,digits,Toast.LENGTH_SHORT).show();
            }
            return true;
        }
        if(key==android.view.KeyEvent.KEYCODE_LAST_CHANNEL){
            if(e.getAction()==0&&e.getRepeatCount()==0&&last!=null)play(last);
            return true;
        }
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

    @Override protected void onStop(){super.onStop();if(player!=null){health.cancel();player.pause();}main.removeCallbacks(tune);digits="";}
    @Override protected void onDestroy(){beginLoad();if(health!=null)health.release();guide.close();icons.close();if(chrome!=null)chrome.close();main.removeCallbacksAndMessages(null);searchWorker.shutdownNow();executor.shutdownNow();if(player!=null)player.release();super.onDestroy();}
}
