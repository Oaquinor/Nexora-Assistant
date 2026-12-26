package com.ojunny.nexora;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
public final class ReminderReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context,Intent intent){
        ReminderManager reminders=new ReminderManager(context);
        if(Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction()))reminders.restore();
        else if(ReminderManager.ACTION.equals(intent.getAction()))reminders.fire(intent.getStringExtra("id"),intent.getLongExtra("when",0));
    }
}
