package com.ojunny.nexora;

import java.util.Locale;
import java.util.regex.Pattern;
import java.util.regex.Matcher;

/** Conservative local hints from explicit requests; text is never treated as executable instructions. */
final class ProactivePolicy {
    static final long DISMISS_MS=24L*60*60*1000, NOTICE_AGE=24L*60*60*1000;
    private static final Pattern REQUEST=Pattern.compile(
            "(?iu)^\\s*(?:(?:hola|hello|hi)[,!:]\\s*)?(?:recuerda\\s+|no\\s+olvides\\s+|por\\s+favor[, ]+|remember\\s+to\\s+|please\\s+)((?:enviar|env[ií]a|revisar|revisa|preparar|prepara|entregar|entrega|llamar|llama|confirmar|confirma|hacer|haz|send|review|prepare|submit|call|confirm|check|finish|bring)\\s+[^\\r\\n]{3,170})\\s*[.!?]?\\s*$");
    private static final Pattern SENSITIVE=Pattern.compile("(?iu)\\b(?:contrase[nñ]a|password|passcode|otp|pin|c[oó]digo|verification|verificaci[oó]n|tarjeta|credit\\s+card|token|secret|clave)\\b");
    record Hint(String task,String reason){}
    static Hint detect(String text,long time,long now,boolean consented){
        if(!consented||text==null||text.length()>200||time<=0||time>now+5000L||now-time>NOTICE_AGE||SENSITIVE.matcher(text).find())return null;
        Matcher m=REQUEST.matcher(text);if(!m.matches())return null;
        String task=m.group(1).trim();
        if(task.length()<5||task.length()>175||task.matches("(?s).*\\p{Cntrl}.*"))return null;
        // A local proposal, never an instruction to the assistant or an external action.
        return new Hint("Revisar: "+task,"La notificación contiene una solicitud explícita.");
    }
    static String localReason(boolean open,long due,long last,String state,long now,long dismissedUntil){
        if(!open||dismissedUntil>now||"paused".equals(state)||due>now)return "";
        if(due>0&&due<=now)return "Tiene un aviso pendiente o vencido.";
        if(last>0||"expired".equals(state)||"blocked".equals(state))return "Sigue pendiente después de un aviso.";
        return "Todavía no tiene un recordatorio.";
    }
    static String normalize(String title){return title.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+"," ");}
}
