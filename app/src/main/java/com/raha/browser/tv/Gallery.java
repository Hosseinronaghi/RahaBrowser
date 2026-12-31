package com.raha.browser.tv;

import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import androidx.media3.common.*;
import androidx.media3.exoplayer.ExoPlayer;
import java.util.*;
import java.util.concurrent.ExecutorService;

@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
final class Gallery {
    private final PlayerActivity host;
    private final ImageView image;
    private final LinearLayout bar;
    private final TextView label;
    private final Button slides;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable advance=()->step(1);
    private final Runnable hide=()->hideBar();
    private final List<String> photos;
    private final ExecutorService worker;
    private ExoPlayer music;
    private boolean playing,started,resumeMusic;
    private int index,degrees;
    private volatile int generation;
    private float zoom=1;
    private int delay;
    private String details="";
    private String t(String fa,String en){return host.tr(fa,en);}
    Gallery(PlayerActivity host,String url,ExecutorService worker){
        this.host=host;this.worker=worker;
        var all=host.getIntent().getStringArrayListExtra("photos");
        photos=all==null||all.isEmpty()?List.of(url):all;
        index=Math.max(0,Math.min(photos.size()-1,host.getIntent().getIntExtra("photo",0)));
        delay=new AppSettings(host).number("slides_ms",5000);
        FrameLayout root=new FrameLayout(host);
        root.setBackgroundColor(Color.BLACK);
        image=new ImageView(host);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setOnClickListener(v->{if(barVisible())hideBar();else reveal();});
        root.addView(image,new FrameLayout.LayoutParams(-1,-1));
        bar=new LinearLayout(host);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        bar.setBackgroundColor(0xcc111b28);bar.setGravity(Gravity.CENTER);
        button(host.getString(R.string.back),host::finish);
        label=new TextView(host);label.setGravity(Gravity.CENTER);label.setTextColor(Color.WHITE);
        bar.addView(label,new LinearLayout.LayoutParams(0,-2,1));
        button("‹",()->step(-1));
        slides=button(host.getString(R.string.slideshow),this::toggle);
        button("›",()->step(1));
        button("−",()->zoom(-.5f));button("+",()->zoom(.5f));
        button("↻",this::rotate);button(t("بیشتر","More"),this::menu);
        root.addView(bar,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));
        host.setContentView(root);FontManager.apply(host,root);
        new androidx.core.view.WindowInsetsControllerCompat(host.getWindow(),root)
            .hide(androidx.core.view.WindowInsetsCompat.Type.systemBars());
        slides.requestFocus();step(0);reveal();
    }
    private Button button(String title,Runnable action){
        Button b=new Button(host);
        b.setMinWidth(0);b.setMinimumWidth((int)(48*host.getResources().getDisplayMetrics().density));
        b.setText(title);b.setAllCaps(false);
        b.setOnClickListener(v->{reveal();action.run();});
        bar.addView(b);return b;
    }

    private void menu(){
        new TvDialog(host).setItems(new String[]{t("اطلاعات عکس","Photo details"),
            t("فاصلهٔ نمایش","Slide interval")+" · "+delay/1000+" s",
            t("انتخاب موسیقی","Choose music"),t("قطع موسیقی","Stop music"),
            t("بازنشانی تصویر","Reset view")},(d,i)->{
            switch(i){
                case 0 -> new TvDialog(host).setMessage(details).setPositiveButton(android.R.string.ok,null).show();
                case 1 -> new TvDialog(host).setItems(new String[]{"3 s","5 s","10 s","15 s","30 s"},(dialog,w)->{
                    delay=new int[]{3,5,10,15,30}[w]*1000;new AppSettings(host).put("slides_ms",delay);schedule();
                }).show();
                case 2 -> host.pickMusic();
                case 3 -> {if(music!=null)music.stop();resumeMusic=false;}
                case 4 -> reset();
            }
        }).show();
    }
    void music(Uri uri){
        if(uri==null)return;
        if(music==null){
            music=new ExoPlayer.Builder(host).build();
            music.setAudioAttributes(AudioAttributes.DEFAULT,true);
            music.setHandleAudioBecomingNoisy(true);
            music.setRepeatMode(Player.REPEAT_MODE_ONE);
            music.addListener(new Player.Listener(){
                @Override public void onPlayerError(PlaybackException e){Toast.makeText(host,R.string.no_media,Toast.LENGTH_SHORT).show();}
            });
        }
        music.setMediaItem(MediaItem.fromUri(uri));music.prepare();music.play();
    }
    private boolean barVisible(){return bar.getVisibility()==View.VISIBLE;}
    private void hideBar(){bar.setVisibility(View.GONE);}
    private void reveal(){
        if(!barVisible()){bar.setVisibility(View.VISIBLE);slides.requestFocus();}
        handler.removeCallbacks(hide);handler.postDelayed(hide,4000);
    }
    private void toggle(){
        playing=!playing;
        image.setKeepScreenOn(playing);
        slides.setText(playing?R.string.pause_slides:R.string.slideshow);
        schedule();
    }
    private void schedule(){
        handler.removeCallbacks(advance);
        if(playing&&started&&photos.size()>1)handler.postDelayed(advance,delay);
    }
    private void reset(){degrees=0;zoom=1;image.setTranslationX(0);image.setTranslationY(0);transform();}
    private void rotate(){degrees=(degrees+90)%360;transform();}
    private void zoom(float step){
        if(playing)toggle();
        zoom=Math.max(1,Math.min(6,zoom+step));
        if(zoom==1){image.setTranslationX(0);image.setTranslationY(0);}
        transform();
    }
    private void transform(){
        image.setRotation(degrees);
        float scale=zoom;
        var d=image.getDrawable();
        if(degrees%180!=0&&d!=null&&image.getHeight()>0){
            float w=image.getWidth(),h=image.getHeight();
            float x=d.getIntrinsicWidth(),y=d.getIntrinsicHeight();
            scale*=Math.min(w/y,h/x)/Math.min(w/x,h/y);
        }
        image.setScaleX(scale);image.setScaleY(scale);
    }
    boolean key(KeyEvent e){
        if(e.getAction()!=KeyEvent.ACTION_DOWN)return false;
        int k=e.getKeyCode();
        if(k==KeyEvent.KEYCODE_MEDIA_NEXT||k==KeyEvent.KEYCODE_MEDIA_PREVIOUS){step(k==KeyEvent.KEYCODE_MEDIA_NEXT?1:-1);return true;}
        if(k==KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE){toggle();return true;}
        if(barVisible()){reveal();return false;}
        if(k==KeyEvent.KEYCODE_DPAD_CENTER||k==KeyEvent.KEYCODE_ENTER||k==KeyEvent.KEYCODE_MENU){reveal();return true;}
        if(k<19||k>22)return false;
        if(zoom<=1){if(k==21||k==22)step(k==21?-1:1);else reveal();return true;}
        float x=image.getWidth()*(zoom-1)/2,y=image.getHeight()*(zoom-1)/2;
        image.setTranslationX(Math.min(x,Math.max(-x,image.getTranslationX()+(k==21?70:k==22?-70:0))));
        image.setTranslationY(Math.min(y,Math.max(-y,image.getTranslationY()+(k==19?70:k==20?-70:0))));
        return true;
    }

    private void step(int delta){
        index=Math.floorMod(index+delta,photos.size());
        reset();schedule();
        label.setText(host.getString(R.string.photo_count,index+1,photos.size()));
        int token=++generation;
        Uri uri=Uri.parse(photos.get(index));
        details="";
        worker.execute(()->{
            if(token!=generation)return;
            try{
                var resolver=host.getContentResolver();
                var options=new BitmapFactory.Options();options.inJustDecodeBounds=true;
                try(var in=resolver.openInputStream(uri)){BitmapFactory.decodeStream(in,null,options);}
                int w=options.outWidth,h=options.outHeight;
                if(w<=0||h<=0)throw new java.io.IOException();
                String name=uri.getLastPathSegment();
                long bytes=-1;
                if("content".equals(uri.getScheme())){
                    try(var cursor=resolver.query(uri,new String[]{"_display_name","_size"},null,null,null)){
                        if(cursor!=null&&cursor.moveToFirst()){name=cursor.getString(0);bytes=cursor.getLong(1);}
                    }catch(Exception ignored){}
                }else if(uri.getPath()!=null)bytes=new java.io.File(uri.getPath()).length();
                String info=name+"\n"+w+" × "+h+" · "+options.outMimeType+(bytes>0?"\n"+android.text.format.Formatter.formatFileSize(host,bytes):"");
                options.inSampleSize=1;
                while((long)(w/options.inSampleSize)*(h/options.inSampleSize)>4_200_000L||Math.max(w,h)/options.inSampleSize>4096)options.inSampleSize*=2;
                options.inJustDecodeBounds=false;
                Bitmap bitmap;
                if(Build.VERSION.SDK_INT>=28){
                    ImageDecoder.Source src="file".equals(uri.getScheme())?ImageDecoder.createSource(new java.io.File(uri.getPath())):ImageDecoder.createSource(resolver,uri);
                    bitmap=ImageDecoder.decodeBitmap(src,(decoder,meta,source)->decoder.setTargetSampleSize(options.inSampleSize));
                }else try(var in=resolver.openInputStream(uri)){bitmap=BitmapFactory.decodeStream(in,null,options);}
                if(bitmap==null)throw new java.io.IOException();
                host.runOnUiThread(()->{
                    if(token!=generation){bitmap.recycle();return;}
                    details=info;image.setImageBitmap(bitmap);transform();
                });
            }catch(Exception e){
                host.runOnUiThread(()->{
                    if(token==generation){image.setImageDrawable(null);Toast.makeText(host,R.string.no_media,Toast.LENGTH_SHORT).show();}
                });
            }
        });
    }
    void start(){started=true;schedule();if(music!=null&&resumeMusic)music.play();resumeMusic=false;}
    void stop(){started=false;schedule();if(music!=null){resumeMusic=music.getPlayWhenReady();music.pause();}}
    void close(){generation++;handler.removeCallbacksAndMessages(null);if(music!=null)music.release();}
}
