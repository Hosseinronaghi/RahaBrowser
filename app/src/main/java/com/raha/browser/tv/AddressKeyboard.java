package com.raha.browser.tv;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.LinearLayout;

/** Small mouse/D-pad keyboard independent of the TV vendor IME. */
final class AddressKeyboard {
    static void show(Context context,String initial,java.util.function.Consumer<String> submit){
        LinearLayout root=new LinearLayout(context);root.setOrientation(LinearLayout.VERTICAL);
        EditText input=new EditText(context);input.setSingleLine(true);input.setShowSoftInputOnFocus(false);input.setText(initial);input.selectAll();root.addView(input);
        GridLayout keys=new GridLayout(context);keys.setColumnCount(10);root.addView(keys);
        boolean[] persian={false};
        Runnable render=()->{keys.removeAllViews();String letters=persian[0]?"ضصثقفغعهخحجچشسیبلاتنمکگظطزرذدپوژؤئءآ":"qwertyuiopasdfghjklzxcvbnm";
            String chars=letters+"0123456789.:/-_@?=&";
            for(int i=0;i<chars.length();i++){String key=chars.substring(i,i+1);Button b=new Button(context);b.setText(key);b.setAllCaps(false);GridLayout.LayoutParams lp=new GridLayout.LayoutParams();lp.width=0;lp.columnSpec=GridLayout.spec(GridLayout.UNDEFINED,1f);b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(0,0,0,0);lp.height=(int)(44*context.getResources().getDisplayMetrics().density);keys.addView(b,lp);b.setOnClickListener(v->{int a=Math.max(0,input.getSelectionStart()),z=Math.max(a,input.getSelectionEnd());input.getText().replace(a,z,key);});}
        };
        LinearLayout actions=new LinearLayout(context);root.addView(actions);
        String[] labels={"فارسی / EN","⌫",context.getString(R.string.keyboard_space),context.getString(android.R.string.paste),context.getString(R.string.keyboard_clear)};
        for(int i=0;i<labels.length;i++){final int action=i;Button b=new Button(context);b.setText(labels[i]);actions.addView(b,new LinearLayout.LayoutParams(0,-2,1));b.setPadding(0,0,0,0);b.setOnClickListener(v->{
            int a=Math.max(0,input.getSelectionStart()),z=Math.max(a,input.getSelectionEnd());
            if(action==0){persian[0]=!persian[0];render.run();}
            else if(action==1){if(a!=z)input.getText().delete(a,z);else if(a>0)input.getText().delete(Character.offsetByCodePoints(input.getText(),a,-1),a);}
            else if(action==2)input.getText().replace(a,z," ");
            else if(action==3){ClipboardManager clipboard=(ClipboardManager)context.getSystemService(Context.CLIPBOARD_SERVICE);ClipData clip=clipboard.getPrimaryClip();if(clip!=null&&clip.getItemCount()>0)input.getText().replace(a,z,clip.getItemAt(0).coerceToText(context));}
            else input.setText("");
        });}
        render.run();FontManager.apply(context,root);android.widget.ScrollView scroll=new android.widget.ScrollView(context);scroll.addView(root);
        AlertDialog dialog=new TvDialog(context).setTitle(R.string.keyboard).setView(scroll).setPositiveButton(R.string.keyboard_go,(d,w)->submit.accept(input.getText().toString())).setNegativeButton(android.R.string.cancel,null).create();dialog.show();
    }
}
