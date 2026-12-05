package com.raha.browser.tv;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Shift SRT/WebVTT cue timestamps without changing cue text or identifiers. */
final class SubtitleTiming {
    private static final Pattern TIMING=Pattern.compile("(?m)^(\\s*)((?:\\d{2,}:)?\\d{2}:\\d{2}[.,]\\d{3})(\\s+-->\\s+)((?:\\d{2,}:)?\\d{2}:\\d{2}[.,]\\d{3})(.*)$");
    static String shift(String text,long offsetMs){
        Matcher m=TIMING.matcher(text);StringBuffer out=new StringBuffer();
        while(m.find())m.appendReplacement(out,Matcher.quoteReplacement(m.group(1)+stamp(m.group(2),offsetMs)+m.group(3)+stamp(m.group(4),offsetMs)+m.group(5)));
        m.appendTail(out);return out.toString();
    }
    private static String stamp(String raw,long offset){
        String[] p=raw.replace(',', '.').split(":");String[] sec=p[p.length-1].split("\\.");
        long time=(p.length==3?Long.parseLong(p[0])*3600000:0)+Long.parseLong(p[p.length-2])*60000+Long.parseLong(sec[0])*1000+Long.parseLong(sec[1]);
        time=Math.max(0,time+offset);return String.format(Locale.ROOT,"%02d:%02d:%02d%c%03d",time/3600000,(time/60000)%60,(time/1000)%60,raw.indexOf(',')>=0?',':'.',time%1000);
    }
}
