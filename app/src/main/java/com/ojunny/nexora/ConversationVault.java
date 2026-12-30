package com.ojunny.nexora;

import android.content.*;
import android.security.keystore.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import java.security.*;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.json.*;

/** AES-GCM encrypted transcript records scoped by provider+registration, never pooled. */
final class ConversationVault {
    private static final String ALIAS="nexora.transcript.v1";
    private final SharedPreferences prefs;
    ConversationVault(Context c){prefs=c.getSharedPreferences("conversation_vault",Context.MODE_PRIVATE);}
    boolean enabled(){return prefs.getBoolean("history",true);}
    void enabled(boolean value){if(!value)clearAll();prefs.edit().putBoolean("history",value).commit();}
    private SecretKey key()throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);if(ks.containsAlias(ALIAS))return (SecretKey)ks.getKey(ALIAS,null);
        KeyGenerator g=KeyGenerator.getInstance("AES","AndroidKeyStore");g.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());return g.generateKey();
    }
    static String scope(String kind,String id)throws Exception{return "record_"+Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest((kind+"|"+id).getBytes(StandardCharsets.UTF_8)));}
    Conversation read(String scope)throws Exception{
        if(!enabled()||scope.isEmpty())return new Conversation();String raw=prefs.getString(scope,"");if(raw.isEmpty())return new Conversation();
        String[] p=raw.split(":",2);Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.getDecoder().decode(p[0])));c.updateAAD(scope.getBytes(StandardCharsets.UTF_8));
        return Conversation.decode(new JSONArray(new String(c.doFinal(Base64.getDecoder().decode(p[1])),StandardCharsets.UTF_8)));
    }
    void write(String scope,Conversation transcript)throws Exception{
        if(!enabled()||scope.isEmpty())return;Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key());c.updateAAD(scope.getBytes(StandardCharsets.UTF_8));
        String value=Base64.getEncoder().encodeToString(c.getIV())+":"+Base64.getEncoder().encodeToString(c.doFinal(transcript.encode().toString().getBytes(StandardCharsets.UTF_8)));
        if(!prefs.edit().putString(scope,value).commit())throw new IllegalStateException("No se pudo guardar el historial local.");
    }
    /** Called only when the server has verified the live legacy token's identity. */
    void migrateVerified(String oldScope,String newScope)throws Exception{
        if(oldScope.equals(newScope)||oldScope.isEmpty()||newScope.isEmpty()||!enabled())return;
        if(prefs.contains(oldScope)&&!prefs.contains(newScope)){write(newScope,read(oldScope));clear(oldScope);}
    }
    void clear(String scope){if(!scope.isEmpty())prefs.edit().remove(scope).commit();}
    void clearAll(){SharedPreferences.Editor e=prefs.edit();for(String k:prefs.getAll().keySet())if(k.startsWith("record_"))e.remove(k);e.commit();}
}
