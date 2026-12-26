package com.ojunny.nexora;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.Build;
import java.util.Date;
import java.text.DateFormat;

/** Local, approximate reminders, with persisted schedule and no external/network actions. */
final class ReminderManager {
    static final String CHANNEL="nexora_reminders", ACTION="com.ojunny.nexora.TASK_REMINDER", OPEN="com.ojunny.nexora.OPEN_TASKS";
    private final Context ctx;
    private final SharedPreferences prefs;
    private final AlarmManager alarms;
    private final NotificationManager notices;
    ReminderManager(Context context){
        ctx=context.getApplicationContext();
        prefs=ctx.getSharedPreferences("task_reminders",Context.MODE_PRIVATE);
        alarms=ctx.getSystemService(AlarmManager.class);
        notices=ctx.getSystemService(NotificationManager.class);
        notices.createNotificationChannel(new NotificationChannel(CHANNEL,"Recordatorios personales",NotificationManager.IMPORTANCE_DEFAULT));
    }
    boolean allowed(){
        return (Build.VERSION.SDK_INT<33||ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)==android.content.pm.PackageManager.PERMISSION_GRANTED)
            &&notices.areNotificationsEnabled()&&notices.getNotificationChannel(CHANNEL).getImportance()!=NotificationManager.IMPORTANCE_NONE;
    }
    long at(String id){return prefs.getLong("due_"+id,0);}
    String state(String id){return prefs.getString("state_"+id,"");}
    String label(String id){
        long at=at(id);String state=state(id);
        if(at>0)return "Aviso previsto: "+DateFormat.getDateTimeInstance(DateFormat.MEDIUM,DateFormat.SHORT).format(new Date(at))+(allowed()?"":" · Notificaciones desactivadas");
        return switch(state){case "notified"->"Aviso emitido a Android";case "blocked"->"Aviso no emitido: notificaciones desactivadas";case "expired"->"Aviso vencido mientras el dispositivo no estaba disponible";default->"";};
    }
    private TaskStore.Task openTask(String id){
        for(TaskStore.Task t:new TaskStore(ctx).read())if(t.id.equals(id)&&!t.done)return t;
        return null;
    }
    private PendingIntent alarm(String id,long when,int flags){
        Intent i=new Intent(ctx,ReminderReceiver.class).setAction(ACTION).setData(Uri.parse("nexora://reminder/"+id+"/"+when)).putExtra("id",id).putExtra("when",when);
        return PendingIntent.getBroadcast(ctx,0,i,flags|PendingIntent.FLAG_IMMUTABLE);
    }
    private void arm(String id,long when){
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,when,alarm(id,when,PendingIntent.FLAG_UPDATE_CURRENT));
    }
    private void cancelAlarm(String id,long when){
        if(when<=0)return;
        PendingIntent pi=alarm(id,when,PendingIntent.FLAG_NO_CREATE);
        if(pi!=null){alarms.cancel(pi);pi.cancel();}
    }
    boolean schedule(String id,long when){
        if(!allowed()||openTask(id)==null||!ReminderPolicy.validSchedule(when,System.currentTimeMillis()))return false;
        long prior=at(id);
        try{arm(id,when);}catch(RuntimeException ex){return false;}
        if(!prefs.edit().putLong("due_"+id,when).putString("state_"+id,"scheduled").commit()){
            if(prior!=when)cancelAlarm(id,when);
            return false;
        }
        if(prior!=when)cancelAlarm(id,prior);
        notices.cancel(id,1);
        return true;
    }
    void cancel(String id){
        long prior=at(id);
        prefs.edit().remove("due_"+id).remove("state_"+id).commit();
        cancelAlarm(id,prior);notices.cancel(id,1);
    }
    void restore(){
        for(TaskStore.Task t:new TaskStore(ctx).read()){
            long when=at(t.id);if(when<=0)continue;
            if(t.done){cancel(t.id);continue;}
            try{if(when<=System.currentTimeMillis())fire(t.id,when);else arm(t.id,when);}catch(RuntimeException ignored){}
        }
    }
    void fire(String id,long when){
        if(id==null)return;
        TaskStore.Task t=openTask(id);
        String result=ReminderPolicy.dueState(at(id),when,System.currentTimeMillis(),t!=null,allowed());
        if(result.equals("ignore"))return;
        boolean mayNotify=result.equals("notify");
        // Consume before sending, to avoid duplicates if Android delivers the alarm twice.
        if(!prefs.edit().remove("due_"+id).putString("state_"+id,mayNotify?"notified":result).commit())return;
        if(!mayNotify)return;
        try{
            Intent launch=new Intent(ctx,MainActivity.class).setAction(OPEN).setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent open=PendingIntent.getActivity(ctx,0,launch,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            Notification publicNotice=new Notification.Builder(ctx,CHANNEL).setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Nexora").setContentText("Tienes un recordatorio").build();
            Notification n=new Notification.Builder(ctx,CHANNEL).setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Recordatorio de Nexora").setContentText(t.title).setStyle(new Notification.BigTextStyle().bigText(t.title))
                .setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(publicNotice).setContentIntent(open).setAutoCancel(true).build();
            notices.notify(id,1,n);
        }catch(RuntimeException ex){prefs.edit().putString("state_"+id,"blocked").apply();}
    }
}
