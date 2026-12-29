package com.ojunny.nexora;

import android.app.*;
import android.content.*;
import android.os.Build;
import java.time.ZoneId;

/** Private, generic alert. No recipient, message body or model output in notification. */
final class ContextReviewNotice {
    static final String OPEN="com.ojunny.nexora.OPEN_MESSAGES";
    private static final String CHANNEL="nexora_context_review",TAG="nexora-context-review";
    static boolean show(Context c){
        try{
            ReminderManager r=new ReminderManager(c);
            if(r.paused()||FollowUpPolicy.quietAt(System.currentTimeMillis(),r.quietEnabled(),r.quietStart(),r.quietEnd(),ZoneId.systemDefault()))return false;
            NotificationManager manager=c.getSystemService(NotificationManager.class);
            if((Build.VERSION.SDK_INT>=33&&c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)||!manager.areNotificationsEnabled())return false;
            manager.createNotificationChannel(new NotificationChannel(CHANNEL,"Mensajes por revisar",NotificationManager.IMPORTANCE_DEFAULT));
            NotificationChannel channel=manager.getNotificationChannel(CHANNEL);if(channel==null||channel.getImportance()==NotificationManager.IMPORTANCE_NONE)return false;
            Intent intent=new Intent(c,MainActivity.class).setAction(OPEN).setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent open=PendingIntent.getActivity(c,126,intent,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            Notification publicVersion=new Notification.Builder(c,CHANNEL).setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("Nexora").setContentText("Tienes un aviso").build();
            Notification n=new Notification.Builder(c,CHANNEL).setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("Nexora · mensaje por revisar")
                .setContentText("Abre Mensajería para decidir cómo responder.").setPublicVersion(publicVersion).setVisibility(Notification.VISIBILITY_PRIVATE).setAutoCancel(true).setContentIntent(open).build();
            manager.notify(TAG,3,n);return true;
        }catch(RuntimeException e){return false;}
    }
    static void cancel(Context c){try{c.getSystemService(NotificationManager.class).cancel(TAG,3);}catch(RuntimeException ignored){}}
}
