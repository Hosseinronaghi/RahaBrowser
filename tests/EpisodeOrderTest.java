package com.raha.browser.tv;

import java.util.Arrays;

public final class EpisodeOrderTest {
    public static void main(String[] args){
        String[] items={"S2E10.mp4","S10E1.mp4","S2E2.mp4","S1E09.mp4"};
        Arrays.sort(items,EpisodeOrder::compare);
        if(!Arrays.equals(items,new String[]{"S1E09.mp4","S2E2.mp4","S2E10.mp4","S10E1.mp4"}))
            throw new AssertionError(Arrays.toString(items));
        if(EpisodeOrder.compare("قسمت ۹","قسمت ۱۰")>=0
                || EpisodeOrder.compare("E002","e۲")!=0
                || EpisodeOrder.compare("E9999999999999999999999","E10")<=0)
            throw new AssertionError("Numeric ordering");
        System.out.println("Episode ordering passed");
    }
}
