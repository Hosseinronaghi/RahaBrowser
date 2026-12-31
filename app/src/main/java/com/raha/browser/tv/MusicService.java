package com.raha.browser.tv;

import android.app.*;
import android.content.*;
import android.os.IBinder;
import androidx.media3.common.Player;
import java.lang.ref.WeakReference;

/** Foreground lifetime for opted-in music while the player activity is stopped, not destroyed. */
public final class MusicService extends Service implements Player.Listener {
    private static WeakReference<Player> target=new WeakReference<>(null);
    private static final String CHANNEL="music";
    private Player player;
    static void attach(Context host,Player p){
        target=new WeakReference<>(p);
        host.startForegroundService(new Intent(host,MusicService.class));
    }
    static void detach(Context host,Player p){
        if(target.get()!=p)return;
        target.clear();host.stopService(new Intent(host,MusicService.class));
    }
    @Override public IBinder onBind(Intent intent){return null;}
    @Override public int onStartCommand(Intent intent,int flags,int id){
        getSystemService(NotificationManager.class).createNotificationChannel(
            new NotificationChannel(CHANNEL,getString(R.string.audio_options),NotificationManager.IMPORTANCE_LOW));
        if(player!=null)player.removeListener(this);
        player=target.get();
        if(player==null){stopSelf();return START_NOT_STICKY;}
        player.addListener(this);
        update();
        if(intent!=null&&"toggle".equals(intent.getAction())){
            if(player.getPlayWhenReady())player.pause();else player.play();
        }
        if(intent!=null&&"next".equals(intent.getAction())&&player.hasNextMediaItem())player.seekToNextMediaItem();
        return START_NOT_STICKY;
    }
    private PendingIntent action(String cmd){
        return PendingIntent.getService(this,0,new Intent(this,MusicService.class).setAction(cmd),PendingIntent.FLAG_IMMUTABLE);
    }
    private void update(){
        if(player==null||target.get()!=player)return;
        var m=player.getMediaMetadata();
        boolean play=player.getPlayWhenReady();
        var n=new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(m.title==null?getString(R.string.app_name):m.title)
            .setContentText(m.artist).setOnlyAlertOnce(true).setOngoing(true)
            .addAction(new Notification.Action.Builder(null,play?"Ⅱ":"▶",action("toggle")).build());
        if(player.hasNextMediaItem())n.addAction(new Notification.Action.Builder(null,getString(R.string.video_next),action("next")).build());
        startForeground(120,n.build());
    }
    @Override public void onEvents(Player p,Player.Events e){
        if(e.containsAny(Player.EVENT_PLAY_WHEN_READY_CHANGED,Player.EVENT_MEDIA_METADATA_CHANGED,Player.EVENT_MEDIA_ITEM_TRANSITION))update();
    }
    @Override public void onDestroy(){if(player!=null)player.removeListener(this);player=null;super.onDestroy();}
}
