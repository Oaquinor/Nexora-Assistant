package com.ojunny.nexora;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.Build;
import java.util.Date;
import java.util.UUID;
import java.text.DateFormat;
import java.time.ZoneId;

/** Approximate local alarms, user-bounded follow-ups and single-use notification actions. */
final class ReminderManager {
    static final String CHANNEL="nexora_reminders", ACTION="com.ojunny.nexora.TASK_REMINDER", OPEN="com.ojunny.nexora.OPEN_TASKS";
    static final String SNOOZE="com.ojunny.nexora.REMINDER_SNOOZE", DONE="com.ojunny.nexora.REMINDER_DONE";
    private static final Object LOCK=new Object();
    private final Context ctx;
    private final SharedPreferences prefs;
    private final AlarmManager alarms;
    private final NotificationManager notices;
    ReminderManager(Context context){
        ctx=context.getApplicationContext();prefs=ctx.getSharedPreferences("task_reminders",Context.MODE_PRIVATE);
        alarms=ctx.getSystemService(AlarmManager.class);notices=ctx.getSystemService(NotificationManager.class);
        notices.createNotificationChannel(new NotificationChannel(CHANNEL,"Recordatorios personales",NotificationManager.IMPORTANCE_DEFAULT));
    }
    static boolean fastQa(){return BuildConfig.FAST_FOLLOWUP_QA&&BuildConfig.DEBUG&&(Build.HARDWARE.contains("ranchu")||Build.HARDWARE.contains("goldfish"));}
    int snoozeMinutes(){return fastQa()?1:15;}
    boolean allowed(){
        NotificationChannel channel=notices.getNotificationChannel(CHANNEL);
        return (Build.VERSION.SDK_INT<33||ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)==android.content.pm.PackageManager.PERMISSION_GRANTED)
            &&notices.areNotificationsEnabled()&&channel!=null&&channel.getImportance()!=NotificationManager.IMPORTANCE_NONE;
    }
    long at(String id){return prefs.getLong("due_"+id,0);}
    long last(String id){return prefs.getLong("last_"+id,0);}
    String state(String id){return prefs.getString("state_"+id,"");}
    private String kind(String id){return prefs.getString("kind_"+id,"first");}
    private String alarmNonce(String id){return prefs.getString("alarm_"+id,"");}
    int interval(String id){return prefs.getInt("interval_"+id,0);}
    int remaining(String id){return prefs.getInt("remaining_"+id,0);}
    int total(String id){return prefs.getInt("total_"+id,0);}
    boolean paused(){return prefs.getBoolean("followup_paused",false);}
    boolean quietEnabled(){return prefs.getBoolean("quiet_enabled",true);}
    int quietStart(){return prefs.getInt("quiet_start",FollowUpPolicy.QUIET_START);}
    int quietEnd(){return prefs.getInt("quiet_end",FollowUpPolicy.QUIET_END);}
    private static String date(long value){return DateFormat.getDateTimeInstance(DateFormat.MEDIUM,DateFormat.SHORT).format(new Date(value));}
    String label(String id){
        long at=at(id);String state=state(id);StringBuilder out=new StringBuilder();
        if(at>0){out.append("repeat".equals(kind(id))?(paused()?"Seguimiento en pausa":"Próximo seguimiento: "+date(at)):"Aviso previsto: "+date(at));if(!allowed())out.append(" · Notificaciones desactivadas");}
        else out.append(switch(state){case "notified"->"Aviso emitido a Android";case "blocked"->"Aviso no emitido: notificaciones desactivadas o no disponible";case "expired"->"Aviso vencido mientras el dispositivo no estaba disponible";default->"";});
        if(interval(id)>0){if(out.length()>0)out.append("\n");out.append("Cada ").append(interval(id)).append(" min · ").append(remaining(id)).append(" de ").append(total(id)).append(" repeticiones disponibles");}
        if(last(id)>0){if(out.length()>0)out.append("\n");out.append("Último aviso: ").append(date(last(id)));}
        long eventAt=prefs.getLong("event_at_"+id,0);String event=prefs.getString("event_"+id,"");
        if(eventAt>0&&!event.isEmpty()){if(out.length()>0)out.append("\n");out.append(event).append(": ").append(date(eventAt));}
        return out.toString();
    }
    String historyLabel(String id){
        StringBuilder out=new StringBuilder();for(String item:prefs.getString("history_"+id,"").split(";")){
            String[] parts=item.split("\\|",2);if(parts.length!=2)continue;try{if(out.length()>0)out.append("\n");out.append(date(Long.parseLong(parts[0]))).append(" · ").append(eventLabel(parts[1]));}catch(NumberFormatException ignored){}
        }return out.toString();
    }
    private String eventLabel(String code){return switch(code){case "initial"->"Aviso emitido a Android";case "repeat"->"Seguimiento emitido a Android";case "snoozed"->"Pospuesto desde notificación";case "done"->"Completado desde notificación";case "done_ui"->"Completado en Mi día";case "cancel"->"Recordatorio cancelado";default->"Aviso local";};}
    private SharedPreferences.Editor addEvent(SharedPreferences.Editor edit,String id,String code,long at){
        java.util.ArrayList<String> items=new java.util.ArrayList<>();for(String item:prefs.getString("history_"+id,"").split(";"))if(!item.isEmpty())items.add(item);
        items.add(at+"|"+code);while(items.size()>8)items.remove(0);
        return edit.putString("history_"+id,String.join(";",items));
    }
    private void clearPlanWithEvent(String id,String code,long now){
        long due=at(id);String nonce=alarmNonce(id);SharedPreferences.Editor e=prefs.edit();
        for(String prefix:new String[]{"due_","alarm_","kind_","state_","action_","interval_","remaining_","total_"})e.remove(prefix+id);
        if(addEvent(e,id,code,now).putString("event_"+id,eventLabel(code)).putLong("event_at_"+id,now).commit()){cancelAlarm(id,due,nonce);notices.cancel(id,1);}
    }
    void cancelReminder(String id){synchronized(LOCK){if(FollowUpPolicy.validNonce(id))clearPlanWithEvent(id,"cancel",System.currentTimeMillis());}}
    void completeFromUi(String id){synchronized(LOCK){if(FollowUpPolicy.validNonce(id)&&(at(id)>0||last(id)>0||!historyLabel(id).isEmpty()))clearPlanWithEvent(id,"done_ui",System.currentTimeMillis());}}
    private TaskStore.Task openTask(String id){if(!FollowUpPolicy.validNonce(id))return null;for(TaskStore.Task t:new TaskStore(ctx).read())if(t.id.equals(id)&&!t.done)return t;return null;}
    private PendingIntent alarm(String id,long when,String nonce,int flags){
        Intent i=new Intent(ctx,ReminderReceiver.class).setAction(ACTION).setData(Uri.parse("nexora://reminder/"+id+"/"+when+"/"+nonce)).putExtra("id",id).putExtra("when",when).putExtra("nonce",nonce);
        return PendingIntent.getBroadcast(ctx,0,i,flags|PendingIntent.FLAG_IMMUTABLE);
    }
    private void arm(String id,long when,String nonce){alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,when,alarm(id,when,nonce,PendingIntent.FLAG_UPDATE_CURRENT));}
    private void cancelAlarm(String id,long when,String nonce){
        if(when<=0||!FollowUpPolicy.validNonce(nonce))return;
        PendingIntent pi=alarm(id,when,nonce,PendingIntent.FLAG_NO_CREATE);
        if(pi!=null){alarms.cancel(pi);pi.cancel();}
    }
    private long adjusted(long when){return FollowUpPolicy.nextAllowed(when,quietEnabled(),quietStart(),quietEnd(),ZoneId.systemDefault());}
    /** Commit the occurrence and generation before obsolete alarms can act. */
    private boolean replace(String id,long when,String kind,SharedPreferences.Editor edit,boolean clearAction){
        long old=at(id);String oldNonce=alarmNonce(id),nonce=UUID.randomUUID().toString();
        if("repeat".equals(kind))when=adjusted(when);
        boolean armNow=!("repeat".equals(kind)&&paused());
        try{if(armNow)arm(id,when,nonce);}catch(RuntimeException ex){return false;}
        edit.putLong("due_"+id,when).putString("alarm_"+id,nonce).putString("kind_"+id,kind).putString("state_"+id,armNow?"scheduled":"paused");
        if(clearAction)edit.remove("action_"+id);
        if(!edit.commit()){if(armNow)cancelAlarm(id,when,nonce);return false;}
        cancelAlarm(id,old,oldNonce);if(clearAction)notices.cancel(id,1);return true;
    }
    boolean schedule(String id,long when){return schedule(id,when,0,0);}
    boolean schedule(String id,long when,int interval,int repeatCount){synchronized(LOCK){
        if(!allowed()||openTask(id)==null||!ReminderPolicy.validSchedule(when,System.currentTimeMillis())||!FollowUpPolicy.validPlan(interval,repeatCount,fastQa()))return false;
        SharedPreferences.Editor edit=prefs.edit().putInt("interval_"+id,interval).putInt("remaining_"+id,repeatCount).putInt("total_"+id,repeatCount)
            .remove("event_"+id).remove("event_at_"+id);
        return replace(id,when,"first",edit,true);
    }}
    void cancel(String id){synchronized(LOCK){
        if(!FollowUpPolicy.validNonce(id))return;
        long prior=at(id);String old=alarmNonce(id);
        SharedPreferences.Editor e=prefs.edit();for(String prefix:new String[]{"due_","alarm_","kind_","state_","action_","last_","interval_","remaining_","total_","event_","event_at_","history_"})e.remove(prefix+id);
        if(e.commit()){cancelAlarm(id,prior,old);notices.cancel(id,1);}
    }}
    private void stopSequence(String id,String state){long old=at(id);String nonce=alarmNonce(id);
        if(prefs.edit().remove("due_"+id).remove("alarm_"+id).remove("kind_"+id).remove("action_"+id).putInt("remaining_"+id,0).putString("state_"+id,state).commit()){
            cancelAlarm(id,old,nonce);notices.cancel(id,1);
        }
    }
    void restore(){synchronized(LOCK){
        for(TaskStore.Task t:new TaskStore(ctx).read()){
            long due=at(t.id);if(t.done){if(due>0||!prefs.getString("action_"+t.id,"").isEmpty())cancel(t.id);continue;}if(due<=0)continue;
            try{
                if(!allowed()){stopSequence(t.id,"blocked");continue;}
                if(!FollowUpPolicy.validNonce(alarmNonce(t.id))){
                    // Previous versions saved a timestamp only; do not resurrect expired alerts.
                    if(System.currentTimeMillis()-due>ReminderPolicy.MAX_LATENESS){stopSequence(t.id,"expired");continue;}
                    if(!replace(t.id,Math.max(due,System.currentTimeMillis()+1000L),"first",prefs.edit(),true))continue;
                    due=at(t.id);
                }
                if("repeat".equals(kind(t.id))&&paused()){cancelAlarm(t.id,due,alarmNonce(t.id));continue;}
                if(due<=System.currentTimeMillis())fire(t.id,due,alarmNonce(t.id));else arm(t.id,due,alarmNonce(t.id));
            }catch(RuntimeException ignored){}
        }
    }}
    boolean setPaused(boolean value){synchronized(LOCK){
        if(!prefs.edit().putBoolean("followup_paused",value).commit())return false;if(value)ProactiveAlertManager.cancel(ctx);
        for(TaskStore.Task t:new TaskStore(ctx).read())if(!t.done&&at(t.id)>0&&"repeat".equals(kind(t.id))){
            if(value){cancelAlarm(t.id,at(t.id),alarmNonce(t.id));prefs.edit().putString("state_"+t.id,"paused").commit();}
            else if(allowed()){
                long when=Math.max(at(t.id),System.currentTimeMillis()+Math.max(1,interval(t.id))*FollowUpPolicy.MINUTE);
                if(!replace(t.id,when,"repeat",prefs.edit(),false))stopSequence(t.id,"blocked");
            }else stopSequence(t.id,"blocked");
        }
        return true;
    }}
    boolean setQuiet(boolean enabled,int start,int end){synchronized(LOCK){
        if(start<0||start>=1440||end<0||end>=1440||(enabled&&start==end))return false;
        if(!prefs.edit().putBoolean("quiet_enabled",enabled).putInt("quiet_start",start).putInt("quiet_end",end).commit())return false;if(FollowUpPolicy.quietAt(System.currentTimeMillis(),enabled,start,end,ZoneId.systemDefault()))ProactiveAlertManager.cancel(ctx);
        for(TaskStore.Task t:new TaskStore(ctx).read())if(!t.done&&at(t.id)>0&&"repeat".equals(kind(t.id))){
            long next=adjusted(Math.max(at(t.id),System.currentTimeMillis()+1000L));
            if(!replace(t.id,next,"repeat",prefs.edit(),false))stopSequence(t.id,"blocked");
        }
        return true;
    }}
    private PendingIntent action(String id,String nonce,String type){
        Intent i=new Intent(ctx,ReminderReceiver.class).setAction(type).setData(Uri.parse("nexora://reminder-action/"+id+"/"+nonce+"/"+type))
            .putExtra("id",id).putExtra("nonce",nonce);
        return PendingIntent.getBroadcast(ctx,0,i,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    }
    void act(String id,String nonce,String type){synchronized(LOCK){
        long now=System.currentTimeMillis();
        if(!FollowUpPolicy.validNonce(id)||!FollowUpPolicy.validAction(prefs.getString("action_"+id,""),nonce,last(id),now,openTask(id)!=null))return;
        if(!allowed()){stopSequence(id,"blocked");return;}
        if(DONE.equals(type)){
            try{if(new TaskStore(ctx).complete(id))clearPlanWithEvent(id,"done",now);}catch(RuntimeException ignored){}
        }else if(SNOOZE.equals(type)){
            if(!allowed()){stopSequence(id,"blocked");return;}
            long next=now+snoozeMinutes()*FollowUpPolicy.MINUTE;
            boolean pendingRepeat=at(id)>0&&("repeat".equals(kind(id))||"snooze_repeat".equals(kind(id)))&&remaining(id)>0;
            // Explicit snooze replaces the pending occurrence; it never resets the automatic budget.
            if(!replace(id,next,pendingRepeat?"snooze_repeat":"snooze",addEvent(prefs.edit(),id,"snoozed",now).putString("event_"+id,"Pospuesto desde notificación").putLong("event_at_"+id,now),true))stopSequence(id,"blocked");
        }
    }}
    void fire(String id,long when,String nonce){synchronized(LOCK){
        if(!FollowUpPolicy.validNonce(id)||!FollowUpPolicy.validAlarm(at(id),when,alarmNonce(id),nonce))return;
        TaskStore.Task t=openTask(id);long now=System.currentTimeMillis();String kind=kind(id);
        String result=ReminderPolicy.dueState(at(id),when,now,t!=null,allowed());
        if(result.equals("ignore")){if(t==null)cancel(id);return;}
        if(!result.equals("notify")){stopSequence(id,result);return;}
        if("repeat".equals(kind)){
            if(remaining(id)<=0||!FollowUpPolicy.validPlan(interval(id),total(id),fastQa())){stopSequence(id,"expired");return;}
            if(paused()){prefs.edit().putString("state_"+id,"paused").commit();return;}
            long next=adjusted(now);if(next>now){if(!replace(id,next,"repeat",prefs.edit(),false))stopSequence(id,"blocked");return;}
        }
        int remaining=FollowUpPolicy.remainingAfter(kind,remaining(id));String actionNonce=UUID.randomUUID().toString();
        // Consume occurrence before posting; a duplicate broadcast cannot dispatch twice.
        if(!prefs.edit().remove("due_"+id).remove("kind_"+id).remove("alarm_"+id).putString("state_"+id,"notified")
                .putString("action_"+id,actionNonce).putInt("remaining_"+id,remaining).commit())return;
        try{
            Intent launch=new Intent(ctx,MainActivity.class).setAction(OPEN).setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent open=PendingIntent.getActivity(ctx,0,launch,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            Notification publicNotice=new Notification.Builder(ctx,CHANNEL).setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("Nexora").setContentText("Tienes un recordatorio").build();
            Notification n=new Notification.Builder(ctx,CHANNEL).setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("repeat".equals(kind)?"Seguimiento de Nexora":"Recordatorio de Nexora").setContentText(t.title).setStyle(new Notification.BigTextStyle().bigText(t.title))
                .setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(publicNotice).setContentIntent(open).setAutoCancel(true)
                .addAction(new Notification.Action.Builder(android.R.drawable.ic_menu_recent_history,"Posponer "+snoozeMinutes()+" min",action(id,actionNonce,SNOOZE)).build())
                .addAction(new Notification.Action.Builder(android.R.drawable.checkbox_on_background,"Hecho",action(id,actionNonce,DONE)).build()).build();
            notices.notify(id,1,n);
        }catch(RuntimeException ex){stopSequence(id,"blocked");return;}
        if(!addEvent(prefs.edit().putLong("last_"+id,now),id,"repeat".equals(kind)?"repeat":"initial",now).commit()){stopSequence(id,"blocked");return;}
        if(remaining>0&&FollowUpPolicy.validPlan(interval(id),total(id),fastQa())){
            long next=FollowUpPolicy.nextAfterDelivery(now,interval(id),quietEnabled(),quietStart(),quietEnd(),ZoneId.systemDefault());
            if(!replace(id,next,"repeat",prefs.edit(),false))prefs.edit().putInt("remaining_"+id,0).putString("state_"+id,"blocked").commit();
        }
    }}
}
