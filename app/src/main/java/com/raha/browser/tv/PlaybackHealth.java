package com.raha.browser.tv;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;

/** Bound retries to the current item. A paused/stopped activity may never restart playback. */
@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
final class PlaybackHealth implements Player.Listener {
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExoPlayer player;
    private int attempts;
    private final Runnable reset=()->attempts=0;
    private final Runnable retry;
    PlaybackHealth(ExoPlayer p){
        player=p;
        retry=()->{
            if(!p.getPlayWhenReady()||p.getPlayerError()==null)return;
            if(p.isCurrentMediaItemLive()||p.getPlayerError().errorCode==PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW)
                p.seekToDefaultPosition();
            p.prepare();
        };
        p.addListener(this);
    }
    static DefaultLoadControl buffers(Activity host,boolean live){
        android.app.ActivityManager manager=host.getSystemService(android.app.ActivityManager.class);
        boolean low=manager.isLowRamDevice()||manager.getMemoryClass()<=128;
        int mb=low?(live?14:20):(live?32:48);
        return new DefaultLoadControl.Builder()
            .setBufferDurationsMs(live?6000:15000,live?24000:50000,live?850:1100,live?2000:3000)
            .setTargetBufferBytes(mb*1024*1024).setPrioritizeTimeOverSizeThresholds(false).build();
    }
    boolean recover(PlaybackException error){
        if(!player.getPlayWhenReady()||attempts>=3)return false;
        switch(error.errorCode){
            case PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW,
                 PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                 PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> {}
            default -> {return false;}
        }
        main.removeCallbacks(retry);
        main.postDelayed(retry,500L<<attempts++);
        return true;
    }
    @Override public void onIsPlayingChanged(boolean playing){
        main.removeCallbacks(reset);
        if(playing)main.postDelayed(reset,15000);
    }
    @Override public void onMediaItemTransition(androidx.media3.common.MediaItem item,int reason){cancel();}
    void cancel(){main.removeCallbacksAndMessages(null);attempts=0;}
    void release(){cancel();player.removeListener(this);}
}
