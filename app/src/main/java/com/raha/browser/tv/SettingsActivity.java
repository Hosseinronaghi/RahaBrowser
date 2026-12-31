package com.raha.browser.tv;

import android.app.AlertDialog;
import android.os.Bundle;
import android.widget.Button;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;

public class SettingsActivity extends AppCompatActivity {
    private final java.util.concurrent.ExecutorService backupWorker=java.util.concurrent.Executors.newSingleThreadExecutor();
    private final androidx.activity.result.ActivityResultLauncher<String> saveBackup=registerForActivityResult(
        new androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json"),
        uri->{if(uri!=null)runBackup(()->new BrowserBackup(this).exportTo(uri));});
    private final androidx.activity.result.ActivityResultLauncher<String[]> openBackup=registerForActivityResult(
        new androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),uri->{
            if(uri==null)return;
            backupWorker.execute(()->{
                try{
                    BrowserBackup backup=new BrowserBackup(this);
                    BrowserBackup.Snapshot data=backup.read(uri);
                    runOnUiThread(()->{if(!isFinishing()&&!isDestroyed())new TvDialog(this)
                        .setTitle(R.string.backup_import).setMessage(getString(R.string.backup_preview,data.favorites().length(),data.sources().length(),data.settings().size()))
                        .setPositiveButton(android.R.string.ok,(d,w)->runBackup(()->backup.merge(data))).setNegativeButton(android.R.string.cancel,null).show();});
                }catch(Exception e){backupResult(false);}
            });
        });
    private interface BackupJob{void run()throws Exception;}
    private void runBackup(BackupJob job){backupWorker.execute(()->{try{job.run();backupResult(true);}catch(Exception e){backupResult(false);}});}
    private void backupResult(boolean ok){runOnUiThread(()->{if(!isFinishing()&&!isDestroyed()){android.widget.Toast.makeText(this,ok?R.string.backup_done:R.string.backup_failed,android.widget.Toast.LENGTH_LONG).show();if(ok)recreate();else refreshLabels();}});}
    @Override protected void onDestroy(){backupWorker.shutdown();super.onDestroy();}
    private final androidx.activity.result.ActivityResultLauncher<String[]> verifyPicker=registerForActivityResult(
        new androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),uri->{
            if(uri==null)return;
            backupWorker.execute(()->{
                boolean valid=false;
                java.io.File file=null;
                try{
                    file=java.io.File.createTempFile("update-",".apk",getCacheDir());
                    try(var in=getContentResolver().openInputStream(uri);var out=new java.io.FileOutputStream(file)){
                        byte[] buf=new byte[16384];int n,total=0;
                        while((n=in.read(buf))!=-1){
                            if((total+=n)>32*1024*1024)throw new java.io.IOException();
                            out.write(buf,0,n);
                        }
                    }
                    var pm=getPackageManager();
                    int flags=android.os.Build.VERSION.SDK_INT>=28?android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES:android.content.pm.PackageManager.GET_SIGNATURES;
                    var apk=pm.getPackageArchiveInfo(file.getAbsolutePath(),flags);
                    var installed=pm.getPackageInfo(getPackageName(),flags);
                    if(apk!=null&&installed.packageName.equals(apk.packageName)&&apk.versionCode>installed.versionCode){
                        var a=android.os.Build.VERSION.SDK_INT>=28?apk.signingInfo.getApkContentsSigners():apk.signatures;
                        var b=android.os.Build.VERSION.SDK_INT>=28?installed.signingInfo.getApkContentsSigners():installed.signatures;
                        valid=a!=null&&a.length==1&&java.util.Arrays.equals(a,b);
                    }
                }catch(Exception ignored){}finally{if(file!=null)file.delete();}
                int message=valid?R.string.valid_update:R.string.invalid_update;
                runOnUiThread(()->{if(!isDestroyed()&&!isFinishing())new TvDialog(this).setMessage(message)
                    .setPositiveButton(android.R.string.ok,null).show();});
            });
        });
    private void checkUpdate(){
        backupWorker.execute(()->{
            try{
                okhttp3.OkHttpClient client=new okhttp3.OkHttpClient.Builder().followRedirects(false).callTimeout(12,java.util.concurrent.TimeUnit.SECONDS).build();
                String version;
                try(var response=client.newCall(new okhttp3.Request.Builder()
                        .url("https://api.github.com/repos/Hosseinronaghi/RahaBrowser/releases/latest")
                        .header("Accept","application/vnd.github+json").build()).execute()){
                    if(!response.isSuccessful())throw new java.io.IOException();
                    version=new org.json.JSONObject(response.peekBody(250000).string()).getString("tag_name").replaceFirst("^v","");
                }
                boolean available=ChannelText.newer(version,BuildConfig.VERSION_NAME);
                runOnUiThread(()->{
                    if(isDestroyed()||isFinishing())return;
                    if(!available){android.widget.Toast.makeText(this,R.string.up_to_date,android.widget.Toast.LENGTH_LONG).show();return;}
                    new TvDialog(this).setTitle(R.string.check_updates).setMessage("Raha Browser "+version)
                        .setNegativeButton(android.R.string.cancel,null).setPositiveButton(R.string.open_release,(d,i)->{
                            startActivity(new android.content.Intent(this,MainActivity.class).setData(android.net.Uri.parse("https://github.com/Hosseinronaghi/RahaBrowser/releases/latest")));
                        }).show();
                });
            }catch(Exception ignored){runOnUiThread(()->{if(!isDestroyed())android.widget.Toast.makeText(this,R.string.check_failed,android.widget.Toast.LENGTH_LONG).show();});}
        });
    }
    private AppSettings settings;
    private TvSettings navigation;
    @Override protected void onSaveInstanceState(Bundle out){
        out.putInt("section", navigation.getSection());
        super.onSaveInstanceState(out);
    }
    private void confirmClear(int name,Runnable action){
        new TvDialog(this).setMessage(getString(R.string.clear_confirm,getString(name)))
            .setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(android.R.string.ok,(d,i)->{
                action.run();
                android.widget.Toast.makeText(this,R.string.history_cleared,android.widget.Toast.LENGTH_SHORT).show();
            }).show();
    }
    private void bindExtra(){
        bind(R.id.showWatch,"show_watch",true);
        bind(R.id.thumbSwitch,"thumbs",true);
        bind(R.id.startFull,"player_fullscreen",true);
        bind(R.id.resumePlayback,"player_resume",true);
        bind(R.id.autoHideWeb,"web_hide",true);
        findViewById(R.id.editQuick).setOnClickListener(v->HomeEditor.shortcuts(this,settings,()->{}));
        choice(R.id.favCols,R.string.home_layout,"cols",new int[]{0,5,6,7,8},0);
        choice(R.id.controlDelay,R.string.player_delay,"player_hide",new int[]{3000,5000,10000,0},3000);
    }
    private void choice(int id,int label,String key,int[] values,int defaultValue){
        Button b=findViewById(id);
        String[] names=new String[values.length];
        int selected=0;
        for(int i=0;i<values.length;i++){
            int n=values[i];
            if(n==settings.number(key,defaultValue))selected=i;
            names[i]=id==R.id.favCols?(n==0?getString(R.string.language_auto):String.format(java.util.Locale.getDefault(),"%d",n))
                :(n==0?getString(R.string.never):getString(R.string.sec_fmt,n/1000));
        }
        int current=selected;
        b.setText(getString(label)+": "+names[current]);
        b.setOnClickListener(v->new TvDialog(this).setTitle(label).setSingleChoiceItems(names,current,(d,i)->{
            settings.put(key,values[i]);d.dismiss();choice(id,label,key,values,defaultValue);
        }).show());
    }
    private Button themeButton, languageButton, directionButton, voiceLanguageButton, qualityButton;
    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState); setContentView(R.layout.activity_settings); FontManager.apply(this, findViewById(android.R.id.content)); settings=new AppSettings(this);
        findViewById(R.id.verifyApk).setOnClickListener(v->{
            try{verifyPicker.launch(new String[]{"application/vnd.android.package-archive","application/octet-stream"});}
            catch(RuntimeException e){android.widget.Toast.makeText(this,R.string.file_picker_unavailable,android.widget.Toast.LENGTH_LONG).show();}
        });
        FamilyLock gate=new FamilyLock(this);
        Button lock=findViewById(R.id.familyLock);
        Runnable label=()->lock.setText(gate.enabled()?R.string.remove_pin:R.string.create_pin);
        label.run();lock.setOnClickListener(v->gate.prompt(true,label,()->{}));
        Button updates=findViewById(R.id.checkUpdate);
        updates.setText(getString(R.string.check_updates)+" · "+BuildConfig.VERSION_NAME+" ("+BuildConfig.VERSION_CODE+")");
        updates.setOnClickListener(v->checkUpdate());
        bind(R.id.restoreTabs,"restore_tabs",true);
        bind(R.id.showPins,"pins",true);
        bind(R.id.showRecent,"recent",true);
        bind(R.id.showQuick,"shortcuts",true);
        bindExtra();
        findViewById(R.id.clearWatch).setOnClickListener(v->confirmClear(R.string.watch_history,()->{
            getSharedPreferences("resume",0).edit().clear().apply();
            HomePreviews.clear(this);
        }));
        themeButton=findViewById(R.id.themeSetting); languageButton=findViewById(R.id.languageSetting); directionButton=findViewById(R.id.directionSetting); voiceLanguageButton=findViewById(R.id.voiceLanguageSetting); qualityButton=findViewById(R.id.qualitySetting);
        findViewById(R.id.backSettings).setOnClickListener(v->finish());
        themeButton.setOnClickListener(v->chooseTheme()); languageButton.setOnClickListener(v->chooseLanguage()); directionButton.setOnClickListener(v->chooseDirection()); voiceLanguageButton.setOnClickListener(v->chooseVoiceLanguage()); qualityButton.setOnClickListener(v->chooseQuality());
        findViewById(R.id.clearHistorySetting).setOnClickListener(v->confirmClear(R.string.recent_visits,()->new BrowserStore(this).clearHistory()));
        android.widget.Switch voice=findViewById(R.id.voiceCommandsSetting); voice.setChecked(settings.voiceCommands()); voice.setOnCheckedChangeListener((b,c)->settings.put("voice_commands",c));
        SeekBar speed=findViewById(R.id.pointerSpeedSetting); speed.setProgress(Math.max(1,Math.min(60,(int)settings.pointerSpeed()))); speed.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar s,int p,boolean f){settings.put("pointer_speed",(float)Math.max(8,p));}public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}});
        findViewById(R.id.exportBackup).setOnClickListener(v->new TvDialog(this)
            .setMessage(R.string.backup_notice).setPositiveButton(android.R.string.ok,(d,w)->{
                try{saveBackup.launch("RahaBrowser-backup.json");}catch(android.content.ActivityNotFoundException e){backupResult(false);}
            }).setNegativeButton(android.R.string.cancel,null).show());
        findViewById(R.id.importBackup).setOnClickListener(v->{try{openBackup.launch(new String[]{"application/json","text/plain","application/octet-stream"});}catch(android.content.ActivityNotFoundException e){backupResult(false);}});
        refreshLabels();
        navigation=new TvSettings(this,savedInstanceState==null?0:savedInstanceState.getInt("section"));
        getOnBackPressedDispatcher().addCallback(this,new androidx.activity.OnBackPressedCallback(true){
            @Override public void handleOnBackPressed(){navigation.back();}
        });
    }
    private void bind(int id,String key,boolean fallback){
        android.widget.Switch toggle=findViewById(id);
        toggle.setChecked(settings.flag(key,fallback));
        toggle.setOnCheckedChangeListener((v,b)->{
            settings.put(key,b);
            if(!b && id==R.id.thumbSwitch)HomePreviews.clear(this);
        });
    }
    private void chooseTheme(){String[] labels={getString(R.string.theme_dark),getString(R.string.theme_light),getString(R.string.theme_system)};String[] vals={"dark","light","system"};new TvDialog(this).setTitle(R.string.theme).setItems(labels,(d,w)->{settings.put("theme",vals[w]);int mode=w==1?AppCompatDelegate.MODE_NIGHT_NO:w==2?AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM:AppCompatDelegate.MODE_NIGHT_YES;AppCompatDelegate.setDefaultNightMode(mode);refreshLabels();}).show();}
    private void chooseLanguage(){String[] labels={getString(R.string.language_auto),"فارسی","English"};String[] vals={"auto","fa","en"};new TvDialog(this).setTitle(R.string.language).setItems(labels,(d,w)->{settings.put("language",vals[w]);AppCompatDelegate.setApplicationLocales("auto".equals(vals[w])?LocaleListCompat.getEmptyLocaleList():LocaleListCompat.forLanguageTags(vals[w]));refreshLabels();}).show();}
    private void chooseDirection(){String[] labels={getString(R.string.direction_auto),getString(R.string.direction_rtl),getString(R.string.direction_ltr)};String[] vals={"auto","rtl","ltr"};new TvDialog(this).setTitle(R.string.direction).setItems(labels,(d,w)->{settings.put("direction",vals[w]);recreate();}).show();}
    private void chooseVoiceLanguage(){String[] labels={getString(R.string.language_auto),"فارسی","English"};String[] vals={"auto","fa-IR","en-US"};new TvDialog(this).setTitle(R.string.voice_language).setItems(labels,(d,w)->{settings.put("voice_language",vals[w]);refreshLabels();}).show();}
    private void chooseQuality(){String[] labels={getString(R.string.quality_auto),"720p","1080p","4K"};int[] vals={0,720,1080,2160};new TvDialog(this).setTitle(R.string.preferred_quality).setItems(labels,(d,w)->{settings.put("preferred_height",vals[w]);refreshLabels();}).show();}
    private void refreshLabels(){themeButton.setText(getString(R.string.theme)+": "+localizedTheme(settings.theme()));languageButton.setText(getString(R.string.language)+": "+localizedLanguage(settings.language()));directionButton.setText(getString(R.string.direction)+": "+localizedDirection(settings.direction()));voiceLanguageButton.setText(getString(R.string.voice_language)+": "+localizedVoice(settings.voiceLanguage()));qualityButton.setText(getString(R.string.preferred_quality)+": "+(settings.preferredHeight()==0?getString(R.string.quality_auto):settings.preferredHeight()==2160?"4K":settings.preferredHeight()+"p"));}
    private String localizedTheme(String v){return "light".equals(v)?getString(R.string.theme_light):"system".equals(v)?getString(R.string.theme_system):getString(R.string.theme_dark);}
    private String localizedLanguage(String v){return "fa".equals(v)?"فارسی":"en".equals(v)?"English":getString(R.string.language_auto);}
    private String localizedDirection(String v){return "rtl".equals(v)?getString(R.string.direction_rtl):"ltr".equals(v)?getString(R.string.direction_ltr):getString(R.string.direction_auto);}
    private String localizedVoice(String v){return "fa-IR".equals(v)?"فارسی":"en-US".equals(v)?"English":getString(R.string.language_auto);}
}
