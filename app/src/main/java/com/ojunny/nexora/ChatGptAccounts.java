package com.ojunny.nexora;

import android.content.*;
import android.security.keystore.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import java.security.KeyStore;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** One encrypted, atomically committed document; account registrations remain distinct. */
final class ChatGptAccounts {
    private static final String KEY="nexora.chatgpt.accounts.v1";
    private static final Object DOCUMENT_LOCK=new Object();
    private final SharedPreferences prefs;
    ChatGptAccounts(Context c){prefs=c.getSharedPreferences("chatgpt_accounts",Context.MODE_PRIVATE);}
    private SecretKey key()throws Exception{
        KeyStore k=KeyStore.getInstance("AndroidKeyStore");k.load(null);
        if(k.containsAlias(KEY))return (SecretKey)k.getKey(KEY,null);
        KeyGenerator g=KeyGenerator.getInstance("AES","AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(KEY,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());return g.generateKey();
    }
    private JSONObject load()throws Exception{
        String value=prefs.getString("data","");
        if(value.isEmpty())return new JSONObject().put("host","urn:uuid:"+UUID.randomUUID()).put("accounts",new JSONObject());
        String[] p=value.split(":",2);Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.getDecoder().decode(p[0])));
        return new JSONObject(new String(c.doFinal(Base64.getDecoder().decode(p[1])),StandardCharsets.UTF_8));
    }
    private void save(JSONObject d)throws Exception{
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key());
        String value=Base64.getEncoder().encodeToString(c.getIV())+":"+Base64.getEncoder().encodeToString(c.doFinal(d.toString().getBytes(StandardCharsets.UTF_8)));
        if(!prefs.edit().putString("data",value).commit())throw new IllegalStateException("No se guardó la sesión segura.");
    }
    synchronized String host()throws Exception{synchronized(DOCUMENT_LOCK){JSONObject d=load();if(!prefs.contains("data"))save(d);return d.getString("host");}}
    synchronized JSONObject active()throws Exception{JSONObject d=load();return d.getJSONObject("accounts").optJSONObject(d.optString("active"));}
    synchronized JSONObject account(String id)throws Exception{return load().getJSONObject("accounts").optJSONObject(id);}
    synchronized ArrayList<JSONObject> list()throws Exception{
        JSONObject a=load().getJSONObject("accounts");ArrayList<JSONObject> l=new ArrayList<>();Iterator<String> it=a.keys();while(it.hasNext())l.add(a.getJSONObject(it.next()));return l;
    }
    synchronized void activate(JSONObject account)throws Exception{
        synchronized(DOCUMENT_LOCK){JSONObject d=load();ChatGptProtocol.activate(d,account);save(d);}
    }
    /** Refresh results must never reselect an account that was switched or revoked while I/O was in flight. */
    synchronized void replaceIfCurrent(JSONObject previous,JSONObject next)throws Exception{
        synchronized(DOCUMENT_LOCK){
            JSONObject d=load(),active=d.getJSONObject("accounts").optJSONObject(d.optString("active"));
            if(active==null||!active.optString("client").equals(previous.optString("client"))||!active.optString("sub").equals(previous.optString("sub"))
                ||!active.optString("id_token").equals(previous.optString("id_token"))||!active.optString("refresh").equals(previous.optString("refresh"))
                ||!active.optString("manual").equals(previous.optString("manual")))throw new java.io.IOException("La cuenta o el modelo cambió; se descartó la renovación.");
            ChatGptProtocol.activate(d,next);save(d);
        }
    }
    synchronized void signOut(String id)throws Exception{
        synchronized(DOCUMENT_LOCK){JSONObject d=load();ChatGptProtocol.signOut(d,id);save(d);}
    }
    synchronized void selectModel(String id)throws Exception{synchronized(DOCUMENT_LOCK){JSONObject d=load(),a=d.getJSONObject("accounts").optJSONObject(d.optString("active"));if(a==null)throw new IllegalStateException();a.put("manual",id);save(d);}}
    synchronized String label(){try{JSONObject a=active();return a==null?"":a.optString("email","Cuenta ChatGPT")+" · "+suffix(a.getString("client"));}catch(Exception e){return "";}}
    static String suffix(String c){return c.substring(Math.max(0,c.length()-6));}
    synchronized boolean signedIn(){try{JSONObject a=active();return a!=null&&a.has("id_token");}catch(Exception e){return false;}}
    static String stamp(JSONObject a){
        try{if(a==null||!a.has("id_token"))return "";
            return "official:"+Base64.getUrlEncoder().withoutPadding().encodeToString(java.security.MessageDigest.getInstance("SHA-256").digest((a.getString("client")+"|"+a.getString("sub")+"|"+a.getString("id_token")).getBytes(StandardCharsets.UTF_8)));
        }catch(Exception e){return "";}
    }
    synchronized String sessionStamp(){try{return stamp(active());}catch(Exception e){return "";}}
    synchronized boolean plan(){try{JSONObject a=active();return a!=null&&a.has("access")&&ChatGptProtocol.plan(a.optString("scopes"));}catch(Exception e){return false;}}
}
