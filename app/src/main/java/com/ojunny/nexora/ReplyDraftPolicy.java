package com.ojunny.nexora;

/** The AI interface creates text only. Conversation identity, consent and sending stay local. */
final class ReplyDraftPolicy {
    static final int MESSAGE_MAX=1200, STYLE_MAX=200, CONTEXT_MAX=1000, DRAFT_MAX=1200, REPLY_MAX=500;
    record Snapshot(String key,String pkg,String title,String text,String shortcut,String sender,long time,
                    boolean group,boolean incoming,boolean canReply,boolean completePlain){}
    static boolean eligible(Snapshot s,long now){
        return s!=null&&nonempty(s.key())&&nonempty(s.title())&&nonempty(s.text())
                &&s.text().length()<=MESSAGE_MAX&&s.completePlain()
                &&ReplyPolicy.eligible(s.pkg(),s.shortcut(),s.sender(),s.group(),s.incoming(),s.canReply())
                &&s.time()>0&&s.time()<=now+5000L&&now-s.time()<=ReplyPolicy.MAX_AGE;
    }
    static boolean matches(Snapshot reviewed,Snapshot current,long now){
        return eligible(reviewed,now)&&eligible(current,now)&&reviewed.equals(current);
    }
    static boolean sameSession(String reviewedStamp,String currentStamp){
        return nonempty(reviewedStamp)&&reviewedStamp.equals(currentStamp);
    }
    record Request(String model,String message,String style,String context,boolean official){
        Request(String model,String message,String style,String context){this(model,message,style,context,false);}
        Request {
            if(model==null||!model.matches(official?"[A-Za-z0-9._-]{1,128}":"auto|openclaw(?:/[A-Za-z0-9_.-]{1,64})?"))throw new IllegalArgumentException("Agente no permitido.");
            if(!nonempty(message)||message.length()>MESSAGE_MAX)throw new IllegalArgumentException("Mensaje no compatible.");
            if(style==null||style.length()>STYLE_MAX||context==null||context.length()>CONTEXT_MAX)throw new IllegalArgumentException("Revisa la longitud de tono y contexto.");
            // Preserve the exact content reviewed by the user, including deliberately entered whitespace.
        }
    }
    record Result(String draft,String selected,boolean needsReview){
        Result {
            if(needsReview){if(draft!=null)throw new IllegalArgumentException("Respuesta IA no válida.");}
            else {if(!nonempty(draft)||draft.length()>DRAFT_MAX)throw new IllegalArgumentException("Respuesta IA no válida.");draft=draft.trim();}
            if(selected==null||selected.trim().isEmpty()||selected.length()>80||selected.matches("(?s).*\\p{Cntrl}.*"))selected="Agente autorizado";
        }
    }
    static String approvedText(String value){
        if(value==null||value.length()>REPLY_MAX||!nonempty(value))throw new IllegalArgumentException("Escribe de 1 a 500 caracteres.");
        return value.trim();
    }
    private static boolean nonempty(String v){return v!=null&&!v.trim().isEmpty();}
}
