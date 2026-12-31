package com.raha.browser.tv;

import java.nio.charset.StandardCharsets;

public class CaptionEngineTest {
    static void eq(Object a,Object b){if(!a.equals(b))throw new AssertionError(a+" != "+b);}
    static String auto(byte[] b)throws Exception{return CaptionEngine.decode(b,0,false).text();}
    public static void main(String[] args)throws Exception{
        String sample="1\n00:00:01,000 --> 00:00:02,100\nسلام دنيا";
        for(String code:new String[]{"UTF-8","UTF-16","UTF-16LE","UTF-16BE","windows-1256"})
            eq(sample,auto(sample.getBytes(code)));
        eq(sample,auto(("\ufeff"+sample).getBytes(StandardCharsets.UTF_8)));
        for(String s:new String[]{"Ø³Ù„Ø§Ù…","ÓáÇã"}){
            eq("سلام",auto(s.getBytes("UTF-8")));
            eq(s,CaptionEngine.decode(s.getBytes("UTF-8"),1,false).text());
        }
        eq("کی",CaptionEngine.decode("كي".getBytes("UTF-8"),0,true).text());
        for(int i=4;i<=9;i++){
            String s=new String[]{"سلام","مرحبا","café","Привет","İstanbul","é"}[i-4];
            eq(s,CaptionEngine.decode(s.getBytes(CaptionEngine.CHARSETS[i]),i,false).text());
        }
        var t=new CaptionEngine.Track(CaptionEngine.parse(sample+"\n\n2\n00:02.000 --> 00:03.000 line:4\n<i>B</i>"));
        eq("سلام دنيا\nB",t.display(2000));eq("",t.display(3000));eq("",t.display(999));
        eq(true,t.sync(1000,1500,2000,2600));eq(false,t.sync(1,1,1,2));
        eq("سلام دنيا",t.display(1500));eq("B",t.display(3000));
        eq("A\nB",CaptionEngine.parse("Dialogue: 0,0:00:03.10,0:00:04.99,Default,,0,0,0,,{\\i1}A\\NB").get(0).value());
        System.out.println("Caption engine OK");
    }
}
