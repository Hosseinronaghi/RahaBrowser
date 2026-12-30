package com.raha.browser.tv;

import android.content.Context;
import android.content.SharedPreferences;

final class AppSettings {
    private final SharedPreferences p;
    AppSettings(Context c) { p = c.getSharedPreferences("settings", Context.MODE_PRIVATE); }
    String shortcutOrder(){return p.getString("quick_layout","01234");}
    String language() { return p.getString("language", "auto"); }
    String direction() { return p.getString("direction", "auto"); }
    String theme() { return p.getString("theme", "dark"); }
    String voiceLanguage() { return p.getString("voice_language", "auto"); }
    boolean voiceCommands() { return p.getBoolean("voice_commands", true); }
    boolean desktop() { return p.getBoolean("desktop", false); }
    boolean restoreTabs() { return p.getBoolean("restore_tabs", true); }
    float pointerSpeed() { return p.getFloat("pointer_speed", 28f); }
    int preferredHeight() { return p.getInt("preferred_height", 0); }
    int number(String k,int fallback){return p.getInt(k,fallback);}
    float decimal(String k,float fallback){return p.getFloat(k,fallback);}
    boolean flag(String k,boolean fallback){return p.getBoolean(k,fallback);}
    void put(String k, String v) { p.edit().putString(k, v).apply(); }
    void put(String k, boolean v) { p.edit().putBoolean(k, v).apply(); }
    void put(String k, float v) { p.edit().putFloat(k, v).apply(); }
    void put(String k, int v) { p.edit().putInt(k, v).apply(); }
}
