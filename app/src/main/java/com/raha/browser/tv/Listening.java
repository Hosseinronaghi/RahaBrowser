package com.raha.browser.tv;

import android.graphics.*;
import android.media.audiofx.*;
import android.view.*;
import android.widget.*;
import androidx.media3.common.*;
import androidx.media3.exoplayer.ExoPlayer;
import java.util.concurrent.ExecutorService;

@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
final class Listening implements Player.Listener {
    private final PlayerActivity host;
    private final ExoPlayer player;
    private final ExecutorService worker;
    private final LinearLayout card;
    private final TextView song,artist;
    private final ImageView cover;
    private AudioEffect night;
    private Equalizer equalizer;
    private LoudnessEnhancer volume;
    private boolean music;
    private int generation;
    private String tr(String fa,String en){return host.tr(fa,en);}
    private int dp(int v){return Math.round(v*host.getResources().getDisplayMetrics().density);}
    private TextView label(int size,int color){
        TextView v=new TextView(host);
        v.setTextSize(size);v.setTextColor(color);v.setMaxLines(2);
        v.setEllipsize(android.text.TextUtils.TruncateAt.END);
        v.setTypeface(FontManager.vazirmatn(host));return v;
    }
    Listening(PlayerActivity host,ExoPlayer player,RatioPlayerView view,ExecutorService worker){
        this.host=host;this.player=player;this.worker=worker;
        card=new LinearLayout(host);
        card.setGravity(Gravity.CENTER);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setPadding(dp(42),0,dp(42),dp(104));
        card.setBackground(new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR,new int[]{0xff193249,0xff0c1826,0xff07111d}));
        cover=new ImageView(host);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setBackgroundColor(0xff213d59);
        int size=Math.min(dp(185),host.getResources().getDisplayMetrics().heightPixels/3);
        card.addView(cover,size,size);
        LinearLayout meta=new LinearLayout(host);
        meta.setOrientation(LinearLayout.VERTICAL);
        meta.setPadding(dp(28),0,dp(28),0);
        TextView header=label(15,0xff74ded1);
        header.setText(tr("در حال پخش","NOW PLAYING"));
        song=label(28,Color.WHITE);song.setPadding(0,dp(8),0,dp(6));
        artist=label(18,0xffb6c9db);
        meta.addView(header);meta.addView(song);meta.addView(artist);
        card.addView(meta,new LinearLayout.LayoutParams(0,-2,1));
        card.setVisibility(View.GONE);
        ((FrameLayout)view.getParent()).addView(card,1,new FrameLayout.LayoutParams(-1,-1));
        player.addListener(this);
    }
    boolean music(){return music;}
    private void visible(boolean value){
        music=value;player.setPauseAtEndOfMediaItems(!value&&new AppSettings(host).number("queue_end",0)!=0);card.setVisibility(value?View.VISIBLE:View.GONE);
        if(!music)background(false);
    }
    @Override public void onTracksChanged(Tracks tracks){
        if(tracks.isEmpty())return;
        visible(tracks.isTypeSelected(C.TRACK_TYPE_AUDIO)&&!tracks.isTypeSelected(C.TRACK_TYPE_VIDEO));
        if(music)onMediaMetadataChanged(player.getMediaMetadata());
    }
    @Override public void onMediaItemTransition(MediaItem item,int reason){
        generation++;cover.setImageResource(android.R.drawable.ic_media_play);
        artist.setText("");song.setText(((TextView)host.findViewById(R.id.playerTitle)).getText());
    }
    @Override public void onMediaMetadataChanged(MediaMetadata m){
        if(!music)return;
        CharSequence name=m.title!=null?m.title:m.displayTitle;
        if(name!=null&&name.length()>0)song.setText(name);
        artist.setText(m.artist==null?m.albumTitle:m.albumTitle==null?m.artist:host.getString(R.string.music_credit,m.artist,m.albumTitle));
        byte[] bytes=m.artworkData;
        int token=++generation;
        if(bytes==null||bytes.length>8_000_000)return;
        worker.execute(()->{
            BitmapFactory.Options opts=new BitmapFactory.Options();
            opts.inSampleSize=1;opts.inJustDecodeBounds=true;
            BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
            while(Math.max(opts.outWidth,opts.outHeight)/opts.inSampleSize>768)opts.inSampleSize*=2;
            opts.inJustDecodeBounds=false;
            Bitmap art=BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
            if(art!=null)host.runOnUiThread(()->{if(token==generation)cover.setImageBitmap(art);else art.recycle();});
        });
    }

    boolean background;
    private void background(boolean on){
        if(on==background)return;
        if(on){
            if(!music||host.getIntent().getBooleanExtra("private",false)){unavailable();return;}
            try{
                MusicService.attach(host,player);
                background=true;
            }catch(RuntimeException e){MusicService.detach(host,player);unavailable();}
        }else{MusicService.detach(host,player);background=false;}
    }
    private void unavailable(){Toast.makeText(host,tr("در دسترس نیست","Unavailable"),Toast.LENGTH_SHORT).show();}
    void menu(){
        new TvDialog(host).setTitle(R.string.audio_options).setItems(new String[]{
            tr("تکرار","Repeat")+" · "+new String[]{tr("خاموش","Off"),tr("یک","One"),tr("همه","All")}[player.getRepeatMode()],
            tr("پخش تصادفی","Shuffle")+(player.getShuffleModeEnabled()?" ✓":""),
            tr("اکولایزر","Equalizer"),tr("تقویت صدا","Volume boost"),
            tr("پخش پس‌زمینهٔ موسیقی","Background music")+(background?" ✓":""),
            tr("زبان ترجیحی صدا","Preferred audio language"),
            tr("صدای شب","Night sound")+(night!=null?" ✓":""),tr("تأخیر صدا","Audio delay")+" · "+host.clock.offsetMs+" ms"},(d,i)->{
            switch(i){
                case 0 -> player.setRepeatMode((player.getRepeatMode()+1)%3);
                case 1 -> player.setShuffleModeEnabled(!player.getShuffleModeEnabled());
                case 2 -> equalize();
                case 3 -> new TvDialog(host).setItems(new String[]{"0 dB","+2 dB","+4 dB","+6 dB"},(a,w)->boost(w)).show();
                case 4 -> background(!background);
                case 6 -> {
                    if(night!=null){night.release();night=null;}
                    else if(android.os.Build.VERSION.SDK_INT>=28&&player.getAudioSessionId()>0){
                        try{night=nightMode(player.getAudioSessionId());}catch(RuntimeException ex){unavailable();}
                    }else unavailable();
                }
                case 7 -> new TvDialog(host).setTitle(tr("تأخیر صدا","Audio delay")).setItems(
                    new String[]{"−250 ms","−100 ms","−50 ms","0","+50 ms","+100 ms","+250 ms"},(dialog,w)->{
                        host.clock.offsetMs=w==3?0:Math.max(-500,Math.min(500,host.clock.offsetMs+new int[]{-250,-100,-50,0,50,100,250}[w]));
                        Toast.makeText(host,host.clock.offsetMs+" ms",Toast.LENGTH_SHORT).show();
                    }).show();
                case 5 -> new TvDialog(host).setItems(new String[]{host.getString(R.string.quality_auto),"فارسی","English","العربية","Türkçe"},(a,w)->{
                    new AppSettings(host).put("audio_language",w);prefer(w);
                }).show();
            }
        }).show();
    }
    void prefer(int index){
        String lang=new String[]{null,"fa","en","ar","tr"}[index];
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO).setPreferredAudioLanguage(lang).build());
    }

    private void boost(int level){
        try{
            if(player.getAudioSessionId()<=0){unavailable();return;}
            if(volume==null)volume=new LoudnessEnhancer(player.getAudioSessionId());
            volume.setTargetGain(level*200);volume.setEnabled(level!=0);
        }catch(RuntimeException e){unavailable();}
    }
    private void equalize(){
        try{
            if(player.getAudioSessionId()<=0){unavailable();return;}
            if(equalizer==null)equalizer=new Equalizer(0,player.getAudioSessionId());
            String[] presets=new String[equalizer.getNumberOfPresets()+1];
            presets[0]=host.getString(R.string.subtitle_off);
            for(short i=0;i<presets.length-1;i++)presets[i+1]=equalizer.getPresetName(i);
            if(presets.length==1){unavailable();return;}
            new TvDialog(host).setItems(presets,(d,w)->{
                try{
                    if(w>0)equalizer.usePreset((short)(w-1));
                    equalizer.setEnabled(w>0);
                }catch(RuntimeException e){unavailable();}
            }).show();
        }catch(RuntimeException e){unavailable();}
    }
    @Override public void onAudioSessionIdChanged(int id){releaseEffects();}
    @androidx.annotation.RequiresApi(28)
    private AudioEffect nightMode(int session){
        DynamicsProcessing processor=new DynamicsProcessing(session);
        try{
            processor.setLimiterAllChannelsTo(new DynamicsProcessing.Limiter(true,true,0,5f,120f,6f,-16f,3f));
            processor.setEnabled(true);
            return processor;
        }catch(RuntimeException ex){processor.release();throw ex;}
    }
    private void releaseEffects(){
        if(night!=null){night.release();night=null;}
        if(equalizer!=null){equalizer.release();equalizer=null;}
        if(volume!=null){volume.release();volume=null;}
    }
    void close(){
        generation++;background(false);player.removeListener(this);releaseEffects();
    }
}
