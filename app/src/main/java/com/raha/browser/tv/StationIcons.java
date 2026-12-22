package com.raha.browser.tv;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.widget.TextView;
import java.util.concurrent.*;
import okhttp3.*;

final class StationIcons {
    private final android.util.LruCache<String,Bitmap> cache=new android.util.LruCache<>(32);
    private final ThreadPoolExecutor worker=new ThreadPoolExecutor(2,2,10,TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(12),new ThreadPoolExecutor.DiscardOldestPolicy());
    private final OkHttpClient client=new OkHttpClient.Builder().followRedirects(false).callTimeout(5,TimeUnit.SECONDS).build();
    void bind(TextView row,String url){
        row.setTag(url);row.setCompoundDrawablesRelative(null,null,null,null);
        if(!url.startsWith("https://")||url.length()>2048)return;
        Bitmap cached=cache.get(url);
        if(cached!=null){show(row,cached);return;}
        worker.execute(()->{

            try(Response response=client.newCall(new Request.Builder().url(url).build()).execute()){
                if(!response.isSuccessful()||response.body()==null)return;
                byte[] bytes=response.peekBody(262145).bytes();
                if(bytes.length>262144)return;
                BitmapFactory.Options options=new BitmapFactory.Options();options.inJustDecodeBounds=true;
                BitmapFactory.decodeByteArray(bytes,0,bytes.length,options);
                int max=Math.max(options.outWidth,options.outHeight);
                if(max<=0||max>4096)return;
                options.inJustDecodeBounds=false;options.inSampleSize=1;
                while(max/options.inSampleSize>96)options.inSampleSize*=2;
                Bitmap image=BitmapFactory.decodeByteArray(bytes,0,bytes.length,options);
                if(image!=null){cache.put(url,image);row.post(()->{if(url.equals(row.getTag()))show(row,image);});}
            }catch(Exception ignored){}
        });
    }
    private void show(TextView row,Bitmap image){
        BitmapDrawable icon=new BitmapDrawable(row.getResources(),image);
        int size=(int)(26*row.getResources().getDisplayMetrics().density);
        icon.setBounds(0,0,size,size);
        row.setCompoundDrawablePadding(size/3);
        row.setCompoundDrawablesRelative(icon,null,null,null);
    }
    void close(){worker.shutdownNow();client.dispatcher().cancelAll();cache.evictAll();}
}
