package com.ojunny.nexora;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

final class SecureConfig {
    private static final String ALIAS="nexora.connection.v1";
    private final SharedPreferences prefs;
    SecureConfig(Context c) { prefs=c.getSharedPreferences("connection",Context.MODE_PRIVATE); }
    private SecretKey key() throws Exception {
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore"); ks.load(null);
        if (ks.containsAlias(ALIAS)) return (SecretKey)ks.getKey(ALIAS,null);
        KeyGenerator kg=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        kg.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return kg.generateKey();
    }
    String origin(){return prefs.getString("origin","");}
    boolean paired(){return !origin().isEmpty()&&prefs.contains("token");}
    boolean managed(){return prefs.getBoolean("managed",false);}
    /** Local-only identity of the saved encrypted credential; never a bearer token or network field. */
    String sessionStamp(){
        if(!paired())return "";
        try{byte[] digest=java.security.MessageDigest.getInstance("SHA-256").digest(prefs.getString("token","").getBytes(StandardCharsets.UTF_8));return Base64.encodeToString(digest,Base64.NO_WRAP);}
        catch(java.security.NoSuchAlgorithmException ex){return "";}
    }
    void saveProfile(String name,boolean speak){prefs.edit().putString("name",name.trim().isEmpty()?"Nexora":name.trim().substring(0,Math.min(name.trim().length(),32))).putBoolean("speak",speak).apply();}
    void markManaged(){prefs.edit().putBoolean("managed",true).apply();}
    String model(){return prefs.getString("model","openclaw/default");}
    boolean automatic(){return prefs.getBoolean("model_auto",true);}
    void automatic(boolean v){prefs.edit().putBoolean("model_auto",v).apply();}
    String manualModel(){return prefs.getString("manual_model",model());}
    void manualModel(String m){prefs.edit().putString("manual_model",Endpoint.model(m)).apply();}
    String requestedModel(){return automatic()?"auto":manualModel();}

    String name(){return prefs.getString("name","Nexora");}
    boolean speak(){return prefs.getBoolean("speak",true);}
    String token() throws Exception {
        String encrypted=prefs.getString("token","");
        if(encrypted.isEmpty())return "";
        String[] parts=encrypted.split(":",2);
        if(parts.length!=2)throw new IllegalStateException("Desconecta y configura de nuevo.");
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(parts[0],Base64.NO_WRAP)));
        return new String(c.doFinal(Base64.decode(parts[1],Base64.NO_WRAP)),StandardCharsets.UTF_8);
    }
    String savedAccountId(){return prefs.getString("managed_account_id","");}
    void bindVerifiedAccount(String id)throws Exception{
        if(!ManagedAccountLogin.opaque(id)||!paired()||!prefs.edit().putString("managed_account_id",id).commit())throw new IllegalStateException("No se guardó la identidad verificada.");
    }
    void save(String origin,String model,String name,String token,boolean speak)throws Exception{save(origin,model,name,token,speak,"");}
    void save(String origin,String model,String name,String token,boolean speak,String accountId)throws Exception{
        String url=Endpoint.parse(origin).toString();
        String m=Endpoint.model(model);
        if(token.trim().isEmpty()||token.length()>2048||token.contains("\r")||token.contains("\n"))throw new IllegalArgumentException("Introduce el token de conexión.");
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key());
        String encrypted=Base64.encodeToString(c.getIV(),Base64.NO_WRAP)+":"+Base64.encodeToString(c.doFinal(token.getBytes(StandardCharsets.UTF_8)),Base64.NO_WRAP);
        if(!accountId.isEmpty()&&!ManagedAccountLogin.opaque(accountId))throw new IllegalArgumentException("Identidad de cuenta inválida.");
        if(!prefs.edit().putString("managed_account_id",accountId).putString("origin",url).putString("model",m).putString("name",name.trim().isEmpty()?"Nexora":name.trim().substring(0,Math.min(name.trim().length(),32))).putString("token",encrypted).putBoolean("speak",speak).commit())throw new IllegalStateException("No se guardó la configuración.");
    }
    void disconnect(){prefs.edit().clear().apply();}
}
