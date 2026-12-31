package com.raha.browser.tv;

import android.net.Uri;
import android.widget.*;
import androidx.media3.common.*;
import androidx.media3.common.text.Cue;
import java.util.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;

@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
final class CaptionDesk {
    private final PlayerActivity host;
    private final Player player;
    private final RatioPlayerView view;
    private final ExecutorService worker;
    private final AppSettings prefs;
    private final Slot[] slots={new Slot(),new Slot()};
    private int selected;
    private String key,last;
    private boolean active;
    private static final class Slot {
        int generation,choice;
        boolean normalize;
        byte[] source;
        CaptionEngine.Decoded decoded;
        CaptionEngine.Track track;
        long first=-1,video;
    }
    CaptionDesk(PlayerActivity host,Player player,RatioPlayerView view,ExecutorService worker,AppSettings prefs){
        this.host=host;this.player=player;this.view=view;this.worker=worker;this.prefs=prefs;
    }
    private String t(String fa,String en){return host.tr(fa,en);}
    private void toast(String text){Toast.makeText(host,text,Toast.LENGTH_SHORT).show();}
    private void failed(){toast(host.getString(R.string.subtitle_load_failed));}
    void clear(){
        active=false;
        view.removeCallbacks(tick);
        for(int i=0;i<2;i++){slots[i].generation++;slots[i]=new Slot();}
        selected=0;last=null;
        view.render(Collections.emptyList());
    }
    void movie(String url){
        clear();
        key=host.getIntent().getBooleanExtra("private",false)?null:"cap_"+UUID.nameUUIDFromBytes(url.getBytes(StandardCharsets.UTF_8));
    }
    void nativeCues(List<Cue> cues){if(!active)view.render(cues);}
    private final Runnable tick=new Runnable(){
        public void run(){
            if(!active||host.isDestroyed())return;
            long pos=player.getCurrentPosition();
            String text="";
            for(Slot s:slots)if(s.track!=null){
                String value=s.track.display(pos);
                if(!value.isEmpty())text+=(text.isEmpty()?"":"\n")+value;
            }
            if(!text.equals(last)){
                last=text;
                view.render(text.isEmpty()?Collections.emptyList():List.of(new Cue.Builder().setText(text).build()));
            }
            view.postDelayed(this,player.isPlaying()?70:200);
        }
    };
    void refresh(){last=null;}
    void select(int index){selected=index;}
    void read(Uri uri){
        int index=selected;
        Slot s=slots[index];
        int token=++s.generation;
        String id=key+"_"+index;
        int choice=key==null?0:prefs.number(id+"code",0);
        boolean normalize=key!=null&&prefs.flag(id+"norm",false);
        worker.execute(()->{
            try(InputStream in=host.getContentResolver().openInputStream(uri)){
                ByteArrayOutputStream out=new ByteArrayOutputStream();
                byte[] buf=new byte[8192];int n;
                while((n=in.read(buf))!=-1){
                    if(out.size()+n>4_000_000)throw new IOException();
                    out.write(buf,0,n);
                }
                decode(s,token,out.toByteArray(),choice,normalize,false,index,id);
            }catch(Exception e){host.runOnUiThread(()->{if(valid(s,token))failed();});}
        });
    }
    private boolean valid(Slot s,int token){return !host.isDestroyed()&&!host.isFinishing()&&token==s.generation;}
    private void change(Slot s,int choice,boolean norm){
        int token=++s.generation,index=selected;
        byte[] bytes=s.source;
        String id=key+"_"+index;
        worker.execute(()->decode(s,token,bytes,choice,norm,true,index,id));
    }
    private void decode(Slot s,int token,byte[] bytes,int choice,boolean norm,boolean preview,int index,String id){
        try{
            var decoded=CaptionEngine.decode(bytes,choice,norm);
            var track=new CaptionEngine.Track(CaptionEngine.parse(decoded.text()));
            if(track.lines.isEmpty())throw new IOException();
            host.runOnUiThread(()->{
                if(!valid(s,token))return;
                Runnable accept=()->{
                    if(!valid(s,token))return;
                    if(key!=null){
                        track.scale=prefs.decimal(id+"rate",1);
                        track.offset=prefs.number(id+"offset",0);
                        prefs.put(id+"code",choice);prefs.put(id+"norm",norm);
                    }else if(s.track!=null){track.scale=s.track.scale;track.offset=s.track.offset;}
                    s.track=track;s.choice=choice;s.normalize=norm;s.source=bytes;s.decoded=decoded;s.first=-1;
                    active=true;last=null;
                    player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT,true).build());
                    view.removeCallbacks(tick);tick.run();
                    toast(host.getString(R.string.subtitle_loaded)+" · "+decoded.charset());
                };
                if(!preview){accept.run();return;}
                StringBuilder sample=new StringBuilder();
                for(int i=0;i<Math.min(3,track.lines.size());i++)sample.append(track.lines.get(i).value()).append('\n');
                new TvDialog(host).setTitle(decoded.charset()).setMessage(sample.toString())
                    .setPositiveButton(android.R.string.ok,(d,w)->accept.run()).setNegativeButton(android.R.string.cancel,null).show();
            });
        }catch(Exception e){host.runOnUiThread(()->{if(valid(s,token))failed();});}
    }

    void tools(int index){
        selected=index;
        Slot s=slots[index];
        if(s.track==null){host.pickSubtitle();return;}
        String[] actions={
            t("کدگذاری","Encoding")+" · "+s.decoded.charset(),
            t("یکسان‌سازی ی و ک","Persian letters")+(s.normalize?" ✓":""),
            t("زمان‌بندی","Timing")+" · "+s.track.offset+" ms",
            t("تبدیل نرخ فریم","Convert FPS")+" · "+String.format(Locale.ROOT,"%.4f×",s.track.scale),
            t("جستجوی دیالوگ","Find dialogue"),
            s.first<0?t("همگام‌سازی: نقطهٔ اول","Sync: first point"):t("همگام‌سازی: نقطهٔ دوم","Sync: second point"),
            t("ذخیرهٔ نسخهٔ UTF-8","Save UTF-8 copy"),
            t("بازنشانی","Reset"),
            host.getString(R.string.add_subtitle),
            host.getString(R.string.subtitle_off)};
        new TvDialog(host).setTitle(t("زیرنویس ","Subtitle ")+(index+1)).setItems(actions,(d,i)->{
            switch(i){
                case 0 -> {
                    String[] charsets=CaptionEngine.CHARSETS.clone();
                    charsets[0]=host.getString(R.string.quality_auto);
                    new TvDialog(host).setTitle(actions[0]).setSingleChoiceItems(charsets,s.choice,(dialog,w)->{
                        dialog.dismiss();change(s,w,s.normalize);
                    }).show();
                }
                case 1 -> change(s,s.choice,!s.normalize);
                case 2 -> timing();
                case 3 -> fps(s,0);
                case 4,5 -> search(s,i==5);
                case 6 -> host.saveCopy(s.decoded.text());
                case 7 -> {s.track.offset=0;s.track.scale=1;s.first=-1;remember(s);change(s,0,false);}
                case 8 -> host.pickSubtitle();
                case 9 -> {
                    s.generation++;slots[index]=new Slot();
                    if(slots[1-index].track==null)clear();
                }
            }
        }).show();
    }
    private void remember(Slot s){
        if(key!=null){
            String id=key+"_"+(s==slots[0]?0:1);
            prefs.put(id+"rate",(float)s.track.scale);prefs.put(id+"offset",(int)s.track.offset);
        }
    }
    void timing(){
        Slot s=slots[selected];
        if(s.track==null){s=slots[1-selected];if(s.track==null){host.pickSubtitle();return;}}
        Slot target=s;
        new TvDialog(host).setTitle(host.getString(R.string.subtitle_timing)+" · "+s.track.offset+" ms")
            .setItems(new String[]{"−1 s","−500 ms","−100 ms","0","+100 ms","+500 ms","+1 s"},(d,i)->{
                target.track.offset=i==3?0:target.track.offset+new int[]{-1000,-500,-100,0,100,500,1000}[i];
                remember(target);toast(target.track.offset+" ms");
            }).show();
    }
    private void fps(Slot s,double original){
        double[] rates={23.976,24,25,29.97,30,50,60};
        new TvDialog(host).setTitle(original==0?t("فریم زیرنویس","Subtitle FPS"):t("فریم فیلم","Video FPS"))
            .setItems(new String[]{"23.976","24","25","29.97","30","50","60"},(d,w)->{
                if(original==0)fps(s,rates[w]);
                else{s.track.scale=original/rates[w];remember(s);}
            }).show();
    }

    private void search(Slot s,boolean sync){
        long position=player.getCurrentPosition();
        boolean play=player.getPlayWhenReady();
        if(sync)player.pause();
        Runnable resume=()->{if(sync&&play)player.play();};
        EditText query=new EditText(host);
        query.setSingleLine();
        new TvDialog(host).setTitle(sync?t("دیالوگ همین لحظه","Line at this moment"):t("جستجوی دیالوگ","Search"))
            .setView(query).setOnCancelListener(d->resume.run()).setPositiveButton(android.R.string.ok,(dialog,w)->{
                String needle=query.getText().toString().trim().toLowerCase(Locale.ROOT);
                var track=s.track;
                int token=s.generation;
                worker.execute(()->{
                    List<CaptionEngine.Line> found=new ArrayList<>();
                    List<String> labels=new ArrayList<>();
                    for(var line:track.lines){
                        if(!line.value().toLowerCase(Locale.ROOT).contains(needle))continue;
                        found.add(line);
                        labels.add((line.start()/1000)+"s  "+line.value());
                        if(found.size()==300)break;
                    }
                    host.runOnUiThread(()->{
                        if(!valid(s,token))return;
                        if(found.isEmpty()){toast(t("پیدا نشد","No results"));resume.run();return;}
                        new TvDialog(host).setOnCancelListener(d->resume.run()).setItems(labels.toArray(new String[0]),(d,i)->{
                            long at=found.get(i).start();
                            if(!sync){if(player.isCurrentMediaItemSeekable())player.seekTo(Math.max(0,track.at(at)));}
                            else if(s.first<0){s.first=at;s.video=position;toast(t("نقطهٔ اول ثبت شد","First point saved"));}
                            else if(track.sync(s.first,s.video,at,position)){remember(s);s.first=-1;toast(t("هماهنگ شد","Synchronized"));}
                            else toast(t("دو نقطهٔ متفاوت انتخاب کن","Choose two distinct matching lines"));
                            resume.run();
                        }).show();
                    });
                });
            }).show();
    }
}
