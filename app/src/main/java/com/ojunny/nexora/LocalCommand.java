package com.ojunny.nexora;

import java.util.Locale;
import java.util.regex.Pattern;
import java.util.regex.Matcher;
import java.text.Normalizer;

/** Explicit local commands only; never interpret assistant output as an Android action. */
final class LocalCommand {
    final String type,arg;
    LocalCommand(String type,String arg){this.type=type;this.arg=arg;}
    String type(){return type;} String arg(){return arg;}
    private static String clean(String v){return Normalizer.normalize(v,Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT).trim();}
    static LocalCommand parse(String input){
        String s=clean(input);String raw=input.trim();
        if(s.matches("(estoy en (una )?reunion|modo reunion|abre (el )?modo reunion)[.!]?"))return new LocalCommand("meeting","");
        if(s.matches("(sube|aumenta) (el )?volumen"))return new LocalCommand("volume_up","");
        if(s.matches("(baja|reduce) (el )?volumen"))return new LocalCommand("volume_down","");
        if(s.matches("(enciende|activa) (la )?linterna"))return new LocalCommand("torch_on","");
        if(s.matches("(apaga|desactiva) (la )?linterna"))return new LocalCommand("torch_off","");
        if(s.matches("(abre|abrir) (no molestar|modo no molestar)"))return new LocalCommand("dnd","");
        if(s.matches("(abre|abrir) (bateria|ahorro de bateria)"))return new LocalCommand("battery","");
        if(s.matches("(abre|abrir) (notificaciones|bandeja)"))return new LocalCommand("inbox","");
        if(s.matches("(abre|abrir) (ajustes|configuracion)"))return new LocalCommand("settings","");
        if(s.matches("(abre|abrir) (wifi|wi-fi|redes)"))return new LocalCommand("wifi","");
        if(s.matches("(abre|abrir) bluetooth"))return new LocalCommand("bluetooth","");
        if(s.matches("(abre|abrir) (camara|camera)"))return new LocalCommand("camera","");
        if(s.matches("(abre|abrir) (calculadora|calculator)"))return new LocalCommand("calculator","");
        if(s.matches("(abre|abrir) (contactos|contacts)"))return new LocalCommand("contacts","");
        if(s.matches("(abre|abrir) whatsapp"))return new LocalCommand("whatsapp","");
        if(s.matches("(abre|abrir) (correo|gmail)"))return new LocalCommand("email","");
        if(s.matches("(abre|abrir) (calendario|calendar)"))return new LocalCommand("calendar","");
        if(s.matches("(llama al|marca|llamar al) [0-9+ ()-]{3,25}"))return new LocalCommand("dial",raw.replaceFirst("(?i)^(llama al|marca|llamar al)\\s+","").replaceAll("[^0-9+]",""));
        Matcher t=Pattern.compile("^(?:pon |inicia |crea )?(?:un )?(?:temporizador|timer)(?: de)? (\\d{1,3}) (minuto[s]?|segundo[s]?)$").matcher(s);
        if(t.matches()){int x=Integer.parseInt(t.group(1))*(t.group(2).startsWith("minuto")?60:1);if(x>0&&x<=86400)return new LocalCommand("timer",Integer.toString(x));}
        Matcher a=Pattern.compile("^(?:pon |crea )?(?:una )?alarma (?:a las )?(\\d{1,2}):(\\d{2})$").matcher(s);
        if(a.matches()){int h=Integer.parseInt(a.group(1)),m=Integer.parseInt(a.group(2));if(h<24&&m<60)return new LocalCommand("alarm",h+":"+m);}
        String[][] prefixes={{"busca ","web"},{"navega a ","maps"},{"comparte ","share"},{"crea evento ","event"},{"redacta correo ","draft_email"},{"redacta mensaje ","draft_sms"},{"envia por whatsapp ","draft_whatsapp"}};
        for(String[] p:prefixes)if(s.startsWith(p[0])&&raw.length()>p[0].length())return new LocalCommand(p[1],raw.substring(p[0].length()).trim());
        return null;
    }
}
