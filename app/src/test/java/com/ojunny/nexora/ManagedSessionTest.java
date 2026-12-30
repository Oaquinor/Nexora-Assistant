package com.ojunny.nexora;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;
public class ManagedSessionTest {
    @Test public void sessionStatusStrictAndBoundToVerifiedIdentity()throws Exception {
        String a=ManagedAccountLogin.random(),b=ManagedAccountLogin.random();
        var result=ManagedSession.parse(new JSONObject().put("account_id",a).put("expires_in",1));
        assertEquals(a,result.accountId());assertEquals(1,result.remainingSeconds());
        String scope=ManagedSession.scope("https://nexora.example",a);
        assertEquals(scope,ManagedSession.scope("https://nexora.example",a));
        assertNotEquals(scope,ManagedSession.scope("https://nexora.example",b));
        assertNotEquals(scope,ManagedSession.scope("https://other.example",a));
        assertEquals("",ManagedSession.scope("https://nexora.example","display name"));
        for(JSONObject invalid:new JSONObject[]{
            new JSONObject().put("account_id",a).put("expires_in",0),
            new JSONObject().put("account_id",a).put("expires_in",86401),
            new JSONObject().put("account_id",a).put("expires_in",2.3),
            new JSONObject().put("account_id","owner@example.invalid").put("expires_in",2),
            new JSONObject().put("account_id",a).put("expires_in",2).put("token",b)})
            try{ManagedSession.parse(invalid);fail("accepted malformed identity");}catch(Exception expected){}
    }
    @Test public void expiryIsNotPcOfflineOrForbidden(){
        assertEquals(ManagedSession.State.EXPIRED,ManagedSession.classify(401));
        assertEquals(ManagedSession.State.EXPIRED,ManagedSession.classify(410));
        assertEquals(ManagedSession.State.FORBIDDEN,ManagedSession.classify(403));
        assertEquals(ManagedSession.State.OFFLINE,ManagedSession.classify(502));
        assertEquals(ManagedSession.State.READY,ManagedSession.classify(200));
        assertTrue(ManagedSession.label(ManagedSession.State.EXPIRED,true).contains("Vuelve a conectar"));
        assertTrue(ManagedSession.label(ManagedSession.State.OFFLINE,true).contains("PC"));
    }
}
