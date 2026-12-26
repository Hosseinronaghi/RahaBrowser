package com.raha.browser.tv;

final class ChannelText {
    static String fold(String raw){
        String s=raw.trim().toLowerCase(java.util.Locale.ROOT);
        StringBuilder b=new StringBuilder(s.length());
        for(int i=0;i<s.length();i++){
            char c=s.charAt(i);
            if(c=='‌'||Character.isWhitespace(c)||c>=0x64b&&c<=0x65f)continue;
            if(Character.isDigit(c))b.append(Character.digit(c,10));
            else b.append(c=='ك'?'ک':c=='ي'||c=='ى'?'ی':c);
        }
        return b.toString();
    }
    static int separator(String line){
        boolean quoted=false;
        for(int i=0;i<line.length();i++){
            if(line.charAt(i)=='"')quoted=!quoted;
            if(!quoted&&line.charAt(i)==',')return i;
        }
        return -1;
    }
}
