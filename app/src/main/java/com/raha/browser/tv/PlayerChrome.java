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
    private boolean fullscreen, suspended, shown;
    private long timeout;
    private final Runnable hide = this::hideControls;

    PlayerChrome(Activity activity, PlayerView player, View toolbar, View normalOnly, long timeout) {
        this.activity=activity; this.player=player; this.toolbar=toolbar; this.normalOnly=normalOnly; this.timeout=timeout;
        bars=WindowCompat.getInsetsController(activity.getWindow(),player);
        bars.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
    }
    boolean isFullscreen(){return fullscreen;}
    void setTimeout(long value){timeout=value;if(shown&&fullscreen)reveal();}
    void setFullscreen(boolean value){
        fullscreen=value;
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
            player.setUseController(true);
            player.setControllerShowTimeoutMs(5000);
            player.showController();
        }
    }
    void suspend(boolean value){
        suspended=value;
        player.removeCallbacks(hide);
        if(!value&&fullscreen&&shown)reveal();
    }
    void reveal(){
        if(!fullscreen||suspended)return;
        shown=true;
        player.setPointerIcon(null);
        toolbar.setVisibility(View.VISIBLE);
        player.setUseController(true);
        player.setControllerShowTimeoutMs(0);
        player.showController();
        player.removeCallbacks(hide);
        if(timeout>0)player.postDelayed(hide,timeout);
    }
    private void hideControls(){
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
        if(!fullscreen||suspended||event.getAction()!=KeyEvent.ACTION_DOWN)return false;
        int key=event.getKeyCode();
        boolean ok=key==KeyEvent.KEYCODE_DPAD_CENTER||key==KeyEvent.KEYCODE_ENTER||key==KeyEvent.KEYCODE_NUMPAD_ENTER;
        if(!shown){if(ok){reveal();toolbar.requestFocus(android.view.View.FOCUS_DOWN);return true;}return false;}
        if(ok||key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN||key==KeyEvent.KEYCODE_DPAD_LEFT||key==KeyEvent.KEYCODE_DPAD_RIGHT)reveal();
        return false;
    }
    void motion(MotionEvent e){
        if(e.getActionMasked()==MotionEvent.ACTION_HOVER_MOVE||e.getActionMasked()==MotionEvent.ACTION_DOWN)reveal();
    }
    void close(){player.removeCallbacks(hide);}
}
