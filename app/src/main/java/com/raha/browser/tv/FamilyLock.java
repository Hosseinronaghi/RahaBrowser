package com.raha.browser.tv;

import android.app.Activity;
import android.content.SharedPreferences;
import android.text.InputType;
import android.widget.EditText;
import android.widget.Toast;
import java.security.MessageDigest;
import android.util.Base64;

/** Local family gate on launch, not an Android account or device lock. */
final class FamilyLock {
    private final Activity host;
    private final SharedPreferences state;
    FamilyLock(Activity a){host=a;state=a.getSharedPreferences("family",0);}
    boolean enabled(){return state.contains("hash");}
    private String derive(String pin,byte[] salt)throws Exception{
        var spec=new javax.crypto.spec.PBEKeySpec(pin.toCharArray(),salt,120000,256);
        try{return Base64.encodeToString(javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(spec).getEncoded(),Base64.NO_WRAP);}finally{spec.clearPassword();}
    }
    void prompt(boolean setup,Runnable success,Runnable cancel){
        boolean checking=enabled();
        EditText field=new EditText(host);
        field.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        field.setSaveEnabled(false);
        field.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(8)});
        var dialog=new TvDialog(host).setTitle(checking?R.string.enter_pin:R.string.create_pin)
            .setView(field).setCancelable(false).setNegativeButton(android.R.string.cancel,(d,i)->cancel.run())
            .setPositiveButton(android.R.string.ok,null).show();
        var ok=dialog.getButton(-1);
        ok.setOnClickListener(v->{
            String value=ChannelText.fold(field.getText().toString());
            if(!value.matches("[0-9]{4,8}")||state.getLong("next",0)>System.currentTimeMillis()){
                field.setError(host.getString(R.string.bad_pin));return;
            }
            ok.setEnabled(false);
            new Thread(()->{
                try{
                    byte[] salt=checking?Base64.decode(state.getString("salt",""),Base64.NO_WRAP):new java.security.SecureRandom().generateSeed(16);
                    String hash=derive(value,salt);
                    boolean pass=!checking||MessageDigest.isEqual(Base64.decode(hash,0),Base64.decode(state.getString("hash",""),0));
                    host.runOnUiThread(()->{
                        if(!dialog.isShowing()||host.isDestroyed())return;
                        if(!pass){
                            state.edit().putLong("next",System.currentTimeMillis()+3000).apply();
                            field.setText("");field.setError(host.getString(R.string.bad_pin));ok.setEnabled(true);return;
                        }
                        if(setup){
                            if(checking)state.edit().clear().apply();
                            else state.edit().putString("salt",Base64.encodeToString(salt,Base64.NO_WRAP)).putString("hash",hash).apply();
                        }
                        dialog.dismiss();success.run();
                    });
                }catch(Exception e){host.runOnUiThread(()->{if(dialog.isShowing()){dialog.dismiss();cancel.run();}});}
            },"RahaUnlock").start();
        });
    }
}
