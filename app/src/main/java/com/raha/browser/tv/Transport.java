package com.raha.browser.tv;

import android.app.Activity;
import android.view.View;
import android.widget.ImageButton;
import android.widget.SeekBar;
import android.widget.TextView;
import androidx.media3.common.Player;

final class Transport implements Player.Listener {
    private final Player player;
    private final View root;
    final ImageButton play;
    private final View prev,next,rew,fwd;
    private final SeekBar bar;
    private final TextView elapsed,remaining;
    private boolean dragging;
    private final Runnable tick=this::refresh;

    Transport(Activity host,Player player){
        this.player=player;
        root=host.findViewById(R.id.transport);
        play=root.findViewById(R.id.raha_play);
        prev=root.findViewById(R.id.raha_prev);
        next=root.findViewById(R.id.raha_next);
        rew=root.findViewById(R.id.raha_rew);
        fwd=root.findViewById(R.id.raha_fwd);
        elapsed=root.findViewById(R.id.elapsed);
        remaining=root.findViewById(R.id.remaining);
        bar=root.findViewById(R.id.positionBar);
        play.setOnClickListener(v->toggle());
        play.setOnLongClickListener(v->host.findViewById(R.id.playerSettings).performClick());
        prev.setOnClickListener(v->player.seekToPreviousMediaItem());
        next.setOnClickListener(v->next());
        rew.setOnClickListener(v->player.seekBack());
        fwd.setOnClickListener(v->player.seekForward());
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar s){dragging=true;}
            public void onStopTrackingTouch(SeekBar s){dragging=false;seek(s.getProgress());}
            public void onProgressChanged(SeekBar s,int i,boolean user){
                if(!user)return;
                elapsed.setText(time(player.getDuration()*i/10000));
                if(!dragging)seek(i);
            }
        });
        player.addListener(this);
    }
    private Runnable web;
    void webNext(Runnable r){web=r;refresh();}
    void next(){
        if(player.hasNextMediaItem())player.seekToNextMediaItem();
        else if(web!=null)web.run();
    }
    private void seek(int i){
        if(player.isCurrentMediaItemSeekable()&&player.getDuration()>0)player.seekTo(player.getDuration()*i/10000);
    }
    void toggle(){
        if(player.getPlaybackState()==Player.STATE_ENDED){player.seekToDefaultPosition();player.play();}
        else if(player.getPlayWhenReady())player.pause();
        else {if(player.getPlaybackState()==Player.STATE_IDLE)player.prepare();player.play();}
    }
    private static String time(long ms){return android.text.format.DateUtils.formatElapsedTime(Math.max(0,ms/1000));}
    void show(boolean visible){
        root.setVisibility(visible?View.VISIBLE:View.GONE);
        if(!visible)dragging=false;
        refresh();
    }
    void returnFocus(){
        if(visible())play.requestFocus();
    }
    boolean visible(){return root.getVisibility()==View.VISIBLE;}
    boolean dragging(){return dragging;}
    @Override public void onEvents(Player p,Player.Events e){refresh();}
    void refresh(){
        root.removeCallbacks(tick);
        if(!visible())return;
        boolean playing=player.getPlayWhenReady()&&player.getPlaybackState()!=Player.STATE_ENDED;
        play.setImageResource(playing?R.drawable.raha_pause:R.drawable.raha_play);
        long duration=player.getDuration(),pos=player.getCurrentPosition();
        boolean canSeek=duration>0&&player.isCurrentMediaItemSeekable();
        boolean reset=(prev.hasFocus()&&!player.hasPreviousMediaItem())||
            (next.hasFocus()&&web==null&&!player.hasNextMediaItem())||
            (!canSeek&&(rew.hasFocus()||fwd.hasFocus()||bar.hasFocus()));
        if(reset)returnFocus();
        prev.setVisibility(player.hasPreviousMediaItem()?View.VISIBLE:View.GONE);
        next.setVisibility(web!=null||player.hasNextMediaItem()?View.VISIBLE:View.GONE);
        rew.setVisibility(canSeek?View.VISIBLE:View.GONE);
        fwd.setVisibility(canSeek?View.VISIBLE:View.GONE);
        bar.setEnabled(canSeek);
        if(!dragging){
            elapsed.setText(time(pos));
            remaining.setText(player.isCurrentMediaItemLive()?root.getContext().getString(R.string.video_live):duration>0?"−"+time(duration-pos):"");
            bar.setProgress(canSeek?(int)(pos*10000/duration):0);
            bar.setSecondaryProgress(canSeek?(int)(player.getBufferedPosition()*10000/duration):0);
            if(canSeek)bar.setKeyProgressIncrement((int)Math.max(1,100000000L/duration));
        }
        root.postDelayed(tick,500);
    }
    void close(){root.removeCallbacks(tick);player.removeListener(this);}
}
