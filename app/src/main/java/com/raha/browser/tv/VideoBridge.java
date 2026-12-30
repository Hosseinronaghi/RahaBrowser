package com.raha.browser.tv;

import android.webkit.JavascriptInterface;

public final class VideoBridge {
    interface Listener { void onVideoFound(String url); }
    private final Listener listener;
    private final Runnable changed;
    private long notified;
    VideoBridge(Runnable changed,Listener listener) { this.changed=changed;this.listener=listener; }
    @JavascriptInterface public void playbackChanged(){
        long now=android.os.SystemClock.elapsedRealtime();
        if(now-notified<250)return;
        notified=now;changed.run();
    }

    @JavascriptInterface public void onVideoFound(String url) {
        if (url != null && url.length()<=8192 && !url.isBlank()) listener.onVideoFound(url);
    }
}
