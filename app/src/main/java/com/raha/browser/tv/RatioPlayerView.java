package com.raha.browser.tv;

import android.content.Context;
import android.util.AttributeSet;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;

@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public final class RatioPlayerView extends PlayerView {
    private android.widget.TextView caption;
    private float size=.0533f, bottom=.08f;
    private java.util.List<androidx.media3.common.text.Cue> cues=java.util.Collections.emptyList();
    void styleCaption(int text,int background,float scale,float offset){
        android.widget.FrameLayout layer=getOverlayFrameLayout();
        if(layer==null)return;
        float dp=getResources().getDisplayMetrics().density;
        if(caption==null){
            caption=new android.widget.TextView(getContext());
            caption.setTextDirection(TEXT_DIRECTION_FIRST_STRONG_LTR);
            caption.setGravity(android.view.Gravity.CENTER);

            caption.setPadding((int)(12*dp),(int)(6*dp),(int)(12*dp),(int)(6*dp));
            caption.setVisibility(GONE);
            layer.addView(caption,new android.widget.FrameLayout.LayoutParams(-2,-2,android.view.Gravity.BOTTOM|android.view.Gravity.CENTER_HORIZONTAL));
            layer.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->positionCaption());
        }
        AppSettings prefs=new AppSettings(getContext());
        android.graphics.Typeface face=prefs.flag("caption_system",false)?android.graphics.Typeface.DEFAULT:FontManager.vazirmatn(getContext());
        caption.setTypeface(android.os.Build.VERSION.SDK_INT>=28?android.graphics.Typeface.create(face,500,false):face);
        caption.setShadowLayer(prefs.flag("caption_shadow",true)?2*dp:0,0,dp,0xcc000000);
        caption.setLineSpacing(0,prefs.flag("caption_space",false)?1.25f:1f);
        size=scale;bottom=offset;
        caption.setTextColor(text);
        android.graphics.drawable.GradientDrawable panel=new android.graphics.drawable.GradientDrawable();
        panel.setCornerRadius(9*dp);
        panel.setColor(background);
        caption.setBackground(panel);
        positionCaption();
        render(cues);
    }
    private void positionCaption(){
        var layer=getOverlayFrameLayout();
        if(layer==null||layer.getHeight()==0)return;
        caption.setMaxWidth((int)(layer.getWidth()*.94f));
        caption.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,size*layer.getHeight());
        caption.setTranslationY(-bottom*layer.getHeight());
    }
    void render(java.util.List<androidx.media3.common.text.Cue> items){
        cues=items;
        if(caption==null||getSubtitleView()==null)return;
        var cue=items.size()==1?items.get(0):null;
        // Keep Media3 positioning for bitmap, multi-speaker and anchored captions.
        boolean simple=cue!=null&&cue.text!=null&&cue.text.length()>0
                &&cue.line==androidx.media3.common.text.Cue.DIMEN_UNSET
                &&cue.position==androidx.media3.common.text.Cue.DIMEN_UNSET;
        getSubtitleView().setVisibility(simple?INVISIBLE:VISIBLE);
        caption.setVisibility(simple?VISIBLE:GONE);
        if(simple)caption.setText(cue.text.toString());
    }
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
