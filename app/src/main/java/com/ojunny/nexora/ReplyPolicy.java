package com.ojunny.nexora;

import java.util.Objects;

/** Narrow, deterministic policy for a user-approved local auto-reply. No AI text enters it. */
final class ReplyPolicy {
    static final long MINUTE=60000L;
    static final long COOLDOWN=15*MINUTE;
    static final long MAX_AGE=2*MINUTE;
    static boolean supportedApp(String pkg){return "com.whatsapp".equals(pkg)||"com.whatsapp.w4b".equals(pkg);}
    static final java.util.List<String> READABLE=java.util.Collections.unmodifiableList(java.util.Arrays.asList("com.whatsapp","com.whatsapp.w4b","com.google.android.gm","com.google.android.apps.messaging","org.telegram.messenger","org.thoughtcrime.securesms"));
    static boolean readableApp(String pkg){return pkg!=null&&READABLE.contains(pkg);}
    static boolean consentedApp(String pkg,boolean inboxEnabled,java.util.Set<String> selected){return inboxEnabled&&readableApp(pkg)&&selected!=null&&selected.contains(pkg);}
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
