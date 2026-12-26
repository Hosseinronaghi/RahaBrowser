package com.raha.browser.tv;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.widget.ImageView;
import android.widget.Toast;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.function.Consumer;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.qrcode.QRCodeWriter;

/** One short-lived local session. The capability is in the URL fragment, never the request path. */
final class PhoneLink {
    private final Activity host;
    private final Consumer<String> open;
    private final Runnable back,play;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private volatile ServerSocket server;
    private volatile boolean closed,approved;
    private final String token=UUID.randomUUID().toString();
    private AlertDialog qr,confirm;
    private volatile InetAddress peer;

    PhoneLink(Activity host,Consumer<String> open,Runnable back,Runnable play){
        this.host=host;this.open=open;this.back=back;this.play=play;
    }
    boolean connected(){return approved&&!closed;}
    void close(){
        closed=true;
        ui.removeCallbacksAndMessages(null);
        try{if(server!=null)server.close();}catch(IOException ignored){}
        if(qr!=null)qr.dismiss();
        if(confirm!=null)confirm.dismiss();
        if(!host.isDestroyed()){
            android.view.View v=host.findViewById(R.id.pairPhone);
            v.setActivated(false);v.setContentDescription(host.getString(R.string.pair_phone));
        }
    }
    void open(){
        ui.postDelayed(this::close,120000);
        new Thread(this::listen,"RahaPair").start();
    }
    private void listen(){
        try{
            android.net.ConnectivityManager cm=host.getSystemService(android.net.ConnectivityManager.class);
            var network=cm.getActiveNetwork();
            var caps=cm.getNetworkCapabilities(network);
            if(caps==null||!(caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)||caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)))throw new IOException();
            InetAddress local=null;
            for(var link:cm.getLinkProperties(network).getLinkAddresses()){
                if(link.getAddress() instanceof Inet4Address&&link.getAddress().isSiteLocalAddress()){local=link.getAddress();break;}
            }
            if(local==null)throw new IOException();
            try(ServerSocket sock=new ServerSocket(0,3,local)){
                server=sock;
                if(closed)return;
                String address="http://"+local.getHostAddress()+":"+sock.getLocalPort()+"/#"+token;
                var matrix=new QRCodeWriter().encode(address,BarcodeFormat.QR_CODE,440,440);
                int[] pixels=new int[440*440];
                for(int i=0;i<pixels.length;i++)pixels[i]=matrix.get(i%440,i/440)?0xff071426:0xffffffff;
                Bitmap bitmap=Bitmap.createBitmap(pixels,440,440,Bitmap.Config.ARGB_8888);
                ui.post(()->{
                    if(closed||host.isFinishing())return;
                    ImageView view=new ImageView(host);view.setImageBitmap(bitmap);view.setAdjustViewBounds(true);
                    view.setMaxHeight(host.getResources().getDisplayMetrics().heightPixels/2);
                    qr=new TvDialog(host).setTitle(R.string.pair_phone).setMessage(R.string.pair_help)
                        .setView(view).setNegativeButton(android.R.string.cancel,(d,i)->close()).create();
                    qr.setOnCancelListener(d->close());qr.show();
                });
                while(!closed){
                    try(Socket client=sock.accept()){
                        client.setSoTimeout(1800);
                        if(peer==null||peer.equals(client.getInetAddress()))serve(client);
                    }catch(IOException|IllegalArgumentException ignored){}
                }
            }
        }catch(Exception e){ui.post(()->{if(!closed){close();Toast.makeText(host,R.string.pair_fail,Toast.LENGTH_LONG).show();}});}
    }
    private void serve(Socket socket)throws IOException{
        InputStream in=new BufferedInputStream(socket.getInputStream());
        StringBuilder headers=new StringBuilder();
        while(headers.length()<8192){
            int c=in.read();if(c<0)return;
            headers.append((char)c);
            if(c==10&&headers.length()>=4&&headers.substring(headers.length()-4).equals("\r\n\r\n"))break;
        }
        String raw=headers.toString();
        if(!raw.endsWith("\r\n\r\n"))return;
        String reply=PAGE;
        if(raw.startsWith("POST / HTTP/1.")){
            int size=0;boolean valid=false;
            for(String line:raw.split("\r\n")){
                if(line.regionMatches(true,0,"Content-Length:",0,15))size=Integer.parseInt(line.substring(15).trim());
                if(line.equalsIgnoreCase("X-Raha: "+token))valid=true;
            }
            if(!valid||size<1||size>8192)return;
            byte[] bytes=new byte[size];new DataInputStream(in).readFully(bytes);
            String data=new String(bytes,StandardCharsets.UTF_8);
            if(!approved){
                if(peer==null&&data.equals("pair")){
                    peer=socket.getInetAddress();
                    ui.post(()->{
                        if(closed)return;
                        confirm=new TvDialog(host).setMessage(host.getString(R.string.pair_confirm)+"\n"+peer.getHostAddress())
                            .setPositiveButton(android.R.string.ok,(d,i)->{
                                approved=true;qr.dismiss();ui.removeCallbacksAndMessages(null);
                                ui.postDelayed(this::close,600000);
                                android.view.View v=host.findViewById(R.id.pairPhone);
                                v.setActivated(true);v.setContentDescription(host.getString(R.string.disconnect));
                                Toast.makeText(host,R.string.pair_ready,Toast.LENGTH_LONG).show();
                            }).setNegativeButton(android.R.string.cancel,(d,i)->close()).create();
                        confirm.setOnCancelListener(d->close());confirm.show();
                    });
                }
                reply="wait";
            }else{
                ui.post(()->{
                    if(!connected())return;
                    if(data.startsWith("open:"))open.accept(data.substring(5));
                    if(data.equals("back"))back.run();
                    if(data.equals("play"))play.run();
                    if(data.equals("close"))close();
                });
                reply="ok";
            }
        }else if(!raw.startsWith("GET / HTTP/1."))return;
        byte[] body=reply.getBytes(StandardCharsets.UTF_8);
        OutputStream out=socket.getOutputStream();
        out.write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nCache-Control: no-store\r\nX-Frame-Options: DENY\r\nConnection: close\r\nContent-Length: "+body.length+"\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
        out.write(body);out.flush();
    }
    private static final String PAGE="""
        <!DOCTYPE html><meta name="viewport" content="width=device-width, initial-scale=1">
        <title>Raha TV</title><style>body{font:17px system-ui;background:#0d1521;color:white;margin:8vw}
        input,button{padding:14px;border:0;border-radius:14px;font:inherit;margin:5px 0;box-sizing:border-box;width:100%}
        button{background:#51e2cd;color:#0d1521}button+button{background:#22344a;color:white}</style>
        <h2>Raha TV</h2><p id="statusText"></p><form><input dir="auto" placeholder="Search / نشانی" required maxlength="2048">
        <button>Send · ارسال</button></form>
        <button onclick="send('play')">Play / Pause · پخش و مکث</button>
        <button onclick="send('back')">Back · بازگشت</button>
        <button onclick="send('close')">Disconnect · قطع اتصال</button>
        <script>
        const token=location.hash.slice(1);history.replaceState(null,'','/');
        async function send(data){
          try{
            const resp=await fetch('/',{method:'POST',headers:{'X-Raha':token},body:data});
            const waiting=await resp.text()==='wait';
            statusText.textContent=waiting?'Confirm on TV · تأیید روی تلویزیون':data==='close'?'Disconnected · قطع شد':'Connected · متصل';
            if(waiting)setTimeout(()=>send('pair'),1800);
          }catch(e){statusText.textContent='Disconnected · قطع شد'}
        }
        document.querySelector('form').onsubmit=e=>{e.preventDefault();send('open:'+document.querySelector('input').value)};
        send('pair');
        </script>
        """;
}
