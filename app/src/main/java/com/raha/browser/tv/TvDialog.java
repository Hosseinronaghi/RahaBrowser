package com.raha.browser.tv;

import android.app.AlertDialog;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

final class TvDialog extends AlertDialog.Builder {
    private final boolean side;
    TvDialog(Context context){super(context);side=context instanceof PlayerActivity||context instanceof IptvActivity;}
    @Override public AlertDialog create(){
        AlertDialog dialog=super.create();
        dialog.setOnShowListener(ignored->{
            if(side){
                var window=dialog.getWindow();
                window.setGravity(android.view.Gravity.END|android.view.Gravity.CENTER_VERTICAL);
                var dm=getContext().getResources().getDisplayMetrics();
                window.setLayout(Math.min(dm.widthPixels,(int)(390*dm.density)),android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
                window.setDimAmount(.28f);
            }
            FontManager.apply(getContext(),dialog.getWindow().getDecorView());
            if(dialog.getListView()!=null){
                dialog.getListView().setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener(){
                    public void onChildViewAdded(View parent,View child){FontManager.apply(getContext(),child);}
                    public void onChildViewRemoved(View parent,View child){}
                });
            }
        });
        return dialog;
    }
}
