package com.raha.browser.tv;

import android.app.Activity;

final class HomeEditor {
    private static String[] labels(Activity a) {
        return new String[]{"Google","YouTube","SoundCloud","ChatGPT",a.getString(R.string.shortcut_wiki)};
    }

    static void shortcuts(Activity host, AppSettings settings, Runnable changed) {
        String order=settings.shortcutOrder();
        String[] names=labels(host);
        String[] rows=new String[names.length+1];
        for(int i=0;i<names.length;i++){
            int index=order.indexOf('0'+i);
            rows[i]=(index<0?"—  ":(index+1)+"  ·  ")+names[i];
        }
        rows[names.length]=host.getString(R.string.reset_shortcuts);
        new TvDialog(host).setTitle(R.string.change_shortcuts).setItems(rows,(dialog,i)->{
            if(i==names.length){
                settings.put("quick_layout","01234");changed.run();return;
            }
            String key=Integer.toString(i);
            String rest=order.replace(key,"");
            String[] options=order.contains(key)
                ?new String[]{host.getString(R.string.move_first),host.getString(R.string.hide_shortcut)}
                :new String[]{host.getString(R.string.move_first)};
            new TvDialog(host).setTitle(names[i]).setItems(options,(d,k)->{
                settings.put("quick_layout",k==0?key+rest:rest);changed.run();
            }).show();
        }).show();
    }

    static void favorites(Activity host,BrowserStore store,Runnable changed) {
        var list=store.favorites();
        if(list.isEmpty())return;
        String[] rows=new String[list.size()];
        for(int n=0;n<list.size();n++)rows[n]=list.get(n).title();
        new TvDialog(host).setTitle(R.string.arrange_pins).setItems(rows,(dialog,i)->{
            BrowserStore.Entry item=list.get(i);
            new TvDialog(host).setTitle(item.title()).setItems(
                new String[]{host.getString(R.string.move_first),host.getString(R.string.drop_pin)},(d,k)->{
                    if(k==0)store.moveFirst(item.url());
                    else if(store.isFavorite(item.url()))store.toggleFavorite(item.title(),item.url());
                    changed.run();
                }).show();
        }).show();
    }
}
