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
        check(SubtitleTiming.decode(srt.getBytes(java.nio.charset.Charset.forName("windows-1256"))).equals(srt));
        check(SubtitleTiming.decode(srt.getBytes(java.nio.charset.StandardCharsets.UTF_16)).equals(srt));
        check(ChannelText.fold("شبكه يک ۱۲۳").equals(ChannelText.fold("شبکه یک 123")));
        String entry="#EXTINF:-1 group-title=\"Radio, TV\",Station";
        check(entry.substring(ChannelText.separator(entry)+1).equals("Station"));
        check(ChannelText.newer("1.10.0","1.9.1"));
        check(!ChannelText.newer("0.9.5","1.0.0"));
        System.out.println("11 assertions passed");
    }
    private static void check(boolean value){if(!value)throw new AssertionError();}
}
