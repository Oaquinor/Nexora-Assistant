package com.ojunny.nexora;

import java.text.Normalizer;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.Locale;
import java.util.regex.*;

/** Small explicit ES-DO grammar; nothing here is a model or executes an action. */
final class SpanishClarification {
    enum Meeting { NONE, OPEN, CLARIFY, BLOCK }
    private static String clean(String s){return Normalizer.normalize(s,Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT).trim().replaceAll("\\s+"," ");}
    private static String undecorate(String s){return s.trim().replaceFirst("(?iu)^(?:mira|oye|por favor)[, ]+","").replaceFirst("[.!]+$","").trim();}
    private static boolean question(String s){return s.contains("?")||s.contains("¿")||clean(s).matches("^(?:como|que|puedo|puedes|podrias|podemos|cuando|por que|es posible|me puedes)\\b.*");}
    static Meeting meeting(String raw){
        String s=clean(undecorate(raw)).replaceAll("[,;:]\\s*"," ");
        if(!s.matches(".*\\b(?:modo reunion|(?:estoy|estare|estaba|estar|estamos) en (?:una )?reunion)\\b.*"))return Meeting.NONE;
        if(question(raw)||question(s)||s.matches(".*\\b(?:no|nunca|jamas|sin|cancelar|cancela|desactiva|desactivar)\\b.*"))return Meeting.BLOCK;
        String basic="estoy en (?:una )?reunion";
        if(s.matches("(?:(?:abre|abrir|activa|activar) (?:el )?)?modo reunion")||s.matches(basic))return Meeting.OPEN;
        // Exactly a meeting declaration plus a supported request to prepare text responses.
        if(s.matches(basic+" (?:por favor )?(?:contestame|respondeme|contesta|responde) (?:un mensaje|mensaje|los mensajes|mis mensajes|mensajes)(?: por whatsapp)?"))return Meeting.OPEN;
        return Meeting.CLARIFY;
    }
    static boolean reminderRequest(String raw){
        String s=clean(undecorate(raw));return s.matches("^(?:recuerdame|no me recuerdes|no recuerdame|no me pongas un recordatorio|puedes recordarme|podrias recordarme|como puedo poner un recordatorio|como puedo programar un recordatorio)(?:\\s+.*)?$")
            || s.startsWith("no ")&&s.matches(".*\\b(?:recuerda(?:me|s)?|recordarme|recordatorio)\\b.*")
            || (raw.contains("?")||raw.contains("¿"))&&s.matches(".*\\b(?:recuerdame|recordarme|recordatorio)\\b.*");
    }
    static boolean blockedReminder(String raw){
        String s=clean(undecorate(raw));return question(raw)||question(s)||s.startsWith("no ");
    }
    static boolean cancellation(String raw){return clean(undecorate(raw)).matches("(?:cancela(?:lo)?|cancelar|no|olvidalo|dejalo|no quiero|no lo hagas|no programes(?: nada)?)");}
    static final String DATE="(?:(?:el )?(?:hoy|ma[nñ]ana|pasado ma[nñ]ana|\\d{1,2}/\\d{1,2}/\\d{4}|\\d{4}-\\d{2}-\\d{2}))";
    // 24-hour explicit 08:30 / 18:30, or hour + explicit a.m./p.m. or Spanish day-part.
    static final String NUMBER="(?:\\d{1,2}|una|uno|dos|tres|cuatro|cinco|seis|siete|ocho|nueve|diez|once|doce)";
    static final String TIME="(?:(?:a las? )?"+NUMBER+"(?::\\d{2})?(?:\\s*(?:a\\.?\\s*m\\.?|p\\.?\\s*m\\.?|de la ma[nñ]ana|de la tarde|de la noche|de la madrugada))?)";
    private static final Pattern DATE_ONLY=Pattern.compile("(?iu)^"+DATE+"$"), TIME_ONLY=Pattern.compile("(?iu)^"+TIME+"$");
    record Draft(String title, LocalDate day, LocalTime clock, long due, String issue) {
        boolean ready(){return due>0&&title!=null&&!title.isEmpty();}
        String questionText(){
            if(issue!=null&&!issue.isEmpty())return issue;
            if(title==null||title.isEmpty())return "¿Qué quieres que te recuerde?";
            if(day!=null&&clock==null)return "¿A qué hora quieres el recordatorio «"+title+"»? Indica a.m./p.m. o una hora de 24 horas, por ejemplo 08:30 o 18:30.";
            if(day==null&&clock!=null)return "¿Qué día quieres el recordatorio «"+title+"»? Escribe hoy, mañana o una fecha DD/MM/AAAA.";
            return "¿Cuándo quieres el recordatorio «"+title+"»? Escribe, por ejemplo, mañana a las 8 a.m., hoy a las 18:30 o en 15 minutos.";
        }
    }
    private static LocalDate parseDay(String raw,ZonedDateTime now){
        String s=clean(raw).replaceFirst("^el ","");
        return switch(s){case "hoy"->now.toLocalDate();case "manana"->now.toLocalDate().plusDays(1);case "pasado manana"->now.toLocalDate().plusDays(2);
            default->{try{yield s.contains("/")?LocalDate.parse(s,DateTimeFormatter.ofPattern("d/M/uuuu").withResolverStyle(ResolverStyle.STRICT)):LocalDate.parse(s);}catch(DateTimeException e){yield null;}}};
    }
    private static LocalTime parseClock(String raw){
        String s=clean(raw).replaceFirst("^a las? ","");
        Matcher m=Pattern.compile("^("+NUMBER+")(?::(\\d{2}))?(?:\\s*(a\\.?\\s*m\\.?|p\\.?\\s*m\\.?|de la manana|de la tarde|de la noche|de la madrugada))?$").matcher(s);
        if(!m.matches())return null;
        int h=hour(m.group(1)),min=m.group(2)==null?0:Integer.parseInt(m.group(2));String part=m.group(3);
        if(min>59)return null;
        if(part!=null){if(h<1||h>12)return null;
            // Midnight in Spanish is 12 de la noche; 12 de la mañana is ambiguous.
            if(h==12&&part.equals("de la manana"))return null;
            boolean pm=part.startsWith("p")||part.equals("de la tarde")||(part.equals("de la noche")&&h!=12);h=h%12+(pm?12:0);}
        else if(h>23||m.group(2)==null||!m.group(1).matches("\\d{2}")&&h>=1&&h<=12)return null; // explicit HH:mm or am/pm; never guess "8" or "8:00"
        try{return LocalTime.of(h,min);}catch(DateTimeException e){return null;}
    }
    private static int hour(String value){switch(value){case "una":case "uno":return 1;case "dos":return 2;case "tres":return 3;case "cuatro":return 4;case "cinco":return 5;case "seis":return 6;case "siete":return 7;case "ocho":return 8;case "nueve":return 9;case "diez":return 10;case "once":return 11;case "doce":return 12;default:return Integer.parseInt(value);}}
    private static Draft finish(String title,LocalDate day,LocalTime time,ZonedDateTime now,String issue){
        title=title==null?"":title.trim();
        if(title.length()>200)return new Draft("",null,null,0,"El título debe tener hasta 200 caracteres. ¿Qué quieres que te recuerde?");
        if(title.isEmpty()||day==null||time==null||!issue.isEmpty())return new Draft(title,day,time,0,issue);
        LocalDateTime local=LocalDateTime.of(day,time);
        if(now.getZone().getRules().getValidOffsets(local).size()!=1)return new Draft(title,day,null,0,"Esa hora local es ambigua o no existe. Elige otra hora.");
        long due=local.atZone(now.getZone()).toInstant().toEpochMilli();
        if(!ReminderPolicy.validSchedule(due,now.toInstant().toEpochMilli()))return new Draft(title,null,null,0,"La fecha debe estar en el futuro y dentro de un año. Indica otra fecha y hora.");
        return new Draft(title,day,time,due,"");
    }
    private static Draft relative(String title,int minutes,ZonedDateTime now){
        if(minutes<1||minutes>10080)return new Draft(title,null,null,0,"Indica una duración entre 1 minuto y 7 días, o una fecha y hora.");
        if(title==null||title.trim().isEmpty())return new Draft("",null,null,0,"¿Qué quieres que te recuerde? Después indica la fecha y hora.");
        ZonedDateTime at=now.plusMinutes(minutes);return new Draft(title.trim(),at.toLocalDate(),at.toLocalTime(),at.toInstant().toEpochMilli(),"");
    }
    static Draft start(String raw,ZonedDateTime now){
        String rest=undecorate(raw).replaceFirst("(?iu)^recu[eé]rdame(?:\\s+|$)","").trim();
        ConversationAction.Reminder candidate=ConversationAction.relativeCandidate(rest);
        if(candidate!=null)return relative(candidate.title(),candidate.minutes(),now);
        // Date/time prefix or suffix. Extract temporal words without changing case of task text.
        Matcher p=Pattern.compile("(?iu)^("+DATE+")(?: ("+TIME+"))?(?: (.*))?$").matcher(rest);
        if(p.matches()){LocalDate day=parseDay(p.group(1),now);if(p.group(2)!=null&&p.group(2).matches("(?iu)"+NUMBER)&&p.group(3)!=null)return finish(p.group(2)+" "+p.group(3),day,null,now,day==null?"Indica una fecha válida.":"");LocalTime time=p.group(2)==null?null:parseClock(p.group(2));String issue=day==null?"Indica una fecha válida.":p.group(2)!=null&&time==null?"Aclara la hora con a.m./p.m. o el formato HH:mm.":"";return finish(p.group(3),day,time,now,issue);}
        Matcher q=Pattern.compile("(?iu)^(.+?) ("+DATE+")(?: ("+TIME+"))?$").matcher(rest);
        if(q.matches()){LocalDate day=parseDay(q.group(2),now);LocalTime time=q.group(3)==null?null:parseClock(q.group(3));String issue=day==null?"Indica una fecha válida.":q.group(3)!=null&&time==null?"Aclara la hora con a.m./p.m. o el formato HH:mm.":"";return finish(q.group(1),day,time,now,issue);}
        Matcher t=Pattern.compile("(?iu)^(.+?) ("+TIME+")$").matcher(rest);
        if(t.matches()&&t.group(2).startsWith("a las ")){LocalTime time=parseClock(t.group(2));return finish(t.group(1),null,time,now,time==null?"Aclara la hora con a.m./p.m. o el formato HH:mm.":"");}
        return finish(rest,null,null,now,"");
    }
    static Draft answer(Draft previous,String raw,ZonedDateTime now){
        String s=undecorate(raw);
        if(question(raw)||clean(s).startsWith("no "))return new Draft(previous.title,previous.day,previous.clock,0,"No pude confirmar ese dato. Indica una fecha y hora explícitas o cancela.");
        if(previous.title==null||previous.title.isEmpty()){
            if(s.length()<1||s.length()>200)return new Draft("",previous.day,previous.clock,0,"Escribe el título de la tarea, hasta 200 caracteres.");
            return finish(s,previous.day,previous.clock,now,"");
        }
        Matcher rel=Pattern.compile("(?iu)^"+ConversationAction.RELATIVE+"$").matcher(s);if(rel.matches())return relative(previous.title,ConversationAction.minutes(rel.group(1),rel.group(2)),now);
        Matcher both=Pattern.compile("(?iu)^("+DATE+") ("+TIME+")$").matcher(s);
        if(both.matches()){LocalDate date=parseDay(both.group(1),now);LocalTime time=parseClock(both.group(2));return finish(previous.title,date,time,now,date==null?"Indica una fecha válida.":time==null?"Aclara la hora con a.m./p.m. o el formato HH:mm.":"");}
        if(DATE_ONLY.matcher(s).matches()){LocalDate date=parseDay(s,now);return finish(previous.title,date,previous.clock,now,date==null?"Indica una fecha válida.":"");}
        if(TIME_ONLY.matcher(s).matches()){LocalTime time=parseClock(s);return finish(previous.title,previous.day,time,now,time==null?"Aclara la hora con a.m./p.m. o el formato HH:mm.":"");}
        // No arbitrary command or AI fallback while clarification is open.
        return new Draft(previous.title,previous.day,previous.clock,0,"No entendí la fecha u hora. Prueba «mañana a las 8 a.m.» o «en 15 minutos». Puedes cancelar.");
    }
}
