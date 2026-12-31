package com.raha.browser.tv;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.speech.RecognizerIntent;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;

public class MainActivity extends AppCompatActivity {
    public static final String HOME_URL = "https://appassets.androidplatform.net/assets/home/index.html";
    private static final String FRIENDLY_HOME = "raha://home";
    private static final int MAX_TABS = 5;
    private String MOBILE_UA = "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36 RahaTVBrowser/0.7";
    private String DESKTOP_UA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36 RahaTVBrowser/0.7";

    private final List<BrowserTab> tabs = new ArrayList<>();
    private final AtomicLong tabIds = new AtomicLong(1);
    private int currentTabIndex = -1;
    private FrameLayout webContainer;
    private EditText addressBar;
    private ProgressBar progressBar;
    private CursorOverlayView cursor;
    private BrowserStore store;
    private AppSettings settings;
    private String detectedMediaUrl;
    private androidx.webkit.WebViewAssetLoader assets;
    private final java.util.Map<WebView,String> privateProfiles = new java.util.IdentityHashMap<>();
    private PhoneLink link;
    private boolean locked;
    private boolean immersive;
    private void immersive(boolean enabled){
        immersive=enabled;
        findViewById(R.id.toolbar).setVisibility(enabled||atHome()?View.GONE:View.VISIBLE);
        closeTools();
        progressBar.setVisibility(View.GONE);
        var controller=androidx.core.view.WindowCompat.getInsetsController(getWindow(),webContainer);
        if(enabled)controller.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars());
        else controller.show(androidx.core.view.WindowInsetsCompat.Type.systemBars());
        if(currentWeb()!=null)currentWeb().requestFocus();
    }
    private View fullscreenView;
    private WebChromeClient.CustomViewCallback fullscreenCallback;
    private String uiSignature;


    private final ActivityResultLauncher<Intent> voiceLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() != RESULT_OK || result.getData() == null) return;
                ArrayList<String> values = result.getData().getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                if (values == null || values.isEmpty()) return;
                handleVoice(values.get(0));
            });

    @Override protected void onCreate(Bundle savedInstanceState) {
        settings = new AppSettings(this);
        applySavedLocale();
        applySavedTheme();
        super.onCreate(savedInstanceState);
        getOnBackPressedDispatcher().addCallback(this,new androidx.activity.OnBackPressedCallback(true){@Override public void handleOnBackPressed(){goBack();}});
        assets = new androidx.webkit.WebViewAssetLoader.Builder().addPathHandler("/assets/", new androidx.webkit.WebViewAssetLoader.AssetsPathHandler(this)).build();
        String defaultAgent=WebSettings.getDefaultUserAgent(this);
        java.util.regex.Matcher chrome=java.util.regex.Pattern.compile("Chrome/[0-9.]+").matcher(defaultAgent);
        String engine=chrome.find()?chrome.group():"Chrome/124.0";
        MOBILE_UA="Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) "+engine+" Mobile Safari/537.36";
        DESKTOP_UA="Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) "+engine+" Safari/537.36";
        uiSignature = settings.language()+settings.direction()+settings.theme();
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED);
        setContentView(R.layout.activity_main);
        store = new BrowserStore(this);
        if(WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)){
            androidx.webkit.ProfileStore profiles=androidx.webkit.ProfileStore.getInstance();
            for(String name:profiles.getAllProfileNames())if(name.startsWith("private_"))try{profiles.deleteProfile(name);}catch(RuntimeException ignored){}
        }
        webContainer = findViewById(R.id.webContainer);
        addressBar = findViewById(R.id.addressBar);
        progressBar = findViewById(R.id.progressBar);
        cursor = findViewById(R.id.cursorOverlay);
        cursor.setVisibility(View.GONE);
        cursor.setSpeed(settings.pointerSpeed());
        FontManager.apply(this, findViewById(android.R.id.content));
        applyDirection(findViewById(R.id.root));
        bindToolbar();
        updateToolbarModes();
        String initial = getIntent() != null && getIntent().getData() != null ? getIntent().getDataString() : HOME_URL;
        recreating=savedInstanceState!=null;
        Runnable start=()->{
            locked=false;
            if(!restoreTabs())createTab(false,HOME_URL);
            if(savedInstanceState==null&&safeNavigation(initial)&&!isHome(initial))loadInput(initial);
        };
        FamilyLock gate=new FamilyLock(this);
        if(gate.enabled()){locked=true;gate.prompt(false,start,this::finish);}
        else start.run();
    }

    private void applySavedTheme() {
        int mode = switch (settings.theme()) {
            case "light" -> AppCompatDelegate.MODE_NIGHT_NO;
            case "system" -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
            default -> AppCompatDelegate.MODE_NIGHT_YES;
        };
        AppCompatDelegate.setDefaultNightMode(mode);
    }
    private void applySavedLocale() {
        String lang = settings.language();
        AppCompatDelegate.setApplicationLocales(("fa".equals(lang)||"en".equals(lang)) ? LocaleListCompat.forLanguageTags(lang) : LocaleListCompat.getEmptyLocaleList());
    }
    private void applyDirection(View root) {
        String d=settings.direction(); int dir=View.LAYOUT_DIRECTION_LOCALE;
        if("rtl".equals(d))dir=View.LAYOUT_DIRECTION_RTL; else if("ltr".equals(d))dir=View.LAYOUT_DIRECTION_LTR;
        root.setLayoutDirection(dir); addressBar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR); addressBar.setTextDirection(View.TEXT_DIRECTION_LTR);
    }

    private void tool(int id,View.OnClickListener action){
        findViewById(id).setOnClickListener(v->{closeTools();action.onClick(v);});
    }
    private void bindToolbar() {
        bindTools();
        findViewById(R.id.backButton).setOnClickListener(v->goBack());
        tool(R.id.forwardButton,v->{WebView w=currentWeb();if(w!=null&&w.canGoForward())w.goForward();});
        findViewById(R.id.homeButton).setOnClickListener(v->showHome());
        tool(R.id.reloadButton,v->{WebView w=currentWeb();if(w!=null)w.reload();});
        findViewById(R.id.favoriteButton).setOnClickListener(v->toggleFavorite());
        tool(R.id.desktopButton,v->setDesktop(!desktopNow()));
        tool(R.id.themeButton,v->toggleTheme());
        tool(R.id.voiceButton,v->startVoice());
        tool(R.id.pairPhone,v->{
            if(link!=null&&link.connected()){link.close();v.setActivated(false);return;}
            if(link!=null)link.close();
            link=new PhoneLink(this,this::loadInput,this::goBack,()->{
                WebView w=currentWeb();
                if(w!=null)w.evaluateJavascript("document.querySelectorAll('video,audio').forEach(v=>v.paused?v.play():v.pause())",null);
            });
            link.open();
        });
        tool(R.id.immersive,v->immersive(true));
        tool(R.id.playerButton,v->openDetectedMedia());
        findViewById(R.id.tabsButton).setOnClickListener(v->showTabsDialog());
        tool(R.id.privateButton,v->togglePrivateMode());
        tool(R.id.iptvButton,v->startActivity(new Intent(this,IptvActivity.class)));
        tool(R.id.filesButton,v->startActivity(new Intent(this,LocalMediaActivity.class)));
        tool(R.id.settingsButton,v->startActivity(new Intent(this,SettingsActivity.class)));
        tool(R.id.closeButton,v->closeCurrentTab());
        addressBar.setOnLongClickListener(v->{AddressKeyboard.show(this,addressBar.getText().toString(),this::loadInput);return true;});
        tool(R.id.keyboardButton,v->AddressKeyboard.show(this,atHome()?"":addressBar.getText().toString(),this::loadInput));
        findViewById(R.id.moreButton).setOnClickListener(v->toggleSecondaryToolbar());
        addressBar.setOnFocusChangeListener((v,has)->{if(has)addressBar.selectAll();});
        addressBar.setOnEditorActionListener((v,id,e)->{if(id==EditorInfo.IME_ACTION_GO||id==EditorInfo.IME_ACTION_SEARCH||(e!=null&&e.getAction()==KeyEvent.ACTION_DOWN&&e.getKeyCode()==KeyEvent.KEYCODE_ENTER)){loadInput(addressBar.getText().toString());return true;}return false;});
    }

    private void createTab(boolean privateMode,String url){
        if(tabs.size()>=MAX_TABS){Toast.makeText(this,R.string.max_tabs,Toast.LENGTH_SHORT).show();return;}
        WebView web=new WebView(this); configureWebView(web,privateMode); BrowserTab tab=new BrowserTab(tabIds.getAndIncrement(),web,privateMode); tabs.add(tab); switchToTab(tabs.size()-1); web.loadUrl(url==null?HOME_URL:url);
    }

    private void configureWebView(WebView web,boolean privateMode){
        if(privateMode) {
            String profile = "private_" + java.util.UUID.randomUUID();
            WebViewCompat.setProfile(web, profile);
            privateProfiles.put(web, profile);
        }
        web.setBackgroundColor(Color.TRANSPARENT); web.setFocusable(true); web.setFocusableInTouchMode(true);
        web.setOnTouchListener((v,event)->{ if ((event.getSource() & InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE || event.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE) cursor.setVisibility(View.GONE); return false; });
        WebSettings ws=web.getSettings(); ws.setJavaScriptEnabled(true); ws.setDomStorageEnabled(true); ws.setDatabaseEnabled(true); ws.setMediaPlaybackRequiresUserGesture(false); ws.setAllowFileAccess(false); ws.setAllowContentAccess(false); ws.setAllowFileAccessFromFileURLs(false); ws.setAllowUniversalAccessFromFileURLs(false); ws.setBuiltInZoomControls(true); ws.setDisplayZoomControls(false); ws.setSupportMultipleWindows(true); ws.setJavaScriptCanOpenWindowsAutomatically(false); ws.setUseWideViewPort(true); ws.setLoadWithOverviewMode(true); ws.setTextZoom(settings.desktop()?90:100); ws.setUserAgentString(settings.desktop()?DESKTOP_UA:MOBILE_UA); ws.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW); ws.setCacheMode(privateMode?WebSettings.LOAD_NO_CACHE:WebSettings.LOAD_DEFAULT); ws.setSaveFormData(!privateMode);
        cookieManager(web).setAcceptCookie(true); cookieManager(web).setAcceptThirdPartyCookies(web,!privateMode);
        if(WebViewFeature.isFeatureSupported(WebViewFeature.START_SAFE_BROWSING)) WebViewCompat.startSafeBrowsing(this,null);
        web.addJavascriptInterface(new VideoBridge(()->runOnUiThread(()->{if(web==currentWeb()&&!isDestroyed()&&web.hasFocus()&&!atHome()){if(videoHidden)showWebBar();videoIdle();}}),url->runOnUiThread(()->{BrowserTab t=findTab(web);if(t!=null&&isPlayableUrl(url)){t.mediaUrl=url;if(t==currentTab())detectedMediaUrl=url;}})),"RahaVideo");
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(web,"RahaHome",java.util.Set.of("https://appassets.androidplatform.net"),
                (view,message,origin,mainFrame,reply)-> {
                    if(!mainFrame || !isHome(view.getUrl()) || view!=currentWeb()) return;
                    try { JSONObject data=new JSONObject(message.getData()); handleHomeAction(data.optString("action"),data.optString("value")); }
                    catch(Exception ignored) {}
                });
        }
        web.setWebChromeClient(new WebChromeClient(){
            @Override public void onShowCustomView(View view, CustomViewCallback callback) {
                if(web!=currentWeb()||fullscreenView!=null){callback.onCustomViewHidden();return;}
                fullscreenView=view; fullscreenCallback=callback;
                view.setBackgroundColor(android.graphics.Color.BLACK);
                androidx.core.view.WindowCompat.getInsetsController(getWindow(),view).hide(androidx.core.view.WindowInsetsCompat.Type.systemBars()); cursor.setVisibility(View.GONE);
                ((FrameLayout)findViewById(R.id.root)).addView(view,new FrameLayout.LayoutParams(-1,-1));
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            }
            @Override public void onHideCustomView(){hideFullscreen();}
            @Override public void onProgressChanged(WebView view,int p){if(view!=currentWeb())return;progressBar.setProgress(p);progressBar.setVisibility(p>=100||immersive?View.GONE:View.VISIBLE);}
            @Override public boolean onCreateWindow(WebView view,boolean dialog,boolean gesture,android.os.Message resultMsg){if(view!=currentWeb()||!gesture||tabs.size()>=MAX_TABS)return false;WebView popup=new WebView(MainActivity.this);configureWebView(popup,privateMode);BrowserTab t=new BrowserTab(tabIds.getAndIncrement(),popup,privateMode);tabs.add(t);((WebView.WebViewTransport)resultMsg.obj).setWebView(popup);resultMsg.sendToTarget();switchToTab(tabs.size()-1);return true;}
        });
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest req){String u=req.getUrl().toString();
                if(view==currentWeb() && isHome(view.getUrl()) && req.isForMainFrame() && "raha".equals(req.getUrl().getScheme())) {
                    handleHomeAction(req.getUrl().getHost(),req.getUrl().getQueryParameter("value"));return true;
                }
                if(req.isForMainFrame()&&req.hasGesture()&&isPlayableUrl(u)&&view==currentWeb()){detectedMediaUrl=u;openPlayer(u,view.getUrl());return true;}
                if(req.isForMainFrame()&&req.hasGesture()&&"GET".equals(req.getMethod())&&safeNavigation(u)){
                    prepareMode(view,u);
                }
                return !safeNavigation(u);}
            @Override public void onPageStarted(WebView view,String url,android.graphics.Bitmap icon){
                BrowserTab tab=findTab(view);
                if(view==currentWeb()){
                    videoHidden=false;
                    if(isHome(url)&&immersive)immersive(false);
                    findViewById(R.id.toolbar).setVisibility(isHome(url)||immersive?View.GONE:View.VISIBLE);
                    if(!addressBar.hasFocus())addressBar.setText(isHome(url)?FRIENDLY_HOME:url);
                }
                if(tab!=null){tab.mediaUrl=null;if(tab==currentTab())detectedMediaUrl=null;}
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView view,WebResourceRequest req){WebResourceResponse local=assets.shouldInterceptRequest(req.getUrl());if(local!=null)return local;
                String u=req.getUrl().toString();if(isPlayableUrl(u)&&!req.getUrl().getPath().toLowerCase(Locale.ROOT).matches(".*[.](ts|m2ts|aac)$"))runOnUiThread(()->{BrowserTab t=findTab(view);if(t!=null){t.mediaUrl=u;if(t==currentTab())detectedMediaUrl=u;}});return null;}
            @Override public void onPageFinished(WebView view,String url){BrowserTab t=findTab(view);if(t==null||!safeNavigation(url)||!url.equals(view.getUrl()))return;t.url=url;t.title=isHome(url)?getString(R.string.home_title):(view.getTitle()==null||view.getTitle().isBlank()?shortUrl(url):view.getTitle());if(t==currentTab()){adjustWebBounds(view,url);updateToolbarModes();if(!addressBar.hasFocus())addressBar.setText(isHome(url)?FRIENDLY_HOME:url);updateFavoriteIcon();videoIdle();}if(!t.privateMode&&!isHome(url))store.addHistory(t.title,url);persistTabs();if(t!=currentTab())pauseWeb(view);if(isHome(url))injectHome(view);else { injectViewportMode(view); injectVideoDetector(view); }}
        });
        web.setOnGenericMotionListener((v,event)->{if((event.getSource()&InputDevice.SOURCE_MOUSE)==InputDevice.SOURCE_MOUSE)cursor.setVisibility(View.GONE);return false;});
    }

    private BrowserTab findTab(WebView v){for(BrowserTab t:tabs)if(t.webView==v)return t;return null;}
    private int homeGeneration;
    private void refreshHome(){
        WebView w=currentWeb();
        if(w!=null&&isHome(w.getUrl()))injectHome(w);
    }
    private void injectHome(WebView web){
        if(web!=currentWeb()||!isHome(web.getUrl()))return;
        int token=++homeGeneration;
        try{
            JSONObject o=new JSONObject(); o.put("lang",currentLanguageIsPersian()?"fa":"en"); o.put("dir",resolvedRtl()?"rtl":"ltr"); o.put("theme",resolvedTheme()); o.put("favorites",entriesJson(store.favorites())); BrowserTab tab=findTab(web);o.put("history",tab!=null&&tab.privateMode?new org.json.JSONArray():entriesJson(store.history()));
            if(tab!=null&&!tab.privateMode&&settings.flag("player_resume",true)&&settings.flag("show_watch",true)){
                JSONArray watch=new MediaHistory(this).list(),safe=new JSONArray();
                for(int i=0;i<watch.length();i++){
                    JSONObject item=watch.getJSONObject(i);
                    safe.put(new JSONObject().put("url",String.valueOf(i)).put("title",item.optString("title"))
                        .put("position",item.optLong("position")).put("duration",item.optLong("duration")));
                }
                o.put("watch",safe);
                if(watch.length()>0&&settings.flag("thumbs",true))HomePreviews.load(this,watch,frames->{
                    if(token==homeGeneration&&!isFinishing()&&!isDestroyed()&&currentWeb()==web&&isHome(web.getUrl()))
                        web.evaluateJavascript("if(location.href.split('#')[0]==="+JSONObject.quote(HOME_URL)+"&&window.RahaHomePage)RahaHomePage.frames("+frames+")",null);
                });
            }
            o.put("private",tab!=null&&tab.privateMode);
            o.put("shortcuts",settings.flag("shortcuts",true));
            o.put("recent",settings.flag("recent",true));
            o.put("pins",settings.flag("pins",true));
            o.put("order",settings.shortcutOrder());
            o.put("cols",settings.number("cols",0));
            o.put("tabs",tabs.size());
            web.evaluateJavascript("if(location.href.split('#')[0]==="+JSONObject.quote(HOME_URL)+"&&window.RahaHomePage)RahaHomePage.render("+o+");",null);
        }catch(Exception ignored){}
    }
    private JSONArray entriesJson(List<BrowserStore.Entry> list)throws Exception{JSONArray a=new JSONArray();for(BrowserStore.Entry e:list){JSONObject o=new JSONObject();o.put("title",e.title());o.put("url",e.url());a.put(o);}return a;}
    private void handleHomeAction(String action,String value){switch(action){
        case "tabs"->showTabsDialog();
        case "more"->toggleSecondaryToolbar();
        case "theme"->toggleTheme();
        case "arrange"->HomeEditor.shortcuts(this,settings,this::refreshHome);
        case "pins"->{if(currentTab()!=null&&!currentTab().privateMode)HomeEditor.favorites(this,store,this::refreshHome);}
        case"watch"->continueWatching(value);case"open"->loadInput(value);case"search"->loadInput(value);case"keyboard"->AddressKeyboard.show(this,value,this::loadInput);case"voice"->startVoice();case"newtab"->createTab(false,HOME_URL);case"files"->startActivity(new Intent(this,LocalMediaActivity.class));case"iptv"->startActivity(new Intent(this,IptvActivity.class));case"settings"->startActivity(new Intent(this,SettingsActivity.class));}}

    private void continueWatching(String value){
        if(currentTab()==null||currentTab().privateMode)return;
        try{
            JSONObject item=new MediaHistory(this).list().getJSONObject(Integer.parseInt(value));
            String url=item.getString("url");
            if(safeNavigation(url))openPlayer(url,null);
            else if(url.startsWith("content://")||url.startsWith("file:///"))
                startActivity(new Intent(this,PlayerActivity.class).putExtra(PlayerActivity.EXTRA_URL,url)
                    .putExtra(PlayerActivity.EXTRA_TITLE,item.optString("title")));
        }catch(Exception e){Toast.makeText(this,R.string.no_media,Toast.LENGTH_SHORT).show();}
    }
    private void injectVideoDetector(WebView web){
        web.evaluateJavascript("""
          (() => {
            if (window.__rahaPlaying) return;
            window.__rahaPlaying = true;
            const update = () => {
              clearTimeout(window.__rahaPlayTimer);
              window.__rahaPlayTimer = setTimeout(() => {
                if (window.RahaVideo) RahaVideo.playbackChanged();
              }, 150);
            };
            for(const type of ['playing','pause','ended']) document.addEventListener(type,update,true);
          })()
          """,null);
        String js="javascript:(function(){try{function s(u){if(u&&typeof u==='string'&&!u.startsWith('blob:'))RahaVideo.onVideoFound(u);}document.querySelectorAll('video,source').forEach(v=>s(v.currentSrc||v.src));if(window.jwplayer){try{for(var i=0;i<8;i++){var j=window.jwplayer(i);if(j&&j.getPlaylistItem){var p=j.getPlaylistItem();if(p){s(p.file);(p.sources||[]).forEach(x=>s(x.file));}}}}catch(e){}}if(!window.__rahaWatch){var timer;window.__rahaWatch=new MutationObserver(function(){if(timer)return;timer=setTimeout(function(){timer=null;document.querySelectorAll('video,source').forEach(v=>s(v.currentSrc||v.src));},300);});window.__rahaWatch.observe(document.documentElement,{childList:true,subtree:true,attributeFilter:['src']});}}catch(e){}})();";web.evaluateJavascript(js,null);}

    private void switchToTab(int index){if(index<0||index>=tabs.size())return;if(index==currentTabIndex)return;videoHidden=false;cursor.setVisibility(View.GONE);BrowserTab old=currentTab();if(old!=null&&old.webView!=null)pauseWeb(old.webView);webContainer.removeAllViews();currentTabIndex=index;BrowserTab selected=tabs.get(index);boolean lazy=selected.webView==null;if(lazy){selected.webView=new WebView(this);configureWebView(selected.webView,selected.privateMode);}WebView web=selected.webView;if(web.getParent()!=null)((ViewGroup)web.getParent()).removeView(web);webContainer.addView(web,new FrameLayout.LayoutParams(-1,-1));web.onResume();adjustWebBounds(web,tabs.get(index).url);addressBar.setText(isHome(tabs.get(index).url)?FRIENDLY_HOME:tabs.get(index).url);web.requestFocus();detectedMediaUrl=tabs.get(index).mediaUrl;updateFavoriteIcon();updateToolbarModes();if(lazy){prepareMode(web,selected.url);web.loadUrl(selected.url);}else if(isHome(web.getUrl()))injectHome(web);}
    @Nullable private BrowserTab currentTab(){return currentTabIndex>=0&&currentTabIndex<tabs.size()?tabs.get(currentTabIndex):null;}
    @Nullable private WebView currentWeb(){BrowserTab t=currentTab();return t==null?null:t.webView;}

    private void showTabsDialog(){
        LinearLayout rows=new LinearLayout(this);rows.setOrientation(LinearLayout.VERTICAL);
        android.widget.ScrollView scroll=new android.widget.ScrollView(this);scroll.addView(rows);
        AlertDialog dialog=new TvDialog(this).setTitle(R.string.tabs).setView(scroll)
            .setPositiveButton(R.string.new_tab,(d,w)->createTab(false,HOME_URL)).setNegativeButton(android.R.string.cancel,null).create();
        for(int i=0;i<tabs.size();i++){
            final int index=i;BrowserTab t=tabs.get(i);LinearLayout row=new LinearLayout(this);
            Button select=new Button(this);select.setAllCaps(false);select.setText((i==currentTabIndex?"● ":"")+(t.privateMode?getString(R.string.private_prefix)+" ":"")+t.title);
            int size=Math.round(48*getResources().getDisplayMetrics().density);select.setSingleLine(true);select.setEllipsize(android.text.TextUtils.TruncateAt.END);row.addView(select,new LinearLayout.LayoutParams(0,size,1));
            ImageButton close=new ImageButton(this);close.setImageResource(R.drawable.ic_close);close.setContentDescription(getString(R.string.close_current_tab));row.addView(close,new LinearLayout.LayoutParams(size,size));
            select.setOnClickListener(v->{switchToTab(index);dialog.dismiss();});close.setOnClickListener(v->{closeTab(index);dialog.dismiss();});rows.addView(row);
        }FontManager.apply(this,rows);dialog.show();
    }
    private void closeCurrentTab(){closeTab(currentTabIndex);}
    private void closeTab(int index){
        if(index<0||index>=tabs.size())return;
        BrowserTab t=tabs.remove(index);
        if(t.webView!=null&&t.webView.getParent()!=null)((ViewGroup)t.webView.getParent()).removeView(t.webView);
        if(t.webView!=null)disposeWeb(t.webView);
        int next=currentTabIndex>index?currentTabIndex-1:Math.min(currentTabIndex,tabs.size()-1);
        currentTabIndex=-1;
        if(tabs.isEmpty())createTab(false,HOME_URL);else switchToTab(Math.max(0,next));
        persistTabs();
    }
    private void showHome(){WebView w=currentWeb();if(w!=null){prepareMode(w,HOME_URL);w.loadUrl(HOME_URL);}}
    private boolean isHome(String u){return u!=null&&(u.equals(HOME_URL)||u.startsWith(HOME_URL+"#")||u.equals(FRIENDLY_HOME));}

    private void loadInput(String input){String v=input==null?"":input.trim();if(v.isEmpty()||v.equals(FRIENDLY_HOME)){showHome();return;}String u;if(v.matches("^[a-zA-Z][a-zA-Z0-9+.-]*://.*"))u=v;else if(v.contains(".")&&!v.contains(" "))u="https://"+v;else u="https://www.google.com/search?q="+Uri.encode(v);WebView w=currentWeb();if(isPlayableUrl(u)){openPlayer(u,null);return;}if(w!=null&&safeNavigation(u)){w.requestFocus();prepareMode(w,u);w.loadUrl(u);}}
    private void toggleFavorite(){BrowserTab t=currentTab();if(t==null||isHome(t.url))return;if(t.privateMode){new TvDialog(this).setMessage(R.string.private_favorite_confirm).setPositiveButton(android.R.string.ok,(d,w)->{store.toggleFavorite(t.title,t.url);updateFavoriteIcon();}).setNegativeButton(android.R.string.cancel,null).show();return;}store.toggleFavorite(t.title,t.url);updateFavoriteIcon();}
    private void updateFavoriteIcon(){ImageButton b=findViewById(R.id.favoriteButton);BrowserTab t=currentTab();b.setImageResource(t!=null&&store.isFavorite(t.url)?R.drawable.ic_star:R.drawable.ic_star_empty);b.setAlpha(t!=null&&store.isFavorite(t.url)?1f:.72f);}
    private boolean desktopFor(WebView view,String url){
        if(privateProfiles.containsKey(view))return privateModes.getOrDefault(view,settings.desktop());
        if(!safeNavigation(url)||isHome(url))return settings.desktop();
        return getSharedPreferences("site_modes",MODE_PRIVATE).getBoolean(Uri.parse(url).getHost().toLowerCase(Locale.ROOT),settings.desktop());
    }
    private boolean desktopNow(){
        WebView web=currentWeb();
        return web==null?settings.desktop():desktopFor(web,web.getUrl());
    }
    private void prepareMode(WebView web,String url){
        boolean desktop=desktopFor(web,url);
        WebSettings ws=web.getSettings();
        String ua=desktop?DESKTOP_UA:MOBILE_UA;
        if(!ua.equals(ws.getUserAgentString())){
            ws.setTextZoom(desktop?90:100);
            web.setInitialScale(0);
            ws.setUserAgentString(ua);
        }
        adjustWebBounds(web,url);
    }
    private void setDesktop(boolean desktop){
        WebView web=currentWeb();if(web==null)return;
        String url=web.getUrl();
        if(url==null||url.isBlank())url=HOME_URL;
        if(privateProfiles.containsKey(web))privateModes.put(web,desktop);
        else if(isHome(url))settings.put("desktop",desktop);
        else if(safeNavigation(url))getSharedPreferences("site_modes",MODE_PRIVATE).edit()
            .putBoolean(Uri.parse(url).getHost().toLowerCase(Locale.ROOT),desktop).apply();
        web.stopLoading();prepareMode(web,url);updateToolbarModes();
        Toast.makeText(this,desktop?R.string.desktop_mode_enabled:R.string.mobile_mode_enabled,Toast.LENGTH_SHORT).show();
        if(!isHome(url))web.reload();
    }
    private final java.util.Map<WebView,Boolean> privateModes=new java.util.IdentityHashMap<>();

    private void toggleTheme(){
        String next="dark".equals(resolvedTheme())?"light":"dark";
        settings.put("theme",next);
        AppCompatDelegate.setDefaultNightMode("light".equals(next)?AppCompatDelegate.MODE_NIGHT_NO:AppCompatDelegate.MODE_NIGHT_YES);
    }

    private void updateToolbarModes(){
        Button desktop=findViewById(R.id.desktopButton);
        boolean desktopMode=desktopNow();
        desktop.setText(getString(R.string.display_mode)+" · "+getString(desktopMode?R.string.display_desktop:R.string.display_mobile));
        findViewById(R.id.toolbar).setVisibility(atHome()||immersive||videoHidden?View.GONE:View.VISIBLE);
        String tabCount=getString(R.string.tabs_count,tabs.size());
        findViewById(R.id.tabsButton).setContentDescription(tabCount);
        findViewById(R.id.tabsButton).setTooltipText(tabCount);
        Button theme=findViewById(R.id.themeButton);
        theme.setText("light".equals(resolvedTheme())?R.string.theme_dark:R.string.theme_light);
        Button privacy=findViewById(R.id.privateButton);
        BrowserTab tab=currentTab();
        if(tab!=null&&tab.privateMode)getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        boolean secret=tab!=null&&tab.privateMode;
        privacy.setText(secret?R.string.disable_private:R.string.private_mode);
        privacy.setActivated(secret);
        addressBar.setCompoundDrawablesRelativeWithIntrinsicBounds(secret?R.drawable.ic_private:0,0,0,0);
        addressBar.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(getColor(R.color.focus)));
    }

    private boolean toolsOpen(){return findViewById(R.id.secondaryToolbar).getVisibility()==View.VISIBLE;}
    private boolean atHome(){
        WebView w=currentWeb();
        return w==null || isHome(w.getUrl()!=null?w.getUrl():currentTab().url);
    }
    private void closeTools(){
        if(!toolsOpen())return;
        findViewById(R.id.secondaryToolbar).setVisibility(View.GONE);
        ViewGroup frame=findViewById(R.id.browserFrame);
        frame.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        frame.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        if(!atHome()&&!immersive)findViewById(R.id.moreButton).requestFocus();
        else if(currentWeb()!=null)currentWeb().requestFocus();
    }
    private void toggleSecondaryToolbar(){
        if(toolsOpen()){closeTools();return;}
        updateToolbarModes();
        cursor.setVisibility(View.GONE);
        ViewGroup frame=findViewById(R.id.browserFrame);
        frame.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        frame.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        for(int id:new int[]{R.id.playerButton,R.id.immersive,R.id.reloadButton})
            findViewById(id).setVisibility(atHome()?View.GONE:View.VISIBLE);
        findViewById(R.id.forwardButton).setVisibility(currentWeb()!=null&&currentWeb().canGoForward()?View.VISIBLE:View.GONE);
        ((Button)findViewById(R.id.pairPhone)).setText(link!=null&&link.connected()?R.string.disconnect:R.string.link_phone);
        findViewById(R.id.secondaryToolbar).setVisibility(View.VISIBLE);
        ((android.widget.ScrollView)findViewById(R.id.toolsScroll)).scrollTo(0,0);
        View first=findViewById(atHome()?R.id.desktopButton:R.id.immersive);
        first.setFocusableInTouchMode(true);
        first.requestFocus();
    }

    private boolean videoHidden;
    private void showWebBar(){
        videoHidden=false;
        if(!atHome()&&!immersive)findViewById(R.id.toolbar).setVisibility(View.VISIBLE);
    }
    private final Runnable hideForVideo=()->{
        WebView w=currentWeb();
        if(w==null||!w.hasFocus()||atHome()||immersive||toolsOpen()||fullscreenView!=null||!hasWindowFocus()||
                !settings.flag("web_hide",true)||isFinishing()||isDestroyed())return;
        String page=w.getUrl();
        w.evaluateJavascript("(function(){return Array.from(document.querySelectorAll('video')).some(v=>{const b=v.getBoundingClientRect();return !v.paused&&!v.ended&&Math.max(0,Math.min(innerWidth,b.right)-Math.max(0,b.left))*Math.max(0,Math.min(innerHeight,b.bottom)-Math.max(0,b.top))>innerWidth*innerHeight*.32})})()",ok->{
            if(w==currentWeb()&&w.hasFocus()&&page!=null&&page.equals(w.getUrl())&&!toolsOpen()&&!immersive&&fullscreenView==null
                    &&hasWindowFocus()&&"true".equals(ok)){
                videoHidden=true;
                findViewById(R.id.toolbar).setVisibility(View.GONE);
                cursor.setVisibility(View.GONE);
            }
        });
    };
    private void videoIdle(){
        webContainer.removeCallbacks(hideForVideo);
        if(!atHome()&&settings.flag("web_hide",true))webContainer.postDelayed(hideForVideo,3500);
    }
    private void bindTools(){
        findViewById(R.id.secondaryToolbar).setOnClickListener(v->closeTools());
        findViewById(R.id.dismissTools).setOnClickListener(v->closeTools());
        tool(R.id.addTabTool,v->createTab(false,HOME_URL));
        LinearLayout row=findViewById(R.id.toolbar);
        for(int i=0;i<row.getChildCount();i++){
            View v=row.getChildAt(i);
            if(v==addressBar)continue;
            v.setTooltipText(v.getContentDescription());
        }
        // Dismiss on click before dispatch so actions such as immersive mode keep their focus.
        LinearLayout tools=findViewById(R.id.toolsList);
        for(int i=0;i<tools.getChildCount();i++){
            View v=tools.getChildAt(i);
            v.setOnFocusChangeListener((item,on)->{if(on)item.requestRectangleOnScreen(new android.graphics.Rect(0,0,item.getWidth(),item.getHeight()));});
        }
    }

    private void togglePrivateMode(){
        BrowserTab old=currentTab();
        if(old==null)return;
        String url=safeNavigation(old.url)?old.url:HOME_URL;
        boolean target=!old.privateMode;
        if(!target)url=HOME_URL;
        if(target&&!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)){
            new TvDialog(this).setMessage(R.string.private_unavailable).setPositiveButton(android.R.string.ok,null).show();return;
        }
        int index=currentTabIndex;
        WebView replacement=new WebView(this);
        configureWebView(replacement,target);
        BrowserTab tab=new BrowserTab(tabIds.getAndIncrement(),replacement,target);
        tab.title=target?old.title:getString(R.string.home_title);
        tab.url=url;
        tabs.set(index,tab);
        old.webView.stopLoading();
        webContainer.removeAllViews();
        disposeWeb(old.webView);
        currentTabIndex=-1;
        switchToTab(index);
        prepareMode(replacement,url);replacement.loadUrl(url);
        Toast.makeText(this,target?R.string.private_enabled:R.string.private_disabled,Toast.LENGTH_SHORT).show();
    }

    private void injectViewportMode(WebView web){
        // Never rewrite the site's CSS: overview mode computes the desktop fit.
        if(desktopFor(web,web.getUrl())) web.evaluateJavascript("(function(){var m=document.querySelector('meta[name=viewport]');if(!m){m=document.createElement('meta');m.name='viewport';document.head.appendChild(m);}m.content='width=1280,user-scalable=yes';})()",null);
    }

    private void openDetectedMedia(){if(detectedMediaUrl==null||detectedMediaUrl.isBlank()){WebView w=currentWeb();if(w!=null)injectVideoDetector(w);Toast.makeText(this,R.string.no_media_detected,Toast.LENGTH_SHORT).show();return;}openPlayer(detectedMediaUrl,currentTab()==null?null:currentTab().url);}
    private static final String NEXT_SCRIPT="""
        (function(){
          const link=document.querySelector('a[rel~=next],link[rel~=next],a[data-next-episode],a.next-episode');
          if(link && link.href){
            const u=new URL(link.href,location.href);
            if(u.origin===location.origin&&u.href!==location.href&&/^https?:$/.test(u.protocol))return u.href;
          }
          return '';
        })()
        """;
    private String nextEpisode;
    private long sourceTab;
    private String sourcePage;
    private final ActivityResultLauncher<Intent> playback=registerForActivityResult(
        new ActivityResultContracts.StartActivityForResult(),result->{
            BrowserTab tab=currentTab();
            if(result.getResultCode()==RESULT_OK&&result.getData()!=null&&result.getData().getBooleanExtra("next",false)
                &&tab!=null&&tab.id==sourceTab&&sourcePage!=null&&sourcePage.equals(tab.webView.getUrl())&&safeNavigation(nextEpisode))
                loadInput(nextEpisode);
            nextEpisode=null;
        });
    private void openPlayer(String url,String referer){
        WebView web=currentWeb();
        if(web==null||!safeNavigation(referer)||isHome(referer)){launchPlayer(url,referer,null);return;}
        web.evaluateJavascript(NEXT_SCRIPT,value->{
            if(web!=currentWeb()||!referer.equals(web.getUrl())||isFinishing()||isDestroyed())return;
            String target=null;
            try{target=new JSONArray("["+value+"]").optString(0);}catch(Exception ignored){}
            launchPlayer(url,referer,safeNavigation(target)?target:null);
        });
    }
    private void launchPlayer(String url,String referer,String next){
        nextEpisode=next;sourcePage=referer;sourceTab=currentTab().id;Intent i=new Intent(this,PlayerActivity.class);i.putExtra(PlayerActivity.EXTRA_URL,url);i.putExtra(PlayerActivity.EXTRA_REFERER,referer);i.putExtra(PlayerActivity.EXTRA_USER_AGENT,currentWeb()==null?MOBILE_UA:currentWeb().getSettings().getUserAgentString());i.putExtra(PlayerActivity.EXTRA_MAX_HEIGHT,settings.preferredHeight());i.putExtra("private",currentTab()!=null&&currentTab().privateMode);String c=currentWeb()==null?null:cookieManager(currentWeb()).getCookie(url);if(c!=null)i.putExtra(PlayerActivity.EXTRA_COOKIE,c);for(BrowserTab t:tabs)if(t.webView!=null)pauseWeb(t.webView);i.putExtra("web_next",next!=null);playback.launch(i);}
    private boolean isPlayableUrl(String u){if(!safeNavigation(u)||isHome(u))return false;String x=Uri.parse(u).getPath();return x!=null&&x.toLowerCase(Locale.ROOT).matches(".*\\.(m3u8|mpd|mp4|m4v|webm|mkv|mp3|aac|m4a|flac|ogg|wav|ts|m2ts)$");}

    private void startVoice(){try{Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);String l=settings.voiceLanguage();if("auto".equals(l))l=currentLanguageIsPersian()?"fa-IR":"en-US";i.putExtra(RecognizerIntent.EXTRA_LANGUAGE,l);i.putExtra(RecognizerIntent.EXTRA_PROMPT,getString(R.string.voice_prompt));voiceLauncher.launch(i);}catch(ActivityNotFoundException e){Toast.makeText(this,R.string.voice_unavailable,Toast.LENGTH_LONG).show();}}
    private void handleVoice(String phrase){if(!settings.voiceCommands()){loadInput(phrase);return;}VoiceCommandHandler.Result r=VoiceCommandHandler.parse(phrase);switch(r.action()){case SEARCH->loadInput(r.query());case HOME->showHome();case BACK->goBack();case FORWARD->{WebView w=currentWeb();if(w!=null&&w.canGoForward())w.goForward();}case RELOAD->{WebView w=currentWeb();if(w!=null)w.reload();}case NEW_TAB->createTab(false,HOME_URL);case CLOSE_TAB->closeCurrentTab();case PRIVATE->togglePrivateMode();case SETTINGS->startActivity(new Intent(this,SettingsActivity.class));case LIGHT->{settings.put("theme","light");recreate();}case DARK->{settings.put("theme","dark");recreate();}case DESKTOP->setDesktop(true);case MOBILE->setDesktop(false);case YOUTUBE->loadInput("https://www.youtube.com");case GOOGLE->loadInput("https://www.google.com");case SOUNDCLOUD->loadInput("https://soundcloud.com");case CHATGPT->loadInput("https://chatgpt.com");case IPTV->startActivity(new Intent(this,IptvActivity.class));case FILES->startActivity(new Intent(this,LocalMediaActivity.class));case PLAY,PAUSE->{WebView w=currentWeb();if(w!=null)w.evaluateJavascript("document.querySelectorAll('video,audio').forEach(function(v){v."+(r.action()==VoiceCommandHandler.Action.PLAY?"play()":"pause()")+";})",null);}case FULLSCREEN->{WebView w=currentWeb();if(w!=null)w.evaluateJavascript("(function(){var v=document.querySelector('video');if(v&&v.requestFullscreen)v.requestFullscreen();})()",null);}default->Toast.makeText(this,R.string.command_not_available,Toast.LENGTH_SHORT).show();}}

    private void goBack(){if(toolsOpen()){closeTools();return;}if(videoHidden&&fullscreenView==null&&!immersive){showWebBar();return;}if(fullscreenView!=null){hideFullscreen();return;}if(immersive){immersive(false);return;}WebView w=currentWeb();if(w!=null&&w.canGoBack())w.goBack();else if(tabs.size()>1)closeCurrentTab();else new TvDialog(this).setMessage(R.string.exit_confirm).setPositiveButton(R.string.exit,(d,x)->finish()).setNegativeButton(android.R.string.cancel,null).show();}

    @Override protected void onResume(){super.onResume();if(settings==null||cursor==null)return;
        String signature=settings.language()+settings.direction()+settings.theme();
        if(!signature.equals(uiSignature)){persistTabs();recreate();return;}
        if(!settings.flag("web_hide",true))videoHidden=false;cursor.setSpeed(settings.pointerSpeed());applyDirection(findViewById(R.id.root));updateToolbarModes();
        WebView w=currentWeb();if(w!=null){w.onResume();if(isHome(w.getUrl()))injectHome(w);else if(videoHidden)showWebBar();}
    }
    @Override protected void onPause(){if(link!=null)link.close();webContainer.removeCallbacks(hideForVideo);persistTabs();for(BrowserTab t:tabs)if(t.webView!=null)pauseWeb(t.webView);super.onPause();}
    @Override protected void onDestroy(){webContainer.removeCallbacks(hideForVideo);webContainer.removeAllViews();for(BrowserTab t:tabs)if(t.webView!=null)disposeWeb(t.webView);super.onDestroy();}
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);if(locked)return;setIntent(intent);if(intent.getData()!=null)loadInput(intent.getDataString());}
    @Override public boolean dispatchKeyEvent(KeyEvent e){
        if(locked)return super.dispatchKeyEvent(e);
        if(e.getAction()==KeyEvent.ACTION_DOWN){
            if(e.getKeyCode()==KeyEvent.KEYCODE_MENU&&fullscreenView==null){
                if(e.getRepeatCount()==0)toggleSecondaryToolbar();return true;
            }
            if(toolsOpen())return super.dispatchKeyEvent(e);
            videoIdle();
            if(e.getKeyCode()==KeyEvent.KEYCODE_F11&&fullscreenView==null&&!atHome()){if(e.getRepeatCount()==0)immersive(!immersive);return true;}
            if(e.isCtrlPressed()&&(e.getKeyCode()==KeyEvent.KEYCODE_L||e.getKeyCode()==KeyEvent.KEYCODE_K)){if(atHome())AddressKeyboard.show(this,"",this::loadInput);
                else {if(immersive)immersive(false);showWebBar();addressBar.requestFocus();addressBar.selectAll();}
                return true;}
            if(e.isCtrlPressed()&&e.getKeyCode()==KeyEvent.KEYCODE_R){WebView w=currentWeb();if(w!=null)w.reload();return true;}
            if(e.isAltPressed()&&e.getKeyCode()==KeyEvent.KEYCODE_DPAD_LEFT){goBack();return true;}
            if(e.getKeyCode()==KeyEvent.KEYCODE_SEARCH){startVoice();return true;}
            View focused=getCurrentFocus();
            boolean webFocused=focused instanceof WebView && fullscreenView==null;
            int key=e.getKeyCode();
            if(!webFocused&&key==KeyEvent.KEYCODE_DPAD_DOWN&&currentWeb()!=null&&fullscreenView==null){
                currentWeb().requestFocus();return true;
            }
            if(focused==addressBar && fullscreenView==null && e.hasNoModifiers()){
                if(key==KeyEvent.KEYCODE_DPAD_CENTER){
                    if(e.getRepeatCount()==0) {
                        String input=addressBar.getText().toString();
                        AddressKeyboard.show(this,FRIENDLY_HOME.equals(input)?"":input,this::loadInput);
                    }
                    return true;
                }
                if(key==KeyEvent.KEYCODE_DPAD_LEFT || key==KeyEvent.KEYCODE_DPAD_RIGHT){
                    boolean rtl=findViewById(R.id.toolbar).getLayoutDirection()==View.LAYOUT_DIRECTION_RTL;
                    boolean towardStart=(key==KeyEvent.KEYCODE_DPAD_LEFT)!=rtl;
                    findViewById(towardStart?R.id.homeButton:R.id.favoriteButton).requestFocus();
                    return true;
                }
            }
            if(webFocused && isHome(((WebView) focused).getUrl()) && e.hasNoModifiers()){
                if(key==KeyEvent.KEYCODE_ENTER||key==KeyEvent.KEYCODE_NUMPAD_ENTER)return super.dispatchKeyEvent(e);
                String command=switch(key){
                    case KeyEvent.KEYCODE_DPAD_LEFT -> "left";
                    case KeyEvent.KEYCODE_DPAD_RIGHT -> "right";
                    case KeyEvent.KEYCODE_DPAD_UP -> "up";
                    case KeyEvent.KEYCODE_DPAD_DOWN -> "down";
                    case KeyEvent.KEYCODE_DPAD_CENTER -> "ok";
                    default -> null;
                };
                if(command!=null){
                    if(!"ok".equals(command)||e.getRepeatCount()==0) routeHomeRemote((WebView) focused,command);
                    return true;
                }
            }
            if(webFocused){float step=cursor.speed()*Math.min(2.5f,1+e.getRepeatCount()*.06f);WebView w=currentWeb();switch(e.getKeyCode()){
                case KeyEvent.KEYCODE_MEDIA_NEXT,KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                    if(w!=null&&e.getRepeatCount()==0){
                        if(e.getKeyCode()==KeyEvent.KEYCODE_MEDIA_NEXT){w.evaluateJavascript("var target="+NEXT_SCRIPT+";if(target)location.assign(target);",null);return true;}
                        String rel=e.getKeyCode()==KeyEvent.KEYCODE_MEDIA_NEXT?"next":"prev";
                        w.evaluateJavascript("(function(){if(!document.querySelector('video,audio'))return;var a=document.querySelector('a[rel~="+rel+"],link[rel~="+rel+"]');if(a&&a.href){var u=new URL(a.href,location.href);if(u.origin===location.origin&&/^https?:$/.test(u.protocol))location.assign(u.href);}})()",null);
                    }
                    return true;
                }
                case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,KeyEvent.KEYCODE_MEDIA_PLAY,KeyEvent.KEYCODE_MEDIA_PAUSE,KeyEvent.KEYCODE_MEDIA_STOP,KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,KeyEvent.KEYCODE_MEDIA_REWIND -> {if(w!=null){int k=e.getKeyCode();String action=k==KeyEvent.KEYCODE_MEDIA_PLAY?"v.play()":k==KeyEvent.KEYCODE_MEDIA_PAUSE||k==KeyEvent.KEYCODE_MEDIA_STOP?"v.pause()":k==KeyEvent.KEYCODE_MEDIA_FAST_FORWARD?"v.currentTime+=10":k==KeyEvent.KEYCODE_MEDIA_REWIND?"v.currentTime=Math.max(0,v.currentTime-10)":"v.paused?v.play():v.pause()";w.evaluateJavascript("(function(){var a=Array.from(document.querySelectorAll('video,audio'));var v=a.find(function(m){return !m.paused})||a.sort(function(x,y){return y.clientWidth*y.clientHeight-x.clientWidth*x.clientHeight})[0];if(v){"+action+";}})()",null);}return true;}
                case KeyEvent.KEYCODE_PAGE_UP,KeyEvent.KEYCODE_CHANNEL_UP -> {if(w!=null)w.scrollBy(0,-360);return true;}
                case KeyEvent.KEYCODE_PAGE_DOWN,KeyEvent.KEYCODE_CHANNEL_DOWN -> {if(w!=null)w.scrollBy(0,360);return true;}
                case KeyEvent.KEYCODE_DPAD_LEFT-> {cursor.setVisibility(View.VISIBLE);cursor.move(-step,0);return true;}
                case KeyEvent.KEYCODE_DPAD_RIGHT-> {cursor.setVisibility(View.VISIBLE);cursor.move(step,0);return true;}
                case KeyEvent.KEYCODE_DPAD_UP-> {cursor.setVisibility(View.VISIBLE);if(cursor.getCursorY()<30&&w!=null){if(w.getScrollY()>0)w.scrollBy(0,-220);else{if(immersive)immersive(false);showWebBar();cursor.setVisibility(View.GONE);findViewById(R.id.homeButton).requestFocus();}}else cursor.move(0,-step);return true;}
                case KeyEvent.KEYCODE_DPAD_DOWN-> {cursor.setVisibility(View.VISIBLE);if(cursor.getCursorY()>cursor.getHeight()-80&&w!=null)w.scrollBy(0,220);else cursor.move(0,step);return true;}
                case KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.KEYCODE_ENTER-> {if(e.getRepeatCount()==0)clickCursor();return true;}
            }}
        }
        return super.dispatchKeyEvent(e);
    }
    private void routeHomeRemote(WebView web,String command){
        cursor.setVisibility(View.GONE);
        web.evaluateJavascript("Boolean(window.RahaHomePage && window.RahaHomePage.remote("
            +JSONObject.quote(command)+"))",handled->{
            if("up".equals(command)&&"false".equals(handled)&&web==currentWeb()
                &&web.hasFocus()&&fullscreenView==null&&isHome(web.getUrl()))
                web.evaluateJavascript("document.querySelector('#more').focus()",null);
        });
    }
    @Override public boolean dispatchTouchEvent(MotionEvent event){
        if(event.getActionMasked()==MotionEvent.ACTION_DOWN&&webContainer!=null)videoIdle();
        return super.dispatchTouchEvent(event);
    }
    @Override public boolean dispatchGenericMotionEvent(MotionEvent event){
        if(event.getActionMasked()==MotionEvent.ACTION_HOVER_MOVE&&webContainer!=null){
            if(videoHidden&&event.getY()<getResources().getDisplayMetrics().density*40)showWebBar();
            videoIdle();
        } if((event.getSource()&InputDevice.SOURCE_MOUSE)==InputDevice.SOURCE_MOUSE) cursor.setVisibility(View.GONE); return super.dispatchGenericMotionEvent(event);}
    private void clickCursor(){WebView w=currentWeb();if(w==null)return;cursor.showClickFeedback();long now=android.os.SystemClock.uptimeMillis();int[] cp=new int[2],wp=new int[2];cursor.getLocationOnScreen(cp);w.getLocationOnScreen(wp);float x=cursor.getCursorX()+cp[0]-wp[0];float y=cursor.getCursorY()+cp[1]-wp[1];if(x<0||y<0||x>w.getWidth()||y>w.getHeight())return;MotionEvent down=MotionEvent.obtain(now,now,MotionEvent.ACTION_DOWN,x,y,0);MotionEvent up=MotionEvent.obtain(now,now+55,MotionEvent.ACTION_UP,x,y,0);w.dispatchTouchEvent(down);w.dispatchTouchEvent(up);down.recycle();up.recycle();}
    private void adjustWebBounds(WebView web,String url){
        FrameLayout.LayoutParams params=new FrameLayout.LayoutParams(-1,-1,android.view.Gravity.CENTER);
        if(!desktopFor(web,url)&&!isHome(url))params.width=Math.min(getResources().getDisplayMetrics().widthPixels,(int)(412*getResources().getDisplayMetrics().density));
        web.setLayoutParams(params);
    }
    private boolean safeNavigation(String url){
        if(url==null||url.length()>8192)return false;
        Uri u=Uri.parse(url);return ("https".equals(u.getScheme())||"http".equals(u.getScheme()))&&u.getHost()!=null&&!u.getHost().isBlank()&&u.getUserInfo()==null;
    }
    private CookieManager cookieManager(WebView web){
        return privateProfiles.containsKey(web)?WebViewCompat.getProfile(web).getCookieManager():CookieManager.getInstance();
    }
    private void disposeWeb(WebView web){
        String profile=privateProfiles.get(web);
        if(profile!=null){androidx.webkit.Profile p=WebViewCompat.getProfile(web);p.getCookieManager().removeAllCookies(null);p.getWebStorage().deleteAllData();web.clearCache(true);web.clearHistory();web.clearFormData();}
        privateModes.remove(web);privateProfiles.remove(web);web.stopLoading();web.removeJavascriptInterface("RahaVideo");web.destroy();
        if(profile!=null)try{androidx.webkit.ProfileStore.getInstance().deleteProfile(profile);}catch(RuntimeException ignored){}
    }
    private void pauseWeb(WebView web){web.evaluateJavascript("document.querySelectorAll('video,audio').forEach(function(v){v.pause()})",null);web.onPause();}
    @Override public void onTrimMemory(int level){
        super.onTrimMemory(level);
        if(level<android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW||level==TRIM_MEMORY_UI_HIDDEN)return;
        for(BrowserTab t:tabs){
            if(t==currentTab()||t.privateMode||t.webView==null||!safeNavigation(t.url))continue;
            WebView old=t.webView;
            t.webView=null;t.mediaUrl=null;
            disposeWeb(old);
        }
    }
    private void hideFullscreen(){if(fullscreenView!=null&&!immersive)androidx.core.view.WindowCompat.getInsetsController(getWindow(),fullscreenView).show(androidx.core.view.WindowInsetsCompat.Type.systemBars());if(fullscreenView==null)return;((FrameLayout)findViewById(R.id.root)).removeView(fullscreenView);fullscreenView=null;if(fullscreenCallback!=null)fullscreenCallback.onCustomViewHidden();fullscreenCallback=null;getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);}
    private void persistTabs(){
        if(locked)return;
        JSONArray urls=new JSONArray();
        int active=0;
        for(BrowserTab tab:tabs){
            if(tab.privateMode)continue;
            if(tab==currentTab())active=urls.length();
            String url=tab.webView==null?tab.url:tab.webView.getUrl();
            if(url==null)url=tab.url;
            urls.put(isHome(url)||!safeNavigation(url)?FRIENDLY_HOME:url);
        }
        getSharedPreferences("browser_tabs",MODE_PRIVATE).edit().putString("urls",urls.toString()).putInt("active",active).apply();
    }
    private boolean recreating;
    private boolean restoreTabs(){
        if(!settings.restoreTabs()&&!recreating)return false;
        var prefs=getSharedPreferences("browser_tabs",MODE_PRIVATE);
        try{
            JSONArray urls=new JSONArray(prefs.getString("urls","[]"));
            for(int i=0;i<Math.min(urls.length(),MAX_TABS);i++){
                String url=urls.optString(i);
                BrowserTab tab=new BrowserTab(tabIds.getAndIncrement(),null,false);
                tab.url=FRIENDLY_HOME.equals(url)||!safeNavigation(url)?HOME_URL:url;
                tab.title=isHome(tab.url)?getString(R.string.home_title):shortUrl(tab.url);
                tabs.add(tab);
            }
        }catch(org.json.JSONException ignored){}
        if(tabs.isEmpty())return false;
        switchToTab(Math.max(0,Math.min(tabs.size()-1,prefs.getInt("active",0))));
        return true;
    }
    private boolean currentLanguageIsPersian(){return getResources().getConfiguration().getLocales().get(0).getLanguage().equals("fa");}
    private boolean resolvedRtl(){String d=settings.direction();if("rtl".equals(d))return true;if("ltr".equals(d))return false;return currentLanguageIsPersian();}
    private String resolvedTheme(){if(!"system".equals(settings.theme()))return settings.theme();int m=getResources().getConfiguration().uiMode&android.content.res.Configuration.UI_MODE_NIGHT_MASK;return m==android.content.res.Configuration.UI_MODE_NIGHT_YES?"dark":"light";}
    private String shortUrl(String u){try{Uri x=Uri.parse(u);String h=x.getHost();return h==null?u:h;}catch(Exception e){return u;}}
}
