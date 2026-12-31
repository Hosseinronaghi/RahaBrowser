package com.raha.browser.tv;

import android.app.Activity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.media3.ui.PlayerView;

/** Manages control visibility without reparenting or restarting the video surface. */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class PlayerChrome {
    private final Activity activity;
    private final PlayerView player;
    private final View toolbar, normalOnly;
    private final WindowInsetsControllerCompat bars;
    private final Transport controls;
    private boolean fullscreen, suspended, shown;
    private int consumed = KeyEvent.KEYCODE_UNKNOWN;
    private final Runnable focusPlay = () -> focusPrimary();
    private void focusPrimary(){
        if(suspended || (fullscreen && !shown))return;
        View play=controls!=null?controls.play:player.findViewById(androidx.media3.ui.R.id.exo_play_pause);
        if(play!=null && play.isShown() && play.isEnabled()){
            play.setFocusableInTouchMode(true);
            play.requestFocus();
        }
    }
    boolean dismissControls(){
        if(!fullscreen || !shown)return false;
        hideControls();
        return true;
    }
    void webNext(Runnable r){if(controls!=null)controls.webNext(r);}
    void start(){
        player.setControllerHideOnTouch(false);
        player.setShowPreviousButton(false);
        player.setShowNextButton(false);
        if(normalOnly==null)setFullscreen(false);
    }
    void updateQueue(){
        var p=player.getPlayer();
        if(p==null)return;
        player.setShowPreviousButton(p.hasPreviousMediaItem());
        player.setShowNextButton(p.hasNextMediaItem());
        player.setShowRewindButton(p.isCurrentMediaItemSeekable());
        player.setShowFastForwardButton(p.isCurrentMediaItemSeekable());
    }
    private long timeout;
    private final Runnable hide = this::hideControls;

    PlayerChrome(Activity activity, PlayerView player, View toolbar, View normalOnly, long timeout) {
        this.activity=activity; this.player=player; this.toolbar=toolbar; this.normalOnly=normalOnly; this.timeout=timeout;
        controls=normalOnly==null?new Transport(activity,player.getPlayer()):null;
        bars=WindowCompat.getInsetsController(activity.getWindow(),player);
        bars.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
    }
    boolean isFullscreen(){return fullscreen;}
    void setTimeout(long value){timeout=value;if(!fullscreen)player.setControllerShowTimeoutMs((int)value);else if(shown)reveal();}
    void setFullscreen(boolean value){
        fullscreen=value;
        shown=false;
        if(normalOnly!=null)normalOnly.setVisibility(value?View.GONE:View.VISIBLE);
        if(value){
            bars.hide(WindowInsetsCompat.Type.systemBars());
            hideControls();
        }else{
            player.removeCallbacks(hide);
            bars.show(WindowInsetsCompat.Type.systemBars());
            player.setPointerIcon(null);
            toolbar.setVisibility(View.VISIBLE);
            player.setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS);
            if(controls!=null)controls.show(true);else player.setUseController(true);
            player.setControllerShowTimeoutMs((int)timeout);
            if(controls==null)player.showController();
            player.post(focusPlay);
        }
    }
    void suspend(boolean value){
        suspended=value;
        player.removeCallbacks(hide);
        if(!value&&fullscreen&&shown)reveal();
        if(!value&&controls!=null&&controls.visible())player.post(focusPlay);
    }
    void reveal(){
        if(!fullscreen||suspended)return;
        boolean opening=!shown;
        shown=true;
        player.setPointerIcon(null);
        toolbar.setVisibility(View.VISIBLE);
        if(controls!=null)controls.show(true);else player.setUseController(true);
        player.setControllerShowTimeoutMs(0);
        if(controls==null)player.showController();
        player.removeCallbacks(hide);
        if(opening){focusPrimary();player.post(focusPlay);}
        if(timeout>0)player.postDelayed(hide,timeout);
    }
    private void hideControls(){
        if(controls!=null&&controls.dragging()){player.postDelayed(hide,500);return;}
        if(controls!=null)controls.show(false);
        shown=false;
        player.removeCallbacks(hide);
        toolbar.setVisibility(View.GONE);
        player.setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER);
        player.hideController();
        player.setUseController(false);
        if(android.os.Build.VERSION.SDK_INT>=24){player.setPointerIcon(android.view.PointerIcon.getSystemIcon(activity,android.view.PointerIcon.TYPE_NULL));toolbar.setPointerIcon(null);}
        player.setFocusableInTouchMode(true);
        player.requestFocus();
    }
    boolean key(KeyEvent event){
        int key=event.getKeyCode();
        if(key==consumed && consumed!=KeyEvent.KEYCODE_UNKNOWN){
            if(controls!=null&&key==KeyEvent.KEYCODE_DPAD_CENTER&&event.getAction()==KeyEvent.ACTION_DOWN&&event.getRepeatCount()==1){
                controls.toggle();
                toolbar.findViewById(R.id.playerSettings).performClick();
                return true;
            }
            if(event.getAction()==KeyEvent.ACTION_UP)consumed=KeyEvent.KEYCODE_UNKNOWN;
            if(event.getAction()==KeyEvent.ACTION_UP||event.getRepeatCount()>0)return true;
            consumed=KeyEvent.KEYCODE_UNKNOWN;
        }
        if(suspended||event.getAction()!=KeyEvent.ACTION_DOWN)return false;
        if(!fullscreen && !player.hasFocus() && (key==KeyEvent.KEYCODE_ENTER||key==KeyEvent.KEYCODE_NUMPAD_ENTER||
            (key>=KeyEvent.KEYCODE_DPAD_UP&&key<=KeyEvent.KEYCODE_DPAD_CENTER)))return false;
        var p=player.getPlayer();
        if(p==null)return false;
        boolean ok=key==KeyEvent.KEYCODE_DPAD_CENTER||key==KeyEvent.KEYCODE_ENTER||key==KeyEvent.KEYCODE_NUMPAD_ENTER;
        boolean left=key==KeyEvent.KEYCODE_DPAD_LEFT, right=key==KeyEvent.KEYCODE_DPAD_RIGHT;
        boolean hidden=controls!=null?!controls.visible():fullscreen?!shown:!player.isControllerFullyVisible();
        if(hidden && (left||right)){
            if(p.isCurrentMediaItemSeekable()){
                int count=event.getRepeatCount();
                if(count==0||count%4==0){
                    long step=count>=20?60000:count>=8?30000:10000;
                    long target=Math.max(0,p.getCurrentPosition()+(left?-step:step));
                    p.seekTo(p.getDuration()>0?Math.min(target,p.getDuration()):target);
                }
            }
            return true;
        }
        if(hidden && (ok||key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN)){
            if(ok){
                if(controls!=null)controls.toggle();
                else if(p.getPlayWhenReady())p.pause();
                else {if(p.getPlaybackState()==androidx.media3.common.Player.STATE_ENDED)p.seekToDefaultPosition();p.play();}
            }
            if(fullscreen)reveal();else {if(controls==null)player.showController();player.post(focusPlay);}
            if(controls!=null&&key==KeyEvent.KEYCODE_DPAD_UP)player.post(()->toolbar.findViewById(R.id.playerSettings).requestFocus());
            if(controls!=null&&key==KeyEvent.KEYCODE_DPAD_DOWN)player.post(()->{
                View seek=activity.findViewById(R.id.positionBar);
                if(seek.isEnabled())seek.requestFocus();
            });
            consumed=key;
            return true;
        }
        if(fullscreen && shown && (ok||left||right||key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN)){
            player.removeCallbacks(hide);
            if(timeout>0)player.postDelayed(hide,timeout);
        }
        if(key==KeyEvent.KEYCODE_MEDIA_STOP){p.pause();activity.finish();return true;}
        if(key==KeyEvent.KEYCODE_MEDIA_NEXT||key==KeyEvent.KEYCODE_MEDIA_PREVIOUS){
            if(event.getRepeatCount()==0){
                if(key==KeyEvent.KEYCODE_MEDIA_NEXT && controls!=null)controls.next();else if(key==KeyEvent.KEYCODE_MEDIA_NEXT && p.hasNextMediaItem())p.seekToNextMediaItem();
                if(key==KeyEvent.KEYCODE_MEDIA_PREVIOUS && p.hasPreviousMediaItem())p.seekToPreviousMediaItem();
            }
            return true;
        }
        if(controls!=null || (fullscreen && !shown)){
            switch(key){
                case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                    if(event.getRepeatCount()==0){
                        if(controls!=null&&key==KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE){controls.toggle();return true;}
                        if(key==KeyEvent.KEYCODE_MEDIA_PAUSE || (key==KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE && p.getPlayWhenReady()))p.pause();
                        else {if(p.getPlaybackState()==androidx.media3.common.Player.STATE_ENDED)p.seekToDefaultPosition();p.play();}
                    }
                    return true;
                }
                case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_MEDIA_REWIND -> {
                    if(p.isCurrentMediaItemSeekable()){if(key==KeyEvent.KEYCODE_MEDIA_REWIND)p.seekBack();else p.seekForward();}
                    return true;
                }
            }
        }
        return false;
    }
    void motion(MotionEvent e){
        if(e.getActionMasked()==MotionEvent.ACTION_HOVER_MOVE||e.getActionMasked()==MotionEvent.ACTION_DOWN)reveal();
    }
    void close(){if(controls!=null)controls.close();player.removeCallbacks(focusPlay);player.removeCallbacks(hide);}
}
