package com.raha.browser.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

final class BrowserBackup {
    private static final int MAX_BYTES=1024*1024;
    private static final Map<String,Object> DEFAULTS=Map.ofEntries(
        Map.entry("language","auto"),Map.entry("direction","auto"),Map.entry("theme","dark"),
        Map.entry("voice_language","auto"),Map.entry("voice_commands",true),Map.entry("desktop",false),
        Map.entry("web_hide",true),Map.entry("thumbs",true),Map.entry("show_watch",true),Map.entry("cols",0),Map.entry("quick_layout","01234"),Map.entry("shortcuts",true),Map.entry("pins",true),Map.entry("recent",true),Map.entry("restore_tabs",true),Map.entry("pointer_speed",28f),Map.entry("preferred_height",0),
        Map.entry("subtitle_size",.0533f),Map.entry("subtitle_bottom",.08f),Map.entry("subtitle_opacity",70),
        Map.entry("subtitle_style",0),Map.entry("player_aspect",0),Map.entry("player_hide",3000),
        Map.entry("player_resume",true),Map.entry("player_fullscreen",true));
    private final Context context;
    private final SharedPreferences browser, settings, iptv;
    BrowserBackup(Context context){
        this.context=context;
        browser=context.getSharedPreferences("browser_store",0);
        settings=context.getSharedPreferences("settings",0);
        iptv=context.getSharedPreferences("iptv_sources",0);
    }
    record Snapshot(JSONArray favorites,JSONArray sources,Map<String,Object> settings){}
    void exportTo(Uri uri)throws Exception{
        JSONObject data=new JSONObject().put("format",1);
        JSONObject options=new JSONObject();
        Map<String,?> saved=settings.getAll();
        for(var e:DEFAULTS.entrySet())options.put(e.getKey(),saved.containsKey(e.getKey())?saved.get(e.getKey()):e.getValue());
        data.put("settings",options);
        data.put("favorites",favorites(new JSONArray(browser.getString("favorites","[]")),new JSONArray()));
        data.put("iptv",sources(new JSONArray(iptv.getString("sources","[]")),new JSONArray()));
        byte[] bytes=data.toString().getBytes(StandardCharsets.UTF_8);
        if(bytes.length>MAX_BYTES)throw new IOException();
        try(var output=context.getContentResolver().openOutputStream(uri,"wt")){if(output==null)throw new IOException();output.write(bytes);}
    }
    Snapshot read(Uri uri)throws Exception{
        JSONObject data;
        try(var input=context.getContentResolver().openInputStream(uri)){
            if(input==null)throw new IOException();
            try(var bytes=new java.io.ByteArrayOutputStream()){
                byte[] buf=new byte[8192];int n;
                while((n=input.read(buf))!=-1){if(bytes.size()+n>MAX_BYTES)throw new IOException();bytes.write(buf,0,n);}
                data=new JSONObject(new String(bytes.toByteArray(),StandardCharsets.UTF_8));
            }
        }
        if(data.getInt("format")!=1)throw new IOException();
        JSONObject options=data.getJSONObject("settings");
        Map<String,Object> accepted=new LinkedHashMap<>();
        for(var e:DEFAULTS.entrySet()){
            Object val=options.opt(e.getKey());
            if(valid(e.getKey(),val,e.getValue()))accepted.put(e.getKey(),val);
        }
        return new Snapshot(favorites(new JSONArray(),data.getJSONArray("favorites")),sources(new JSONArray(),data.getJSONArray("iptv")),accepted);
    }
    void merge(Snapshot incoming)throws Exception{
        JSONArray f=favorites(new JSONArray(browser.getString("favorites","[]")),incoming.favorites());
        JSONArray i=sources(new JSONArray(iptv.getString("sources","[]")),incoming.sources());
        SharedPreferences.Editor edits=settings.edit();
        incoming.settings().forEach((key,value)->{
            Object type=DEFAULTS.get(key);
            if(type instanceof String)edits.putString(key,(String)value);
            else if(type instanceof Boolean)edits.putBoolean(key,(Boolean)value);
            else if(type instanceof Integer)edits.putInt(key,((Number)value).intValue());
            else edits.putFloat(key,((Number)value).floatValue());
        });
        if(!browser.edit().putString("favorites",f.toString()).commit()||
           !iptv.edit().putString("sources",i.toString()).commit()||!edits.commit())throw new IOException();
    }
    private static boolean valid(String key,Object value,Object type){
        if(value==null)return false;
        if(type instanceof Boolean)return value instanceof Boolean;
        if(type instanceof String)return switch(key){
            case "quick_layout" -> value instanceof String v && v.matches("[0-4]{0,5}") && v.chars().distinct().count()==v.length();
            case "theme" -> java.util.Set.of("light","dark","system").contains(value);
            case "direction" -> java.util.Set.of("ltr","rtl","auto").contains(value);
            case "language" -> java.util.Set.of("en","fa","auto").contains(value);
            default -> java.util.Set.of("en-US","fa-IR","auto").contains(value);
        };
        if(!(value instanceof Number n)||!Double.isFinite(n.doubleValue()))return false;
        double d=n.doubleValue();if(type instanceof Integer&&d!=n.intValue())return false;
        return switch(key){
            case "cols" -> java.util.Set.of(0,5,6,7,8).contains(n.intValue());
            case "player_hide" -> java.util.Set.of(0,3000,5000,10000).contains(n.intValue());
            case "preferred_height" -> java.util.Set.of(0,720,1080,2160).contains(n.intValue());
            case "player_aspect" -> d>=0&&d<=6;
            case "subtitle_style" -> d>=0&&d<=2;
            case "subtitle_opacity" -> d>=0&&d<=100;
            case "pointer_speed" -> d>=8&&d<=60;
            default -> d>=.03&&d<=.2;
        };
    }
    private static boolean webUrl(String value){
        if(value.length()>8192)return false;
        Uri uri=Uri.parse(value);
        return ("https".equals(uri.getScheme())||"http".equals(uri.getScheme()))&&uri.getHost()!=null;
    }
    private static JSONArray favorites(JSONArray current,JSONArray incoming)throws Exception{
        JSONArray result=new JSONArray();java.util.Set<String> seen=new java.util.HashSet<>();
        for(JSONArray a:new JSONArray[]{current,incoming})for(int j=0;j<a.length()&&result.length()<60;j++){
            JSONObject row=a.optJSONObject(j);if(row==null)continue;
            String url=row.optString("url"),title=row.optString("title");
            if(webUrl(url)&&seen.add(url))result.put(new JSONObject().put("url",url).put("title",title.substring(0,Math.min(title.length(),512))));
        }
        return result;
    }
    private static JSONArray sources(JSONArray current,JSONArray incoming){
        JSONArray result=new JSONArray();java.util.Set<String> seen=new java.util.HashSet<>();
        for(JSONArray a:new JSONArray[]{current,incoming})for(int j=0;j<a.length()&&result.length()<20;j++){
            String url=a.optString(j);
            if((webUrl(url)||(a==current&&url.startsWith("content://")))&&seen.add(url))result.put(url);
        }
        return result;
    }
}
