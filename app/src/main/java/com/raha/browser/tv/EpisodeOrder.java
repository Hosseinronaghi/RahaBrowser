package com.raha.browser.tv;

final class EpisodeOrder {
    static int compare(String a,String b){
        int i=0,k=0;
        while(i<a.length() && k<b.length()){
            char x=a.charAt(i),y=b.charAt(k);
            if(Character.isDigit(x)&&Character.isDigit(y)){
                int u=i,v=k;
                while(i<a.length()&&Character.isDigit(a.charAt(i)))i++;
                while(k<b.length()&&Character.isDigit(b.charAt(k)))k++;
                while(u<i&&Character.digit(a.charAt(u),10)==0)u++;
                while(v<k&&Character.digit(b.charAt(v),10)==0)v++;
                int diff=(i-u)-(k-v);
                if(diff!=0)return diff;
                while(u<i){
                    diff=Character.digit(a.charAt(u++),10)-Character.digit(b.charAt(v++),10);
                    if(diff!=0)return diff;
                }
            }else{
                if(Character.isDigit(x)!=Character.isDigit(y))return Character.isDigit(x)?-1:1;
                int diff=Character.toLowerCase(x)-Character.toLowerCase(y);
                if(diff!=0)return diff;
                i++;k++;
            }
        }
        return (a.length()-i)-(b.length()-k);
    }
}
