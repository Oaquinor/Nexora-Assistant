package com.ojunny.nexora;

import android.content.Context;
import android.content.SharedPreferences;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.LinkedHashSet;

/** Only task IDs/dismissal times and the explicit detection toggle persist. Notice proposals are memory-only. */
final class ProactiveStore {
    private final SharedPreferences prefs;private final Context ctx;
    private static final LinkedHashSet<String> dismissedNotices=new LinkedHashSet<>();
    ProactiveStore(Context c){ctx=c.getApplicationContext();prefs=ctx.getSharedPreferences("proactive_local",Context.MODE_PRIVATE);}
    boolean detection(){return prefs.getBoolean("detect_notifications",false);}
    boolean setDetection(boolean enabled){SharedPreferences.Editor edit=prefs.edit().putBoolean("detect_notifications",enabled);if(!enabled)edit.remove("alert_enabled").remove("alert_enabled_at");boolean ok=edit.commit();if(ok&&!enabled){clearNotices();ProactiveAlertManager.cancel(ctx);}return ok;}
    boolean alerts(){return detection()&&prefs.getBoolean("alert_enabled",false);}
    long alertsEnabledAt(){return prefs.getLong("alert_enabled_at",Long.MAX_VALUE);}
    boolean setAlerts(boolean enabled){if(enabled&&!detection())return false;SharedPreferences.Editor edit=prefs.edit().putBoolean("alert_enabled",enabled);if(enabled)edit.putLong("alert_enabled_at",System.currentTimeMillis());else edit.remove("alert_enabled_at");boolean ok=edit.commit();if(ok&&!enabled)ProactiveAlertManager.cancel(ctx);return ok;}
    long dismissedUntil(String taskId){return prefs.getLong("dismiss_"+taskId,0);}
    boolean defer(String taskId){return prefs.edit().putLong("dismiss_"+taskId,System.currentTimeMillis()+ProactivePolicy.DISMISS_MS).commit();}
    void forget(String taskId){prefs.edit().remove("dismiss_"+taskId).apply();}
    private static String digest(String app,String text){
        try{byte[] h=MessageDigest.getInstance("SHA-256").digest((app+"\n"+ProactivePolicy.normalize(text)).getBytes(StandardCharsets.UTF_8));return android.util.Base64.encodeToString(h,android.util.Base64.NO_WRAP);}
        catch(java.security.NoSuchAlgorithmException e){return "";}
    }
    boolean noticeDismissed(String app,String text){synchronized(dismissedNotices){return dismissedNotices.contains(digest(app,text));}}
    void dismissNotice(String app,String text){synchronized(dismissedNotices){String id=digest(app,text);if(id.isEmpty())return;dismissedNotices.add(id);while(dismissedNotices.size()>100)dismissedNotices.remove(dismissedNotices.iterator().next());}ProactiveAlertManager.cancel(ctx);}
    static void clearNotices(){synchronized(dismissedNotices){dismissedNotices.clear();}}
}
