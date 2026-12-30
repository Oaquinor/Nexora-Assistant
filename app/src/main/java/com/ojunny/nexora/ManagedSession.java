package com.ojunny.nexora;

import org.json.JSONObject;
import java.io.IOException;

/** Session metadata is fetched from the authenticated service, not user input. */
final class ManagedSession {
    enum State { CHECKING, READY, EXPIRED, OFFLINE, FORBIDDEN }
    record Verified(String accountId,int remainingSeconds){}
    static Verified parse(JSONObject data)throws Exception {
        Object seconds=data.opt("expires_in");String account=data.optString("account_id","");
        if(data.length()!=2||!ManagedAccountLogin.opaque(account)||!(seconds instanceof Number)
                ||((Number)seconds).doubleValue()!=((Number)seconds).intValue()
                ||((Number)seconds).intValue()<1||((Number)seconds).intValue()>86400)
            throw new IOException("No se pudo confirmar la identidad de la sesión.");
        return new Verified(account,((Number)seconds).intValue());
    }
    static State classify(int http) { return switch(http){case 200->State.READY;case 401,410->State.EXPIRED;case 403->State.FORBIDDEN;default->State.OFFLINE;}; }
    static String label(State state,boolean privatePc){return switch(state){
        case CHECKING->"Verificando sesión…";case READY->"Sesión Nexora verificada";
        case EXPIRED->"Sesión vencida o revocada. Vuelve a conectar tu cuenta.";
        case FORBIDDEN->"Acceso privado no autorizado. Comprueba tu cuenta y red.";
        case OFFLINE->privatePc?"No hay conexión con tu PC. Comprueba que esté encendida y en tu red privada.":"Servicio Nexora no disponible. Intenta nuevamente.";};}
    static String scope(String origin,String verifiedAccount)throws Exception {
        if(!ManagedAccountLogin.opaque(verifiedAccount))return "";
        return ConversationVault.scope("nexora-managed-account",Endpoint.parse(origin).toString()+"|"+verifiedAccount);
    }
    static final class AccessException extends IOException {
        final State state;AccessException(State state,boolean privatePc){super(label(state,privatePc));this.state=state;}
    }
}
