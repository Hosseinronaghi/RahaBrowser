package com.raha.browser.tv;

import android.content.Context;
import android.util.AttributeSet;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;

@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public final class RatioPlayerView extends PlayerView {
    private float sourceRatio;
    private int mode;
    public RatioPlayerView(Context context, AttributeSet attrs){super(context,attrs);}
    @Override protected void onContentAspectRatioChanged(AspectRatioFrameLayout frame,float ratio){
        sourceRatio=ratio;
        super.onContentAspectRatioChanged(frame,ratioForMode());
    }
    private float ratioForMode(){
        return switch(mode){case 3 -> 16f/9; case 4 -> 4f/3; case 5 -> 21f/9; default -> sourceRatio;};
    }
    void aspect(int value){
        mode=value;
        setResizeMode(switch(mode){
            case 1 -> AspectRatioFrameLayout.RESIZE_MODE_FILL;
            case 2 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM;
            default -> AspectRatioFrameLayout.RESIZE_MODE_FIT;
        });
        AspectRatioFrameLayout frame=findViewById(androidx.media3.ui.R.id.exo_content_frame);
        if(frame!=null)frame.setAspectRatio(ratioForMode());
    }
}
