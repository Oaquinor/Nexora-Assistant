package com.ojunny.nexora;

import java.util.Objects;

/** Narrow, deterministic policy for a user-approved local auto-reply. No AI text enters it. */
final class ReplyPolicy {
    static final long MINUTE=60000L;
    static final long COOLDOWN=15*MINUTE;
    static final long MAX_AGE=2*MINUTE;
    static boolean supportedApp(String pkg){return "com.whatsapp".equals(pkg)||"com.whatsapp.w4b".equals(pkg);}
    static boolean readableApp(String pkg){return supportedApp(pkg)||"com.google.android.gm".equals(pkg)||"com.google.android.apps.messaging".equals(pkg)||"org.telegram.messenger".equals(pkg)||"org.thoughtcrime.securesms".equals(pkg);}
    static boolean eligible(String pkg,String shortcut,String sender,boolean group,boolean incoming,boolean replyAvailable){
        return supportedApp(pkg)&&shortcut!=null&&!shortcut.isEmpty()&&sender!=null&&!sender.isEmpty()&&!group&&incoming&&replyAvailable;
    }
    static boolean shouldReply(String selectedPackage,String selectedShortcut,String selectedSender,long enabledAt,long expiresAt,long lastReply,long now,
                               String pkg,String shortcut,String sender,long messageTime,boolean group,boolean incoming,boolean replyAvailable){
        if(!eligible(pkg,shortcut,sender,group,incoming,replyAvailable))return false;
        if(!Objects.equals(selectedPackage,pkg)||!Objects.equals(selectedShortcut,shortcut)||!Objects.equals(selectedSender,sender))return false;
        if(now<enabledAt||now>=expiresAt||messageTime<=enabledAt||messageTime>now+5000L||now-messageTime>MAX_AGE)return false;
        return lastReply<=0L||now-lastReply>=COOLDOWN;
    }
}
