package com.ojunny.nexora;

import android.content.Context;
import android.content.SharedPreferences;

/** One active temporary rule. No incoming message content is retained here. */
final class AutomationStore {
    private static final Object LOCK=new Object();
    private final SharedPreferences p;
    AutomationStore(Context c){p=c.getSharedPreferences("automation",Context.MODE_PRIVATE);}
    boolean inboxEnabled(){return p.getBoolean("inbox_enabled",false);}
    void setInboxEnabled(boolean value){synchronized(LOCK){p.edit().putBoolean("inbox_enabled",value).commit();if(!value)stop();}}
    boolean active(){return inboxEnabled()&&System.currentTimeMillis()<p.getLong("expires",0);}
    String target(){return active()?p.getString("label",""):"";}
    String template(){return active()?p.getString("template",""):"";}
    long expires(){return p.getLong("expires",0);}
    int sentCount(){return p.getInt("sent_count",0);}
    String lastResult(){return p.getString("result","Sin respuestas registradas");}
    void enable(String pkg,String shortcut,String sender,String label,String template,int minutes){
        if(!ReplyPolicy.eligible(pkg,shortcut,sender,false,true,true)||template.trim().isEmpty()||template.length()>500||(minutes!=15&&minutes!=60&&minutes!=240))throw new IllegalArgumentException("Regla no válida");
        synchronized(LOCK){long now=System.currentTimeMillis();if(!inboxEnabled())throw new IllegalStateException("Activar bandeja primero");
            // Preserve global dispatch rate across rule changes. New rule cannot reply to existing messages.
            if(!p.edit().putString("pkg",pkg).putString("shortcut",shortcut).putString("sender",sender).putString("label",label).putString("template",template.trim()).putLong("enabled",now).putLong("expires",now+minutes*ReplyPolicy.MINUTE).commit())throw new IllegalStateException("No se guardó la regla");
        }
    }
    void stop(){synchronized(LOCK){p.edit().remove("pkg").remove("shortcut").remove("sender").remove("label").remove("template").remove("enabled").remove("expires").commit();}}
    boolean reserve(String pkg,String shortcut,String sender,long messageTime,boolean group,boolean incoming,boolean replyAvailable){
        synchronized(LOCK){long now=System.currentTimeMillis();if(!inboxEnabled())return false;
            if(!ReplyPolicy.shouldReply(p.getString("pkg",""),p.getString("shortcut",""),p.getString("sender",""),p.getLong("enabled",0),p.getLong("expires",0),p.getLong("last_dispatch",0),now,pkg,shortcut,sender,messageTime,group,incoming,replyAvailable))return false;
            long hourStart=p.getLong("hour_start",0);int count=p.getInt("hour_count",0);
            if(now-hourStart>=60*ReplyPolicy.MINUTE){hourStart=now;count=0;}
            if(count>=3)return false;
            return p.edit().putLong("last_dispatch",now).putLong("hour_start",hourStart).putInt("hour_count",count+1).putString("result","Preparando respuesta…").commit();
        }
    }
    void record(boolean success){synchronized(LOCK){SharedPreferences.Editor e=p.edit().putString("result",success?"Respuesta entregada a Android (confirmar recepción en WhatsApp)":"Android rechazó la acción; sin reintento automático.");if(success)e.putInt("sent_count",p.getInt("sent_count",0)+1);e.commit();}}
    void clear(){synchronized(LOCK){stop();p.edit().remove("result").remove("sent_count").commit();}}
}
