package com.raha.browser.tv;

import android.content.Context;
import android.net.Uri;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.okhttp.OkHttpDataSource;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import okhttp3.OkHttpClient;
import okhttp3.Request;

/** Scope credentials to the initial stream origin, including redirects/segments/subtitles. */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class StreamingDataSource {
    static DefaultDataSource.Factory create(Context context,String url,String userAgent,Map<String,String> headers){
        Uri origin=Uri.parse(url);
        Map<String,String> safe=new HashMap<>();
        headers.forEach((key,value)->{if(key!=null&&value!=null&&!key.contains("\r")&&!key.contains("\n")&&!value.contains("\r")&&!value.contains("\n"))safe.put(key,value);});
        OkHttpClient client=new OkHttpClient.Builder().connectTimeout(20,TimeUnit.SECONDS).readTimeout(30,TimeUnit.SECONDS)
            .followSslRedirects(false).addNetworkInterceptor(chain->{
                Request request=chain.request();
                boolean same=origin.getHost()!=null&&origin.getHost().equalsIgnoreCase(request.url().host())&&origin.getScheme().equalsIgnoreCase(request.url().scheme())
                    &&(origin.getPort()==-1?("https".equals(origin.getScheme())?443:80):origin.getPort())==request.url().port();
                if(!same)request=request.newBuilder().removeHeader("Cookie").removeHeader("Authorization").removeHeader("Proxy-Authorization").removeHeader("Referer").removeHeader("Origin").build();
                return chain.proceed(request);
            }).build();
        return new DefaultDataSource.Factory(context,new OkHttpDataSource.Factory(client).setUserAgent(userAgent).setDefaultRequestProperties(safe));
    }
}
