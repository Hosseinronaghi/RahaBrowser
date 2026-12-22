package com.raha.browser.tv;

import java.io.*;
import java.util.concurrent.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import org.xmlpull.v1.XmlPullParser;
import okhttp3.*;

final class Guide {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final OkHttpClient client=new OkHttpClient.Builder().followRedirects(false).callTimeout(18,TimeUnit.SECONDS).build();
    private Future<?> task;
    void read(String url,String channel,java.util.function.Consumer<String> result){
        if(task!=null)task.cancel(true);
        client.dispatcher().cancelAll();
        task=worker.submit(()->{
            StringBuilder output=new StringBuilder();
            try(Response response=client.newCall(new Request.Builder().url(url).build()).execute()){
                if(!response.isSuccessful()||response.body()==null)throw new IOException();
                BufferedInputStream stream=new BufferedInputStream(response.body().byteStream());
                stream.mark(2);
                boolean gzip=stream.read()==31&&stream.read()==139;
                stream.reset();
                InputStream input=gzip?new java.util.zip.GZIPInputStream(stream):stream;
                XmlPullParser xml=android.util.Xml.newPullParser();
                xml.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL,false);
                xml.setInput(new FilterInputStream(input){
                    int left=24*1024*1024;
                    public int read(byte[] b,int off,int len)throws IOException{
                        if(left<=0)throw new IOException();
                        int n=super.read(b,off,Math.min(len,left));if(n>0)left-=n;return n;
                    }
                    public int read()throws IOException{if(--left<0)throw new IOException();return super.read();}
                },null);
                String at=null;int count=0;
                DateTimeFormatter format=DateTimeFormatter.ofPattern("yyyyMMddHHmmss Z",java.util.Locale.ROOT);
                for(int event=xml.next();event!=XmlPullParser.END_DOCUMENT&&count<6;event=xml.next()){
                    if(Thread.currentThread().isInterrupted())return;
                    if(event==XmlPullParser.END_TAG&&"programme".equals(xml.getName()))at=null;
                    if(event!=XmlPullParser.START_TAG)continue;
                    if("programme".equals(xml.getName())&&channel.equals(xml.getAttributeValue(null,"channel"))){
                        try{
                            var start=OffsetDateTime.parse(xml.getAttributeValue(null,"start"),format);
                            var stop=OffsetDateTime.parse(xml.getAttributeValue(null,"stop"),format);
                            if(stop.toInstant().isAfter(Instant.now()))at=start.atZoneSameInstant(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm"));
                        }catch(RuntimeException ignored){at=null;}
                    }else if(at!=null&&"title".equals(xml.getName())){
                        String title=xml.nextText();
                        output.append(at).append("   ").append(title,0,Math.min(title.length(),180)).append('\n');
                        count++;at=null;
                    }
                }
            }catch(Exception ignored){}
            if(!Thread.currentThread().isInterrupted())result.accept(output.toString());
        });
    }
    void close(){worker.shutdownNow();client.dispatcher().cancelAll();}
}
