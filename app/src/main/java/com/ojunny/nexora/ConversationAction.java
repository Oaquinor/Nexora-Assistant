package com.ojunny.nexora;

import java.util.regex.*;
import java.util.Locale;

/** Local allowlisted intent resolution: never interprets model output as an action. */
final class ConversationAction {
    record Reminder(String title,int minutes){}
    static final String RELATIVE="en (\\d{1,4}) (minutos?|horas?)";
    static int minutes(String count,String unit){return Integer.parseInt(count)*(unit.toLowerCase(Locale.ROOT).startsWith("hora")?60:1);}
    static Reminder relativeCandidate(String text){
        Matcher a=Pattern.compile("(?iu)^"+RELATIVE+" (.{1,200})$").matcher(text.trim());
        Matcher b=Pattern.compile("(?iu)^(.{1,200}) "+RELATIVE+"$").matcher(text.trim());
        if(a.matches())return new Reminder(a.group(3).trim(),minutes(a.group(1),a.group(2)));
        if(b.matches())return new Reminder(b.group(1).trim(),minutes(b.group(2),b.group(3)));
        return null;
    }
    static Reminder reminder(String input){
        if(!reminderIntent(input))return null;
        Reminder r=relativeCandidate(input.trim().replaceFirst("(?iu)^recu[eé]rdame(?:\\s+|$)",""));
        return r!=null&&r.minutes>=1&&r.minutes<=10080?r:null;
    }
    static boolean reminderIntent(String text){return text.trim().matches("(?iu)^recu[eé]rdame(?:\\s+.*)?$");}
    static String taskTitle(String text){Matcher m=Pattern.compile("(?iu)^(?:añade|agrega|crea|anota) (?:una )?tarea:? +(.+)$").matcher(text.trim());return m.matches()?m.group(1).trim():null;}
}
