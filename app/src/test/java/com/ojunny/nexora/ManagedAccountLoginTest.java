package com.ojunny.nexora;
import org.junit.Test;
import org.json.*;
import static org.junit.Assert.*;
public class ManagedAccountLoginTest {
    @Test public void deviceProofAndSameOriginBrowser()throws Exception{
        String v=ManagedAccountLogin.random(),t=ManagedAccountLogin.random();
        assertTrue(ManagedAccountLogin.opaque(v));assertNotEquals(v,ManagedAccountLogin.challenge(v));assertTrue(ManagedAccountLogin.opaque(ManagedAccountLogin.challenge(v)));
        String url="https://nexora.example/auth/browser?ticket="+t;
        var start=ManagedAccountLogin.parseStart("https://nexora.example",v,new JSONObject().put("transaction",t).put("browser_url",url).put("expires_in",900));
        assertEquals(v,start.verifier());assertEquals(url,start.browserUrl());
        for(String invalid:new String[]{"http://nexora.example/auth/browser?ticket="+t,"https://evil.example/auth/browser?ticket="+t,"https://nexora.example/other?ticket="+t,"https://nexora.example/auth/browser?ticket="+t+"&redirect=evil","https://user@nexora.example/auth/browser?ticket="+t}){
            try{ManagedAccountLogin.validatedBrowser("https://nexora.example",invalid);fail(invalid);}catch(IllegalArgumentException ok){}
        }
    }
    @Test public void onlyOpaqueNexoraTokenAndActivationStatus()throws Exception{
        assertNull(ManagedAccountLogin.parseResult(new JSONObject().put("status","pending_activation")).token());
        String t=ManagedAccountLogin.random();assertEquals(t,ManagedAccountLogin.parseResult(new JSONObject().put("status","ready").put("token",t)).token());
        for(JSONObject unsafe:new JSONObject[]{new JSONObject().put("status","ready").put("token","x"),new JSONObject().put("status","ready").put("token",t).put("gateway","https://evil.example"),new JSONObject().put("status","pending").put("provider_token",t)}){
            try{ManagedAccountLogin.parseResult(unsafe);fail();}catch(Exception ok){}
        }
    }
}
