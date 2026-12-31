package com.raha.browser.tv;

import android.content.Context;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.ForwardingAudioSink;

/** Offset the video clock against the real audio position without re-encoding samples. */
@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
final class SoundClock extends DefaultRenderersFactory {
    volatile int offsetMs;
    SoundClock(Context context){super(context);setEnableDecoderFallback(true);}
    @Override protected AudioSink buildAudioSink(Context c,boolean floatOutput,boolean playbackParams){
        AudioSink sink=super.buildAudioSink(c,floatOutput,playbackParams);
        if(sink==null)return null;
        return new ForwardingAudioSink(sink){
            @Override public long getCurrentPositionUs(boolean ended){
                long pos=super.getCurrentPositionUs(ended);
                if(ended||offsetMs==0||pos==AudioSink.CURRENT_POSITION_NOT_SET)return pos;
                return Math.max(0,pos+offsetMs*1000L);
            }
        };
    }
}
