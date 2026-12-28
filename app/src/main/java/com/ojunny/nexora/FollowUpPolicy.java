package com.ojunny.nexora;

import java.time.*;
import java.util.UUID;

/** Bounded, local reminder policy. Never replays missed occurrences or sends external messages. */
final class FollowUpPolicy {
    static final long MINUTE=60000L;
    static final int QUIET_START=22*60,QUIET_END=7*60;
    static boolean validPlan(int interval,int repeats,boolean qa){
        return (interval==0&&repeats==0)||((interval==15||interval==60||(qa&&interval==1))&&(repeats==2||repeats==3));
    }
    static boolean quietAt(long at,boolean enabled,int start,int end,ZoneId zone){
        if(!enabled||start==end||start<0||start>=1440||end<0||end>=1440)return false;
        LocalTime local=Instant.ofEpochMilli(at).atZone(zone).toLocalTime();int m=local.getHour()*60+local.getMinute();
        return start<end?m>=start&&m<end:m>=start||m<end;
    }
    static long nextAllowed(long at,boolean enabled,int start,int end,ZoneId zone){
        if(!quietAt(at,enabled,start,end,zone))return at;
        ZonedDateTime local=Instant.ofEpochMilli(at).atZone(zone);
        LocalDate date=local.toLocalDate();int minute=local.getHour()*60+local.getMinute();
        if(start>end&&minute>=start)date=date.plusDays(1);
        LocalTime until=LocalTime.of(end/60,end%60);
        long result=ZonedDateTime.of(date,until,zone).toInstant().toEpochMilli();
        if(result<=at)result=ZonedDateTime.of(date,until,zone).withLaterOffsetAtOverlap().toInstant().toEpochMilli();
        return Math.max(at+MINUTE,result);
    }
    static long nextAfterDelivery(long actual,int interval,boolean quiet,int start,int end,ZoneId zone){
        if(interval<=0)return 0;
        return nextAllowed(actual+interval*MINUTE,quiet,start,end,zone);
    }
    static int remainingAfter(String kind,int remaining){return Math.max(0,remaining-(("repeat".equals(kind)||"snooze_repeat".equals(kind))?1:0));}
    static boolean validNonce(String value){
        if(value==null||value.length()!=36)return false;
        try{return UUID.fromString(value).toString().equals(value);}catch(IllegalArgumentException ex){return false;}
    }
    static boolean validAlarm(long stored,long received,String storedNonce,String receivedNonce){
        return stored>0&&stored==received&&validNonce(storedNonce)&&storedNonce.equals(receivedNonce);
    }
    static boolean validAction(String stored,String received,long delivery,long now,boolean open){
        return open&&validNonce(stored)&&stored.equals(received)&&delivery>0&&now>=delivery&&now-delivery<=ReminderPolicy.MAX_LATENESS;
    }
}
