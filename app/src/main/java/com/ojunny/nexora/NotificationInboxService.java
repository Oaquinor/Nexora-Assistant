package com.ojunny.nexora;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Person;
import android.app.RemoteInput;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;

/** Android notification access is explicitly enabled by the owner. Only an explicitly armed contextual rule may transmit an eligible future greeting to its bound AI account. */
public final class NotificationInboxService extends NotificationListenerService {
    static final class Entry {
        final String key,pkg,title,text,shortcut,sender;
        final long time;
        final boolean group,incoming,canReply,canAutomate,completePlain;
        final Notification.Action action;
        Entry(String key,String pkg,String title,String text,String shortcut,String sender,long time,boolean group,boolean incoming,boolean completePlain,Notification.Action action){
            this.key=key;this.pkg=pkg;this.title=title;this.text=text;this.shortcut=shortcut;this.sender=sender;this.time=time;this.group=group;this.incoming=incoming;this.completePlain=completePlain;this.action=action;
            this.canReply=action!=null&&ReplyPolicy.supportedApp(pkg);
            this.canAutomate=ReplyPolicy.eligible(pkg,shortcut,sender,group,incoming,canReply);
        }
        ReplyDraftPolicy.Snapshot draftSnapshot(){return new ReplyDraftPolicy.Snapshot(key,pkg,title,text,shortcut,sender,time,group,incoming,canReply,completePlain);}
    }
    private static final Object LOCK=new Object();
    private static final LinkedHashMap<String,Entry> INBOX=new LinkedHashMap<>();
    private static NotificationInboxService instance;
    private static volatile ContextRule currentContext;
    private final java.util.concurrent.ExecutorService contextWorker=java.util.concurrent.Executors.newSingleThreadExecutor();
    private static final class ContextRule {
        final String id,stamp,model,status;final boolean alerts;volatile ConversationRequest pending;long lastAlert;int alertCount;
        ContextRule(String id,String stamp,String model,String status,boolean alerts){this.id=id;this.stamp=stamp;this.model=model;this.status=status;this.alerts=alerts;}
    }
    // The approved status and account/session binding are memory-only, never stored as a background cloud session.
    static boolean contextualLive(){NotificationInboxService s;synchronized(LOCK){s=instance;}ContextRule r=currentContext;
        return s!=null&&r!=null&&new AutomationStore(s).contextCurrent(r.id)&&s.contextAccountCurrent(r);
    }
    static String contextualStatus(){ContextRule r=currentContext;return contextualLive()&&r!=null?r.status:"";}
    static void stopContextual(){
        ContextRule before=currentContext;currentContext=null;if(before!=null&&before.pending!=null)before.pending.cancel();NotificationInboxService service;synchronized(LOCK){service=instance;}if(service!=null)ContextReviewNotice.cancel(service);
    }
    static boolean armContextual(Entry entry,String approvedStatus,String model,String stamp,int minutes,boolean alerts){
        NotificationInboxService s;synchronized(LOCK){s=instance;}
        if(s==null||entry==null||!isCurrentRule(entry)||stamp==null||stamp.isEmpty()||model==null||model.isEmpty())return false;
        String status=AutoContextPolicy.status(approvedStatus);
        ChatGptAccounts accounts=new ChatGptAccounts(s);
        if(!accounts.plan()||!stamp.equals(accounts.sessionStamp())||!model.equals(s.contextModel(accounts)))return false;
        stopContextual();
        String id=new AutomationStore(s).enableContext(entry.pkg,entry.shortcut,entry.sender,entry.title,minutes);
        currentContext=new ContextRule(id,stamp,model,status,alerts);
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(()->{
            ContextRule active=currentContext;if(active!=null&&active.id.equals(id)){stopContextual();new AutomationStore(s).stop();}
        },minutes*ReplyPolicy.MINUTE);return true;
    }
    private String contextModel(ChatGptAccounts accounts){
        try{return new SecureConfig(this).automatic()?"auto":accounts.active().optString("manual");}catch(Exception e){return "";}
    }
    private boolean contextAccountCurrent(ContextRule r){
        try{
            ChatGptAccounts accounts=new ChatGptAccounts(this);
            return currentContext==r&&accounts.plan()&&r.stamp.equals(accounts.sessionStamp())&&r.model.equals(contextModel(accounts));
        }catch(RuntimeException e){return false;}
    }
    private boolean contextFresh(ContextRule r,Entry entry){
        if(!contextAccountCurrent(r)||!new AutomationStore(this).contextNew(r.id,entry.pkg,entry.shortcut,entry.sender,entry.time))return false;
        synchronized(LOCK){if(instance!=this)return false;}
        Entry active=resolve(entry);
        return active!=null&&ReplyDraftPolicy.matches(entry.draftSnapshot(),active.draftSnapshot(),System.currentTimeMillis());
    }
    private void contextualReview(ContextRule r,Entry entry,String reason){
        AutomationStore store=new AutomationStore(this);if(!store.contextNew(r.id,entry.pkg,entry.shortcut,entry.sender,entry.time))return;
        store.contextReview(r.id,reason);
        if(!r.alerts)return;
        long now=System.currentTimeMillis();synchronized(r){
            if(currentContext!=r||!store.contextCurrent(r.id)||r.alertCount>=3||r.lastAlert!=0&&now-r.lastAlert<ReplyPolicy.COOLDOWN)return;
            if(ContextReviewNotice.show(this)){r.lastAlert=now;r.alertCount++;}
        }
    }
    private void contextPosted(AutomationStore store,Entry entry){
        ContextRule r=currentContext;if(r==null||!store.contextNew(r.id,entry.pkg,entry.shortcut,entry.sender,entry.time))return;
        if(!contextAccountCurrent(r)){store.contextReview(r.id,"Sesión cambiada. Detén y vuelve a activar el modo IA.");return;}
        if(!ReplyDraftPolicy.eligible(entry.draftSnapshot(),System.currentTimeMillis()))return;
        if(!AutoContextPolicy.eligible(entry.text)){contextualReview(r,entry,"Mensaje fuera del alcance de IA automática; revísalo personalmente.");return;}
        if(!store.reserveContext(r.id,entry.pkg,entry.shortcut,entry.sender,entry.time,entry.group,entry.incoming,entry.canReply))return;
        ConversationRequest request=new ConversationRequest();r.pending=request;
        contextWorker.submit(()->{
            try{
                if(!contextFresh(r,entry)){store.contextReview(r.id,"El mensaje o la sesión cambió; no se envió nada.");return;}
                ChatGptAccounts accounts=new ChatGptAccounts(this);
                GatewayClient.ChatResult answer=ChatGptClient.chatBound(accounts,r.model,AutoContextPolicy.request(entry.text),request,r.stamp,()->contextFresh(r,entry));
                request.check();String reply=AutoContextPolicy.parse(answer.text,r.status);
                if(reply==null){if(contextFresh(r,entry))contextualReview(r,entry,"La IA requiere revisión; no se respondió automáticamente.");return;}
                new android.os.Handler(android.os.Looper.getMainLooper()).post(()->{
                    if(!request.active()||!contextFresh(r,entry)){store.contextReview(r.id,"El resultado dejó de estar vigente; no se respondió.");return;}
                    store.dispatchContext(r.id,()->contextFresh(r,entry)&&dispatch(entry,reply,false));
                });
            }catch(Exception e){if(contextFresh(r,entry))contextualReview(r,entry,"No se completó la respuesta contextual; revisa el mensaje. Sin reintento.");}
            finally{if(r.pending==request)r.pending=null;}
        });
    }
    static boolean connected(){synchronized(LOCK){return instance!=null;}}
    static List<Entry> snapshot(){synchronized(LOCK){ArrayList<Entry> entries=new ArrayList<>();if(instance!=null){AutomationStore store=new AutomationStore(instance);for(Entry e:INBOX.values())if(store.allowedPackage(e.pkg))entries.add(e);}java.util.Collections.reverse(entries);return entries;}}
    static void clear(){synchronized(LOCK){INBOX.clear();}}
    static String appLabel(String pkg){return switch(pkg){case "com.whatsapp"->"WhatsApp";case "com.whatsapp.w4b"->"WhatsApp Business";case "com.google.android.gm"->"Gmail";case "com.google.android.apps.messaging"->"Mensajes";case "org.telegram.messenger"->"Telegram";case "org.thoughtcrime.securesms"->"Signal";default->"Otra aplicación";};}
    @Override public void onListenerConnected(){
        super.onListenerConnected();synchronized(LOCK){instance=this;INBOX.clear();}
        if(new AutomationStore(this).contextual()&&!contextualLive())new AutomationStore(this).stop();
        refresh();
    }
    @Override public void onListenerDisconnected(){
        synchronized(LOCK){instance=null;INBOX.clear();}
        stopContextual();ContextReviewNotice.cancel(this);new AutomationStore(this).stop();ProactiveAlertManager.cancel(this);
        super.onListenerDisconnected();
    }
    @Override public void onDestroy(){synchronized(LOCK){if(instance==this){instance=null;INBOX.clear();}}stopContextual();ContextReviewNotice.cancel(this);contextWorker.shutdownNow();new AutomationStore(this).stop();ProactiveAlertManager.cancel(this);super.onDestroy();}
    static void refreshActive(){NotificationInboxService s; synchronized(LOCK){s=instance;}if(s!=null)s.refresh();}
    private void refresh(){
        if(!new AutomationStore(this).inboxEnabled()){clear();return;}
        try{StatusBarNotification[] all=getActiveNotifications();synchronized(LOCK){INBOX.clear();if(all!=null)for(StatusBarNotification n:all)save(n);}}catch(RuntimeException ignored){}
    }
    @Override public void onNotificationPosted(StatusBarNotification sbn){try{
        AutomationStore store=new AutomationStore(this);if(!store.inboxEnabled())return;
        Entry entry=save(sbn);if(entry==null)return;try{ProactiveAlertManager.onPosted(this,entry);}catch(RuntimeException ignored){}if(!entry.canAutomate)return;
        if(store.contextual()){contextPosted(store,entry);return;}
        store.dispatchAuto(entry.pkg,entry.shortcut,entry.sender,entry.time,entry.group,entry.incoming,entry.canReply,message->dispatch(entry,message));
    }catch(RuntimeException ignored){/* fail closed; no automatic retry */}}
    @Override public void onNotificationRemoved(StatusBarNotification sbn){synchronized(LOCK){INBOX.remove(sbn.getKey());}ProactiveAlertManager.removed(this,sbn.getKey());}
    private Entry save(StatusBarNotification sbn){
        if(!new AutomationStore(this).allowedPackage(sbn.getPackageName())||sbn.getNotification()==null)return null;
        Notification n=sbn.getNotification();
        if((n.flags&Notification.FLAG_GROUP_SUMMARY)!=0||(n.flags&Notification.FLAG_ONGOING_EVENT)!=0||Notification.CATEGORY_CALL.equals(n.category))return null;
        Bundle x=n.extras;if(x==null)return null;
        String title=bounded(x.getCharSequence(Notification.EXTRA_TITLE),180);String text=bounded(x.getCharSequence(Notification.EXTRA_TEXT),1200);
        if(title.isEmpty()||text.isEmpty())return null;
        String shortcut=null,sender=null;boolean group=true,incoming=false,completePlain=false;long time=sbn.getPostTime();
        if(Build.VERSION.SDK_INT>=30){
            android.os.Parcelable[] raw=x.getParcelableArray(Notification.EXTRA_MESSAGES);
            List<Notification.MessagingStyle.Message> msgs=raw==null?java.util.Collections.emptyList():Notification.MessagingStyle.Message.getMessagesFromBundleArray(raw);
            if(!msgs.isEmpty()){
                group=!x.containsKey(Notification.EXTRA_IS_GROUP_CONVERSATION)||x.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION,true);
                Notification.MessagingStyle.Message last=msgs.get(msgs.size()-1);Person from=last.getSenderPerson(),self=x.getParcelable(Notification.EXTRA_MESSAGING_PERSON);
                String fromId=personId(from),selfId=personId(self);
                // Identity and direct/group classification must be explicit. No title-only auto reply.
                incoming=from!=null&&self!=null&&fromId!=null&&selfId!=null&&!Objects.equals(fromId,selfId);
                sender=fromId;shortcut=n.getShortcutId();time=last.getTimestamp();
                if(last.getText()!=null){
                    String rawText=last.getText().toString().trim();text=bounded(last.getText(),1200);
                    CharSequence rawTitle=x.getCharSequence(Notification.EXTRA_TITLE);
                    completePlain=last.getDataMimeType()==null&&!rawText.isEmpty()&&rawText.length()<=ReplyDraftPolicy.MESSAGE_MAX
                            &&rawTitle!=null&&rawTitle.toString().trim().length()<=180;
                }
                if(last.getDataMimeType()!=null)incoming=false;
            }
        }
        Notification.Action action=replyAction(n,sbn.getPackageName());
        Entry entry=new Entry(sbn.getKey(),sbn.getPackageName(),title,text,shortcut,sender,time,group,incoming,completePlain,action);
        synchronized(LOCK){if(!new AutomationStore(this).allowedPackage(entry.pkg))return null;INBOX.remove(entry.key);INBOX.put(entry.key,entry);while(INBOX.size()>30){String first=INBOX.keySet().iterator().next();INBOX.remove(first);}}
        return entry;
    }
    private static String bounded(CharSequence value,int limit){if(value==null)return "";String s=value.toString().trim();return s.substring(0,Math.min(limit,s.length()));}
    @android.annotation.TargetApi(28)
    private static String personId(Person p){if(p==null)return null;String k=p.getKey();if(k!=null&&!k.isEmpty())return "k:"+k;String u=p.getUri();return u!=null&&!u.isEmpty()?"u:"+u:null;}
    private static Notification.Action replyAction(Notification n,String pkg){
        if(!ReplyPolicy.supportedApp(pkg)||n.actions==null)return null;
        for(Notification.Action a:n.actions){
            if(a==null||a.actionIntent==null||!pkg.equals(a.actionIntent.getCreatorPackage())||a.getRemoteInputs()==null)continue;
            if(Build.VERSION.SDK_INT>=28&&a.getSemanticAction()!=Notification.Action.SEMANTIC_ACTION_REPLY)continue;
            if(Build.VERSION.SDK_INT<28){String label=bounded(a.title,100).toLowerCase(java.util.Locale.ROOT);if(!label.equals("reply")&&!label.equals("responder"))continue;}
            if(Build.VERSION.SDK_INT>=31&&a.isAuthenticationRequired())continue;
            for(RemoteInput input:a.getRemoteInputs())if(input.getAllowFreeFormInput())return a;
        }
        return null;
    }
    static boolean manualReply(Entry reviewed,String message){
        NotificationInboxService s; synchronized(LOCK){s=instance;}
        if(s==null||reviewed==null)return false;
        AutomationStore store=new AutomationStore(s);if(store.contextual()){stopContextual();store.stop();}
        return store.dispatchManual(reviewed.pkg,()->s.dispatch(reviewed,message));
    }
    /** Re-read the current active notification before sharing or sending any AI draft. */
    static boolean isCurrentDraft(Entry reviewed){
        NotificationInboxService s;synchronized(LOCK){s=instance;}
        if(s==null||reviewed==null)return false;
        AutomationStore store=new AutomationStore(s);
        if(!store.allowedPackage(reviewed.pkg)||store.active())return false;
        Entry current=s.resolve(reviewed);
        return current!=null&&ReplyDraftPolicy.matches(reviewed.draftSnapshot(),current.draftSnapshot(),System.currentTimeMillis());
    }
    /** Optional local task hints only; ensure the active, allowed text has not changed. */
    static boolean isCurrentRule(Entry reviewed){
        NotificationInboxService s;synchronized(LOCK){s=instance;}
        if(s==null||reviewed==null||!reviewed.canAutomate||!new AutomationStore(s).allowedPackage(reviewed.pkg))return false;
        Entry current=s.resolve(reviewed);
        return current!=null&&current.canAutomate&&reviewed.pkg.equals(current.pkg)&&reviewed.key.equals(current.key)&&reviewed.time==current.time&&reviewed.title.equals(current.title)&&reviewed.text.equals(current.text)&&Objects.equals(reviewed.shortcut,current.shortcut)&&Objects.equals(reviewed.sender,current.sender);
    }
    static boolean isCurrentHint(Entry reviewed){
        NotificationInboxService s;synchronized(LOCK){s=instance;}
        if(s==null||reviewed==null||!new AutomationStore(s).allowedPackage(reviewed.pkg))return false;
        Entry current=s.resolve(reviewed);
        return current!=null&&reviewed.pkg.equals(current.pkg)&&reviewed.key.equals(current.key)&&reviewed.time==current.time&&reviewed.text.equals(current.text)&&Objects.equals(reviewed.shortcut,current.shortcut)&&Objects.equals(reviewed.sender,current.sender);
    }
    static boolean draftReply(Entry reviewed,String message){
        NotificationInboxService s;synchronized(LOCK){s=instance;}
        return s!=null&&reviewed!=null&&new AutomationStore(s).dispatchManual(reviewed.pkg,()->s.dispatch(reviewed,message,true));
    }
    private Entry resolve(Entry entry){
        try{
            if(!new AutomationStore(this).allowedPackage(entry.pkg))return null;
            StatusBarNotification[] active=getActiveNotifications(new String[]{entry.key});
            if(active==null||active.length!=1||!entry.pkg.equals(active[0].getPackageName()))return null;
            return save(active[0]);
        }catch(RuntimeException ex){return null;}
    }
    private boolean dispatch(Entry entry,String message){return dispatch(entry,message,false);}
    private boolean dispatch(Entry entry,String message,boolean aiDraft){
        AutomationStore store=new AutomationStore(this);
        if(!store.allowedPackage(entry.pkg)||!entry.canReply||message==null||message.trim().isEmpty()||message.length()>500)return false;
        // Re-resolve active notification, never use a removed or changed PendingIntent.
        try{
            Entry current=resolve(entry);
            if(current==null||!current.title.equals(entry.title)||current.time!=entry.time||!current.text.equals(entry.text)||!Objects.equals(current.shortcut,entry.shortcut)||!Objects.equals(current.sender,entry.sender))return false;
            if(aiDraft&&(store.active()||!ReplyDraftPolicy.matches(entry.draftSnapshot(),current.draftSnapshot(),System.currentTimeMillis())))return false;
            Notification.Action a=current.action;if(a==null)return false;
            RemoteInput[] inputs=a.getRemoteInputs();Bundle result=new Bundle();
            for(RemoteInput input:inputs)if(input.getAllowFreeFormInput())result.putCharSequence(input.getResultKey(),message.trim());
            Intent fill=new Intent();RemoteInput.addResultsToIntent(inputs,fill,result);
            a.actionIntent.send(this,0,fill);return true;
        }catch(PendingIntent.CanceledException|RuntimeException ex){return false;}
    }
}
