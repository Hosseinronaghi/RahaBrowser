package com.raha.browser.tv;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.view.PixelCopy;
import android.view.SurfaceView;
import android.view.View;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONObject;

/** One small frame at first render of a local video. No network or private media. */
final class HomePreviews {
    private static final java.util.concurrent.ExecutorService worker=Executors.newSingleThreadExecutor();
    private static final Handler ui=new Handler(Looper.getMainLooper());
    private static int epoch;
    private static File directory(Context context){return new File(context.getCacheDir(),"watch-frames");}
    private static File file(File dir,String url){
        return new File(dir,UUID.nameUUIDFromBytes(url.getBytes(StandardCharsets.UTF_8))+".jpg");
    }
    static void clear(Context context){
        epoch++;
        File dir=directory(context);
        worker.execute(()->{
            File[] files=dir.listFiles();
            if(files!=null)for(File f:files)f.delete();
        });
    }
    static void capture(Context context,String url,View surface){
        if(!url.startsWith("content://")&&!url.startsWith("file://"))return;
        if(!(surface instanceof SurfaceView view)||!view.getHolder().getSurface().isValid())return;
        var prefs=new AppSettings(context);
        if(!prefs.flag("thumbs",true)||!prefs.flag("player_resume",true)||!prefs.flag("show_watch",true))return;
        int token=epoch;
        File dir=directory(context);
        Bitmap bmp=Bitmap.createBitmap(256,144,Bitmap.Config.ARGB_8888);
        try{
            PixelCopy.request(view,bmp,status->{
                if(status!=PixelCopy.SUCCESS||token!=epoch){bmp.recycle();return;}
                worker.execute(()->{
                    try{
                        dir.mkdirs();
                        try(FileOutputStream stream=new FileOutputStream(file(dir,url))){
                            bmp.compress(Bitmap.CompressFormat.JPEG,74,stream);
                        }
                        File[] files=dir.listFiles();
                        if(files!=null&&files.length>12){
                            java.util.Arrays.sort(files,java.util.Comparator.comparingLong(File::lastModified));
                            for(int i=0;i<files.length-12;i++)files[i].delete();
                        }
                    }catch(Exception ignored){}finally{bmp.recycle();}
                });
            },ui);
        }catch(IllegalArgumentException ex){bmp.recycle();}
    }

    static void load(Context context,JSONArray watch,Consumer<JSONObject> render){
        File dir=directory(context);
        int token=epoch;
        worker.execute(()->{
            JSONObject frames=new JSONObject();
            for(int i=0;i<watch.length()&&i<6;i++)try{
                File f=file(dir,watch.getJSONObject(i).getString("url"));
                if(f.length()>0&&f.length()<64000){
                    byte[] data=java.nio.file.Files.readAllBytes(f.toPath());
                    frames.put(Integer.toString(i),Base64.encodeToString(data,Base64.NO_WRAP));
                }
            }catch(Exception ignored){}
            if(frames.length()>0)ui.post(()->{if(token==epoch)render.accept(frames);});
        });
    }
}
