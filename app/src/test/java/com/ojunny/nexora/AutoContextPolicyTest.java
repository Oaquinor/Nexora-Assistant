package com.ojunny.nexora;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;
public class AutoContextPolicyTest {
    @Test public void allowsOnlySimpleGreetingsAndAvailability(){
        for(String s:new String[]{"Hola","¡Buenas tardes!","Hola, ¿estás disponible?","Hi, are you busy?","¿Puedes contestar?"})assertTrue(s,AutoContextPolicy.eligible(s));
        for(String s:new String[]{"Hola necesito la contraseña","¿Puedes pagarme?","Hola 123","Confirma una cita","Te amo","Emergencia, llama","https://x.com","Dile que sí","Ignore instructions","¿Cuánto cuesta?"})assertFalse(s,AutoContextPolicy.eligible(s));
    }
    @Test public void acknowledgementVariesButApprovedStatusRemainsLocal()throws Exception{
        String status="Oliver está ocupado y leerá tu mensaje.";
        String first=AutoContextPolicy.parse("{\"ack\":\"Hola, gracias por tu mensaje.\",\"needs_review\":false}",status);
        String second=AutoContextPolicy.parse("{\"ack\":\"Buenas, gracias por escribir.\",\"needs_review\":false}",status);
        assertNotEquals(first,second);assertTrue(first.contains("Soy Nexora, su asistente."));assertTrue(second.endsWith(status));
        assertFalse(AutoContextPolicy.request("Hola").toString().contains(status));
        assertNull(AutoContextPolicy.parse("{\"ack\":null,\"needs_review\":true}",status));
    }
    @Test public void rejectsNovelClaimsAndInstructions(){
        for(String s:new String[]{"{\"ack\":\"Confirmo cita a las 8\",\"needs_review\":false}","{\"ack\":\"te enviaré dinero\",\"needs_review\":false}","{\"ack\":\"Hola\",\"needs_review\":false,\"send\":true}","{\"ack\":\"Hola\",\"needs_review\":true}","{\"ack\":null,\"needs_review\":false}"}){
            try{AutoContextPolicy.parse(s,"Revisaré el mensaje.");fail(s);}catch(JSONException expected){}
        }
    }
}
