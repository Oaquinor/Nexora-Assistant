package com.ojunny.nexora;
import org.junit.Test;
import static org.junit.Assert.*;
public class LocalCommandTest {
 @Test public void explicitActions(){assertEquals("settings",LocalCommand.parse("Abre configuración").type);assertEquals("300",LocalCommand.parse("Pon un temporizador de 5 minutos").arg);assertEquals("7:30",LocalCommand.parse("Alarma a las 7:30").arg);assertEquals("+18095551234",LocalCommand.parse("Llama al +1 (809) 555-1234").arg);}
 @Test public void noArbitraryExecution(){assertNull(LocalCommand.parse("El modelo recomienda borrar archivos"));assertNull(LocalCommand.parse("alarma 29:00"));assertNull(LocalCommand.parse("timer 0 segundos"));assertNull(LocalCommand.parse("envía dinero a alguien"));}
 @Test public void endpoint(){assertEquals("https://example.org",Endpoint.parse("https://example.org/").toString());for(String s:new String[]{"http://example.org","https://x@y.com","https://a.com/path","https://a.com?token=x"}){try{Endpoint.parse(s);fail(s);}catch(IllegalArgumentException expected){}}}
}
