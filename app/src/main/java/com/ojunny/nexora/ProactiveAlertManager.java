package com.ojunny.nexora;

import android.app.*;
import android.content.*;
import android.os.Build;
import java.time.ZoneId;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;

/** Optional generic signal about a NEW allowed notification; never reschedules old messages. */
final class ProactiveAlertManager {
    static final String OPEN="com.ojunny.nexora.OPEN_PROACTIVE", CHANNEL="nexora_proactive";
    private static final String TAG="nexora-suggestion";
    private static final Object LOCK=new Object();
    private static final LinkedHashSet<String> recent=new LinkedHashSet<>(); // ephemeral hashes only
    private static String currentKey="";
    static void onPosted(Context context,NotificationInboxService.Entry entry){synchronized(LOCK){
        Context c=context.getApplicationContext();ProactiveStore store=new ProactiveStore(c);
        if(!store.detection()||!store.alerts()||entry==null||!new AutomationStore(c).allowedPackage(entry.pkg))return;
        long now=System.currentTimeMillis();long enabledAt=store.alertsEnabledAt();
        if(!ProactiveAlertPolicy.fresh(entry.time,enabledAt,now)||ProactivePolicy.detect(entry.text,entry.time,now,true)==null||store.noticeDismissed(entry.pkg,entry.text))return;
        ReminderManager r=new ReminderManager(c);
        if(r.paused()||FollowUpPolicy.quietAt(now,r.quietEnabled(),r.quietStart(),r.quietEnd(),ZoneId.systemDefault()))return;
        NotificationManager manager=c.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL,"Sugerencias de tareas",NotificationManager.IMPORTANCE_DEFAULT));
        NotificationChannel ch=manager.getNotificationChannel(CHANNEL);
        if((Build.VERSION.SDK_INT>=33&&c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)||!manager.areNotificationsEnabled()||ch==null||ch.getImportance()==NotificationManager.IMPORTANCE_NONE)return;
        String hash;
        try{hash=android.util.Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest((entry.pkg+"\n"+ProactivePolicy.normalize(entry.text)).getBytes(StandardCharsets.UTF_8)),android.util.Base64.NO_WRAP);}
        catch(Exception e){return;}
        SharedPreferences p=c.getSharedPreferences("proactive_alert_quota",Context.MODE_PRIVATE);
        ProactiveAlertPolicy.Quota next=ProactiveAlertPolicy.reserve(new ProactiveAlertPolicy.Quota(p.getLong("window",0),p.getInt("count",0),p.getLong("last",0)),now,true,recent.contains(hash));
        if(next==null||!p.edit().putLong("window",next.start()).putInt("count",next.count()).putLong("last",next.last()).commit())return;
        recent.add(hash);while(recent.size()>64)recent.remove(recent.iterator().next());
        currentKey=entry.key;
        try{
            Intent launch=new Intent(c,MainActivity.class).setAction(OPEN).setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent open=PendingIntent.getActivity(c,82,launch,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            Notification publicNotice=new Notification.Builder(c,CHANNEL).setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("Nexora").setContentText("Tienes una sugerencia").build();
            Notification notice=new Notification.Builder(c,CHANNEL).setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("Nexora detectó una posible tarea")
                .setContentText("Abre Asistente proactivo para revisar.").setPublicVersion(publicNotice).setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(open).setAutoCancel(true).build();
            manager.notify(TAG,2,notice);
        }catch(RuntimeException ignored){currentKey="";}
    }}
    static void cancel(Context c){synchronized(LOCK){currentKey="";c.getSystemService(NotificationManager.class).cancel(TAG,2);}}
    static void removed(Context c,String key){synchronized(LOCK){if(key!=null&&key.equals(currentKey))cancel(c);}}
}
