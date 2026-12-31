package com.raha.browser.tv;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.*;
import java.util.*;
import java.util.regex.*;

/** Offline, non-destructive text decoding. A manual choice never runs heuristic repair. */
final class CaptionEngine {
    static final String[] CHARSETS={"Auto","UTF-8","UTF-16LE","UTF-16BE","windows-1256","ISO-8859-6",
        "windows-1252","windows-1251","windows-1254","ISO-8859-1"};
    record Decoded(String charset,String text){}
    static Decoded decode(byte[] data,int choice,boolean normalize) throws CharacterCodingException {
        String charset=CHARSETS[choice];
        String text=null;
        if(choice==0){
            charset=detect(data);
            if(charset==null){
                try{
                    text=StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data)).toString();
                    charset="UTF-8";
                }catch(CharacterCodingException ignored){charset=legacy(data);}
            }
        }
        if(text==null)text=new String(data,Charset.forName(charset));
        if(text.startsWith("\ufeff"))text=text.substring(1);
        if(choice==0 && noise(text)>=2){
            for(String broken:new String[]{"windows-1252","ISO-8859-1","windows-1256"}){
                try {
                    ByteBuffer original=Charset.forName(broken).newEncoder().encode(CharBuffer.wrap(text));
                    for(String dest:new String[]{"UTF-8","windows-1256"}){
                        try {
                            String fixed=Charset.forName(dest).newDecoder().decode(original.duplicate()).toString();
                            if(arabic(fixed)>=3 && noise(fixed)<noise(text) && (dest.equals("UTF-8")||(arabic(text)==0&&noise(text)>=3))){
                                text=fixed; charset+=" → "+dest;break;
                            }
                        } catch(CharacterCodingException ignored){}
                    }
                    if(noise(text)<2)break;
                }catch(CharacterCodingException|UnsupportedCharsetException ignored){}
            }
        }
        if(normalize)text=text.replace('ي','ی').replace('ك','ک');
        return new Decoded(charset,text.replace("\r\n","\n").replace('\r','\n'));
    }
    private static String detect(byte[] b){
        if(b.length>=2){
            if(b[0]==-1&&b[1]==-2)return "UTF-16LE";
            if(b[0]==-2&&b[1]==-1)return "UTF-16BE";
        }
        int even=0,odd=0,n=Math.min(4096,b.length);
        for(int i=0;i<n;i++)if(b[i]==0){if(i%2==0)even++;else odd++;}
        if(odd>n/10&&odd>even*4)return "UTF-16LE";
        if(even>n/10&&even>odd*4)return "UTF-16BE";
        return null;
    }
    private static String legacy(byte[] b){
        int best=Integer.MIN_VALUE;
        String name="windows-1256";
        for(int i=4;i<=8;i++){
            if(!Charset.isSupported(CHARSETS[i]))continue;
            String s=new String(b,0,Math.min(16384,b.length),Charset.forName(CHARSETS[i]));
            int score=i==4?2:0;
            for(int k=0;k<s.length();k++){
                char c=s.charAt(k);
                if(c<128)continue;
                if(c=='\ufffd'||Character.isISOControl(c))score-=12;
                else if("ایروندکتهسملبشپگچژحفزطجقخعثضصأيوة".indexOf(c)>=0)score+=4;
                else if("оеаинтсрвлкмдпуяыьгзбчйхжшюцщэф".indexOf(c)>=0)score+=3;
                else if("ğıİşŞĞ".indexOf(c)>=0)score+=4;
                else if(c<256&&Character.isLetter(c))score+=1;
                else score--;
            }
            if(i==6&&s.matches("(?s).*?[a-zA-Z][À-ÿ][a-zA-Z].*"))score+=7;
            if(score>best){best=score;name=CHARSETS[i];}
        }
        return name;
    }
    private static int noise(String s){int n=0;for(int i=0;i<s.length();i++)if("ØÙÚÛÃÂÓáÇãطظ".indexOf(s.charAt(i))>=0)n++;return n;}
    private static int arabic(String s){int n=0;for(int i=0;i<s.length();i++)if(s.charAt(i)>='\u0621'&&s.charAt(i)<='\u06ff')n++;return n;}

    record Line(long start,long end,String value){}
    private static final String CLOCK="((?:\\d{1,3}:)?\\d{1,2}:\\d{2}[.,]\\d{1,3})";
    private static final Pattern RANGE=Pattern.compile("^\\s*"+CLOCK+"\\s*-->\\s*"+CLOCK);
    private static long time(String clock){
        String[] fields=clock.replace(',','.').split(":");
        long ms=0;
        for(String f:fields)ms=ms*60+Math.round(Double.parseDouble(f)*1000);
        return ms;
    }
    static List<Line> parse(String text){
        String[] lines=text.split("\n");
        var result=new ArrayList<Line>();
        for(int i=0;i<lines.length;i++){
            Matcher m=RANGE.matcher(lines[i]);
            long a,b;String value;
            if(m.find()){
                a=time(m.group(1));b=time(m.group(2));
                StringBuilder body=new StringBuilder();
                while(i+1<lines.length&&!lines[i+1].trim().isEmpty()&&!RANGE.matcher(lines[i+1]).find()){
                    if(body.length()>0)body.append('\n');
                    body.append(lines[++i]);
                }
                value=body.toString().replaceAll("<[^>\\n]{1,256}>","").replace("&lt;","<").replace("&gt;",">").replace("&amp;","&");
            }else if(lines[i].startsWith("Dialogue:")){
                String[] p=lines[i].split(",",10);
                if(p.length<10)continue;
                try{a=time(p[1].trim());b=time(p[2].trim());}catch(NumberFormatException ex){continue;}
                value=p[9].replaceAll("\\{[^}]{0,512}\\}","").replace("\\N","\n").replace("\\n","\n").replace("\\h"," ");
            }else continue;
            if(b>a&&!value.isBlank())result.add(new Line(a,b,value.trim()));
        }
        result.sort(Comparator.comparingLong(Line::start));
        return result;
    }

    static final class Track {
        final List<Line> lines;
        final long[] latestEnd;
        double scale=1;
        long offset;
        Track(List<Line> lines){
            this.lines=lines;
            latestEnd=new long[lines.size()];
            for(int i=0;i<lines.size();i++)latestEnd[i]=Math.max(i==0?0:latestEnd[i-1],lines.get(i).end());
        }
        long at(long t){return Math.round(t*scale)+offset;}
        boolean sync(long a,long va,long b,long vb){
            if(b==a)return false;
            double rate=(double)(vb-va)/(b-a);
            if(rate<.5||rate>2)return false;
            scale=rate;offset=va-Math.round(a*rate);return true;
        }
        String display(long position){
            int lo=0,hi=lines.size();
            while(lo<hi){
                int mid=(lo+hi)>>>1;
                if(at(lines.get(mid).start())<=position)lo=mid+1;else hi=mid;
            }
            String text="";
            for(int i=lo-1;i>=0&&at(latestEnd[i])>position&&i>=lo-64;i--){
                Line line=lines.get(i);
                if(at(line.end())>position)text=line.value()+(text.isEmpty()?"":"\n"+text);
            }
            return text;
        }
    }
}
