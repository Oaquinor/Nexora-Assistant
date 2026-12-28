package com.ojunny.nexora.qa;

import android.app.*;
import android.os.Bundle;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import java.nio.charset.StandardCharsets;
import java.util.Collections;

/** No accounts, network, history, or real messaging. Synthetic UI/consent fixture for a CI emulator. */
public final class FixtureActivity extends Activity {
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        if(!getFileStreamPath("replies.txt").exists())try(java.io.FileOutputStream out=openFileOutput("replies.txt",MODE_PRIVATE)){out.write("0".getBytes(StandardCharsets.UTF_8));}
        catch(java.io.IOException e){throw new IllegalStateException(e);}
        Person self=new Person.Builder().setName("Usuario QA").setKey("qa-self").build();
        Person other=new Person.Builder().setName("Contacto QA").setKey("qa-other").build();
        ShortcutManager shortcuts=getSystemService(ShortcutManager.class);
        if(shortcuts!=null)shortcuts.setDynamicShortcuts(Collections.singletonList(
            new ShortcutInfo.Builder(this,"qa-individual-chat").setShortLabel("Conversacion QA")
                .setIntent(new Intent(this,FixtureActivity.class).setAction(Intent.ACTION_VIEW)).setLongLived(true).setPerson(other).build()));
        NotificationManager manager=getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel("qa","QA local",NotificationManager.IMPORTANCE_HIGH));
        String message=getIntent().getBooleanExtra("second",false)?"Please send the draft tomorrow":"Por favor revisa el informe mañana";
        RemoteInput input=new RemoteInput.Builder("qa-reply").setLabel("Respuesta QA").setAllowFreeFormInput(true).build();
        PendingIntent reply=PendingIntent.getBroadcast(this,1,new Intent(this,ReplyReceiver.class),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_MUTABLE);
        Notification.Action action=new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this,android.R.drawable.ic_menu_send),"Responder",reply)
            .addRemoteInput(input).setAllowGeneratedReplies(false).setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY).build();
        Notification.MessagingStyle style=new Notification.MessagingStyle(self).setGroupConversation(false)
            .addMessage(message,System.currentTimeMillis(),other);
        Notification n=new Notification.Builder(this,"qa").setSmallIcon(android.R.drawable.ic_dialog_email)
            .setContentTitle("Contacto QA").setContentText(message).setCategory(Notification.CATEGORY_MESSAGE)
            .setStyle(style).setShortcutId("qa-individual-chat").addAction(action).setAutoCancel(false).build();
        manager.notify(91,n);
        finish();
    }
}
