package com.raha.browser.tv;

import android.app.AlertDialog;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

final class TvDialog extends AlertDialog.Builder {
    TvDialog(Context context){super(context);}
    @Override public AlertDialog create(){
        AlertDialog dialog=super.create();
        dialog.setOnShowListener(ignored->{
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
