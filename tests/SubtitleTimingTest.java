package com.raha.browser.tv;
public class SubtitleTimingTest {
    public static void main(String[] args){
        String srt="1\n00:00:01,200 --> 00:00:02,700\nسلام\n";
        check(SubtitleTiming.shift(srt,500).contains("00:00:01,700 --> 00:00:03,200"));
        check(SubtitleTiming.shift(srt,-2000).contains("00:00:00,000 --> 00:00:00,700"));
        String vtt="WEBVTT\n\n00:05.250 --> 00:07.100 align:start\nHello\n";
        check(SubtitleTiming.shift(vtt,1000).contains("00:00:06.250 --> 00:00:08.100 align:start"));
        check(SubtitleTiming.shift(srt,0).equals(srt));
        check(SubtitleTiming.shift(srt,500).contains("سلام"));
        System.out.println("5 subtitle timing assertions passed");
    }
    private static void check(boolean value){if(!value)throw new AssertionError();}
}
