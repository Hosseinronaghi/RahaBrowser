package com.raha.browser.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONObject;

final class MediaHistory {
    private final SharedPreferences store;
    MediaHistory(Context c){store=c.getSharedPreferences("resume",0);}
    private String id(String url){return java.util.UUID.nameUUIDFromBytes(url.getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();}
    long position(String url){
        return store.getLong(id(url),store.getLong(Integer.toHexString(url.hashCode()),0));
    }
    JSONArray list(){
        try{return new JSONArray(store.getString("watch","[]"));}catch(Exception e){return new JSONArray();}
    }
    void save(String url,String title,long position,long duration){
        if(duration>0&&duration-position<3000)position=0;
        var edit=store.edit().remove(Integer.toHexString(url.hashCode()));
        if(position>0)edit.putLong(id(url),position);else edit.remove(id(url));
        JSONArray next=new JSONArray(),old=list();
        Uri uri=Uri.parse(url);
        // Do not expose signed URLs, transient blobs or credentials on home.
        if(position>=5000&&uri.getQuery()==null&&uri.getUserInfo()==null&&url.length()<=2048){
            try{
                String label=title==null||title.isBlank()?uri.getLastPathSegment():title;
                next.put(new JSONObject().put("url",url).put("title",label).put("position",position).put("duration",duration));
            }catch(Exception ignored){}
        }
        for(int i=0;i<old.length()&&next.length()<6;i++){
            JSONObject row=old.optJSONObject(i);
            if(row!=null&&!url.equals(row.optString("url")))next.put(row);
        }
        edit.putString("watch",next.toString()).apply();
    }
}
