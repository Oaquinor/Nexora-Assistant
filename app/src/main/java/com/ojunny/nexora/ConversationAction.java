package com.ojunny.nexora;

import java.util.regex.*;
import java.util.Locale;

/** Local allowlisted intent resolution: never interprets model output as an action. */
final class ConversationAction {
    record Reminder(String title,int minutes){}
    static Reminder reminder(String input){
        String raw=input.trim();Matcher a=Pattern.compile("(?iu)^recu[eé]rdame (?:en )(\\d{1,4}) (minutos?|horas?) (.{1,200})$").matcher(raw);
        Matcher b=Pattern.compile("(?iu)^recu[eé]rdame (.{1,200}) en (\\d{1,4}) (minutos?|horas?)$").matcher(raw);
        String title,unit,count;if(a.matches()){count=a.group(1);unit=a.group(2);title=a.group(3);}else if(b.matches()){title=b.group(1);count=b.group(2);unit=b.group(3);}else return null;
        int m=Integer.parseInt(count)*(unit.toLowerCase(Locale.ROOT).startsWith("hora")?60:1);
        return m>=1&&m<=10080?new Reminder(title.trim(),m):null;
    }
    static boolean reminderIntent(String text){return text.trim().matches("(?iu)^recu[eé]rdame(?:\\s+.*)?$");}
    static String taskTitle(String text){Matcher m=Pattern.compile("(?iu)^(?:añade|agrega|crea|anota) (?:una )?tarea:? +(.+)$").matcher(text.trim());return m.matches()?m.group(1).trim():null;}
}
