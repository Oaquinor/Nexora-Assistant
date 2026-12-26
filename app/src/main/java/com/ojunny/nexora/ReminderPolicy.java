package com.ojunny.nexora;

/** One local notification per scheduled occurrence; never a message to someone else. */
final class ReminderPolicy {
    static final long MAX_LEAD = 365L*24*60*60*1000;
    static final long MAX_LATENESS = 24L*60*60*1000;
    static boolean validSchedule(long at,long now) {return at>now&&at-now<=MAX_LEAD;}
    static String dueState(long stored,long received,long now,boolean taskOpen,boolean allowed) {
        if(stored<=0||stored!=received||now<stored||!taskOpen)return "ignore";
        if(now-stored>MAX_LATENESS)return "expired";
        return allowed?"notify":"blocked";
    }
}
