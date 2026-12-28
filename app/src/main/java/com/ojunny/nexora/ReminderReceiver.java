package com.ojunny.nexora;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
public final class ReminderReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context,Intent intent){
        ReminderManager reminders=new ReminderManager(context);
        String action=intent.getAction();
        if(Intent.ACTION_BOOT_COMPLETED.equals(action))reminders.restore();
        else if(ReminderManager.ACTION.equals(action))reminders.fire(intent.getStringExtra("id"),intent.getLongExtra("when",0),intent.getStringExtra("nonce"));
        else if(ReminderManager.SNOOZE.equals(action)||ReminderManager.DONE.equals(action))reminders.act(intent.getStringExtra("id"),intent.getStringExtra("nonce"),action);
    }
}
