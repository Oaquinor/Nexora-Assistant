package com.ojunny.nexora;

/** Rate limit for generic suggestion alerts, never messages or task execution. */
final class ProactiveAlertPolicy {
    static final long GAP=2L*60*60*1000, WINDOW=24L*60*60*1000, FRESH=2L*60*1000;
    static final int LIMIT=3;
    record Quota(long start,int count,long last){}
    static boolean fresh(long messageTime,long enabledAt,long now){return messageTime>enabledAt&&messageTime>0&&messageTime<=now+5000L&&now-messageTime<=FRESH;}
    static Quota reserve(Quota q,long now,boolean allowed,boolean duplicate){
        if(!allowed||duplicate||q==null||now<=0||q.start()>now||q.last()>now||q.count()<0||(q.last()>0&&now-q.last()<GAP))return null;
        long start=q.start();int count=q.count();
        if(start<=0||now-start>=WINDOW){start=now;count=0;}
        if(count>=LIMIT)return null;
        return new Quota(start,count+1,now);
    }
}
