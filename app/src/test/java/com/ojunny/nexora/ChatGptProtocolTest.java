package com.ojunny.nexora;
import java.io.*;
import java.security.*;
import java.security.interfaces.RSAPublicKey;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class ChatGptProtocolTest {
    private static final String CLIENT="oaiapp_QA_test1", REDIRECT="http://127.0.0.1:34567/auth/callback";
    private ChatGptProtocol.Attempt attempt(String client){return new ChatGptProtocol.Attempt(client,"urn:uuid:fixture",REDIRECT,"state-qa","nonce-qa","dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk");}
    @Test public void oauthParametersAndExactExchange()throws Exception{
        ChatGptProtocol.Attempt a=attempt(ChatGptProtocol.DYNAMIC);
        Map<String,String> p=ChatGptProtocol.params(new java.net.URI(a.authorization()).getRawQuery());
        assertEquals(ChatGptProtocol.DYNAMIC,p.get("client_id"));assertEquals("Nexora Assistant",p.get("agent_name_hint"));assertEquals("urn:uuid:fixture",p.get("ext_agent_host_id"));assertEquals("S256",p.get("code_challenge_method"));assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",p.get("code_challenge"));assertEquals(REDIRECT,p.get("redirect_uri"));
        ChatGptProtocol.Grant g=a.callback("/auth/callback?state=state-qa&client_id="+CLIENT+"&code=synthetic");
        assertEquals(CLIENT,a.exchange(g).get("client_id"));assertEquals(REDIRECT,a.exchange(g).get("redirect_uri"));assertFalse(a.exchange(g).containsKey("client_secret"));
        assertFalse(ChatGptProtocol.params(new java.net.URI(attempt(CLIENT).authorization()).getRawQuery()).containsKey("agent_name_hint"));
        assertEquals(CLIENT,attempt(CLIENT).callback("/auth/callback?state=state-qa&code=qa").client());
    }
    @Test public void rejectWrongStateClientPathDuplicateAndDenial(){
        for(String url:new String[]{"/auth/callback?state=wrong&code=qa&client_id="+CLIENT,"/callback?state=state-qa&code=qa&client_id="+CLIENT,
                "/auth/callback?state=state-qa&state=state-qa&code=qa&client_id="+CLIENT,"/auth/callback?state=state-qa&code=qa","/auth/callback?state=state-qa&error=access_denied","http://evil/auth/callback?state=state-qa&code=qa&client_id="+CLIENT})
            assertThrows(Exception.class,()->attempt(ChatGptProtocol.DYNAMIC).callback(url));
        assertThrows(Exception.class,()->attempt(CLIENT).callback("/auth/callback?state=state-qa&code=qa&client_id=oaiapp_other"));
    }
    @Test public void explicitScopes(){assertFalse(ChatGptProtocol.plan("openid profile email"));assertFalse(ChatGptProtocol.plan("openid chatgpt.tokens.use.direct"));assertTrue(ChatGptProtocol.plan(ChatGptProtocol.SCOPES));}
    private static String b64(byte[] b){return Base64.getUrlEncoder().withoutPadding().encodeToString(b);}
    private static String jwt(KeyPair key,JSONObject claims)throws Exception{
        String content=b64(new JSONObject().put("alg","RS256").put("kid","qa").toString().getBytes(StandardCharsets.UTF_8))+"."+b64(claims.toString().getBytes(StandardCharsets.UTF_8));Signature s=Signature.getInstance("SHA256withRSA");s.initSign(key.getPrivate());s.update(content.getBytes(StandardCharsets.US_ASCII));return content+"."+b64(s.sign());
    }
    @Test public void signedIdentityRejectsInvalidClaimsAndTampering()throws Exception{
        KeyPairGenerator gen=KeyPairGenerator.getInstance("RSA");gen.initialize(2048);KeyPair key=gen.generateKeyPair();RSAPublicKey pub=(RSAPublicKey)key.getPublic();
        JSONObject jwks=new JSONObject().put("keys",new JSONArray().put(new JSONObject().put("kty","RSA").put("kid","qa").put("n",b64(pub.getModulus().toByteArray())).put("e",b64(pub.getPublicExponent().toByteArray()))));
        JSONObject claims=new JSONObject().put("iss",ChatGptProtocol.ISSUER).put("aud",CLIENT).put("sub","fixture-sub").put("nonce","nonce-qa").put("exp",2000);
        String signed=jwt(key,claims);assertEquals("fixture-sub",ChatGptProtocol.verifiedIdentity(signed,jwks,CLIENT,"nonce-qa",1000).getString("sub"));
        assertThrows(Exception.class,()->ChatGptProtocol.verifiedIdentity(signed,jwks,CLIENT,"wrong",1000));
        assertThrows(Exception.class,()->ChatGptProtocol.verifiedIdentity(signed,jwks,"oaiapp_other","nonce-qa",1000));
        assertThrows(Exception.class,()->ChatGptProtocol.verifiedIdentity(signed,jwks,CLIENT,"nonce-qa",2001));
        assertThrows(Exception.class,()->ChatGptProtocol.verifiedIdentity(jwt(key,claims.put("iss","https://wrong.invalid")),jwks,CLIENT,"nonce-qa",1000));
        assertThrows(Exception.class,()->ChatGptProtocol.verifiedIdentity(signed.substring(0,signed.lastIndexOf('.')+1)+"bad",jwks,CLIENT,"nonce-qa",1000));
    }
    @Test public void catalogFiltersVisibilityAndPreservesOrder()throws Exception{
        JSONArray a=new JSONArray().put(new JSONObject().put("slug","hidden").put("display_name","Hidden").put("visibility","hidden"))
            .put(new JSONObject().put("slug","qa-a").put("display_name","Fixture A").put("visibility","list"))
            .put(new JSONObject().put("slug","qa-b").put("display_name","Fixture B").put("visibility","list"));
        JSONArray out=ChatGptProtocol.catalog(new JSONObject().put("models",a));assertEquals(2,out.length());
        assertEquals("qa-a",ChatGptProtocol.select(out,"ignored",true));assertEquals("qa-b",ChatGptProtocol.select(out,"qa-b",false));
        assertThrows(Exception.class,()->ChatGptProtocol.select(out,"hidden",false));
        JSONObject payload=ChatGptProtocol.payload("qa-a",new JSONArray().put(new JSONObject().put("role","user").put("content","synthetic")));
        assertFalse(payload.getBoolean("store"));assertTrue(payload.getBoolean("stream"));assertFalse(payload.has("tools"));assertEquals(4,payload.length());
    }
    private String sse(String s)throws Exception{return ChatGptProtocol.stream(new BufferedReader(new StringReader(s)));}
    @Test public void streamOnlyReturnsCompletedText()throws Exception{
        String delta="data: {\"type\":\"response.output_text.delta\",\"delta\":\"Hola\"}\n\n";
        assertEquals("Hola",sse(delta+"data: {\"type\":\"response.completed\"}\n\n"));
        assertThrows(Exception.class,()->sse(delta));
        for(String event:new String[]{"response.failed","response.incomplete","error"})assertThrows(Exception.class,()->sse(delta+"data: {\"type\":\""+event+"\"}\n\n"));
    }
    @Test public void separateAccountRecordsEvenWithSameEmailAndLogout()throws Exception{
        JSONObject state=new JSONObject().put("host","fixture").put("accounts",new JSONObject());
        JSONObject a=new JSONObject().put("client",CLIENT).put("sub","sub1").put("email","same@example.invalid").put("access","fake-token1").put("refresh","refresh1").put("id_token","fixture1");
        JSONObject b=new JSONObject().put("client","oaiapp_QA_test2").put("sub","sub2").put("email","same@example.invalid").put("access","fake-token2").put("refresh","refresh2");
        ChatGptProtocol.activate(state,a);ChatGptProtocol.activate(state,b);assertEquals("oaiapp_QA_test2",state.getString("active"));assertEquals(2,state.getJSONObject("accounts").length());
        assertThrows(Exception.class,()->ChatGptProtocol.activate(state,new JSONObject().put("client",CLIENT).put("sub","wrong")));
        ChatGptProtocol.signOut(state,"oaiapp_QA_test2");assertFalse(state.has("active"));assertEquals("sub2",b.getString("sub"));assertFalse(b.has("access"));assertFalse(b.has("refresh"));assertEquals("fake-token1",a.getString("access"));
        Map<String,String> refresh=ChatGptProtocol.refresh(CLIENT,"fixture-refresh");assertEquals(CLIENT,refresh.get("client_id"));assertFalse(refresh.containsKey("scope"));assertFalse(refresh.containsKey("client_secret"));
        Map<String,String> revoke=ChatGptProtocol.revoke(CLIENT,"fixture-refresh");assertEquals("refresh_token",revoke.get("token_type_hint"));
        assertThrows(Exception.class,()->ChatGptProtocol.refresh(ChatGptProtocol.DYNAMIC,"fixture-refresh"));
    }
    private String callback(ChatGptLogin login,String target)throws Exception{
        java.net.URI uri=new java.net.URI(login.attempt.redirect());try(java.net.Socket s=new java.net.Socket("127.0.0.1",uri.getPort())){
            s.setSoTimeout(3000);s.getOutputStream().write(("GET "+target+" HTTP/1.1\r\nHost: 127.0.0.1:"+uri.getPort()+"\r\n\r\n").getBytes(StandardCharsets.US_ASCII));s.getOutputStream().flush();return new BufferedReader(new InputStreamReader(s.getInputStream(),StandardCharsets.UTF_8)).readLine();
        }
    }
    @Test public void realLoopbackRejectsInvalidStateThenDenialWithoutProviderNetwork()throws Exception{
        java.util.concurrent.ExecutorService ex=java.util.concurrent.Executors.newSingleThreadExecutor();
        try(ChatGptLogin login=new ChatGptLogin(ChatGptProtocol.DYNAMIC,"urn:uuid:fixture")){
            java.util.concurrent.Future<String> result=ex.submit(()->{try{login.finish(null);return "unexpected";}catch(Exception e){return e.getMessage();}});
            assertTrue(callback(login,"/wrong?error=access_denied&state="+login.attempt.state()).contains("400"));
            assertTrue(callback(login,"/auth/callback?error=access_denied&state=wrong").contains("400"));
            assertFalse(result.isDone());assertTrue(callback(login,"/auth/callback?error=access_denied&state="+login.attempt.state()).contains("400"));
            assertTrue(result.get(5,java.util.concurrent.TimeUnit.SECONDS).contains("cancelada"));
        }finally{ex.shutdownNow();}
    }
    @Test public void cancelledListenerStops()throws Exception{
        java.util.concurrent.ExecutorService ex=java.util.concurrent.Executors.newSingleThreadExecutor();
        try(ChatGptLogin login=new ChatGptLogin(ChatGptProtocol.DYNAMIC,"urn:uuid:fixture")){
            java.util.concurrent.Future<Boolean> result=ex.submit(()->{try{login.finish(null);return false;}catch(Exception e){return true;}});login.close();assertTrue(result.get(4,java.util.concurrent.TimeUnit.SECONDS));
        }finally{ex.shutdownNow();}
    }
    @Test public void directDraftUsesOnlyReviewedFieldsAndRejectsMalformedOutput()throws Exception{
        ReplyDraftPolicy.Request req=new ReplyDraftPolicy.Request("qa-a","Message only","Brief","Context supplied",true);
        JSONObject payload=ChatGptProtocol.draftPayload("qa-a",req);
        assertFalse(payload.has("tools"));assertFalse(payload.getBoolean("store"));assertTrue(payload.getBoolean("stream"));
        JSONArray input=payload.getJSONArray("input");assertEquals(1,input.length());
        JSONObject data=new JSONObject(input.getJSONObject(0).getString("content"));assertEquals(3,data.length());assertEquals("Message only",data.getString("message"));assertFalse(data.has("contact"));
        assertThrows(Exception.class,()->new ReplyDraftPolicy.Request("qa-a","Message only","",""));
        assertEquals("Hola",ChatGptProtocol.draftResult("{\"draft\":\"Hola\",\"needs_review\":false}","qa-a").draft());
        assertTrue(ChatGptProtocol.draftResult("{\"needs_review\":true,\"draft\":null}","qa-a").needsReview());
        for(String bad:new String[]{"prefix {\"draft\":\"Hola\",\"needs_review\":false}","{\"draft\":\"Hola\",\"draft\":\"Other\",\"needs_review\":false}","{\"draft\":\"Hola\",\"needs_review\":true}","{\"draft\":null,\"needs_review\":false}","{draft:'Hi',needs_review:false}","{\"draft\":\"Hola\",\"needs_review\":false,\"extra\":1}"})assertThrows(Exception.class,()->ChatGptProtocol.draftResult(bad,"qa-a"));
    }
    @Test public void identityOnlyAndAccessTokenHash()throws Exception{
        JSONObject identity=new JSONObject().put("id_token","signed-fixture");
        ChatGptProtocol.applyTokens(identity,new JSONObject().put("scope","openid profile email"),"",1000);
        assertTrue(identity.has("id_token"));assertFalse(identity.has("access"));assertFalse(ChatGptProtocol.plan(identity.getString("scopes")));
        assertThrows(Exception.class,()->ChatGptProtocol.applyTokens(identity,new JSONObject().put("scope",ChatGptProtocol.SCOPES),"",1000));
        JSONObject claims=new JSONObject();ChatGptProtocol.verifyAccessHash(claims,"fixture-access");
        byte[] digest=MessageDigest.getInstance("SHA-256").digest("fixture-access".getBytes(StandardCharsets.US_ASCII));claims.put("at_hash",b64(Arrays.copyOf(digest,16)));
        ChatGptProtocol.verifyAccessHash(claims,"fixture-access");assertThrows(Exception.class,()->ChatGptProtocol.verifyAccessHash(claims,"wrong"));assertThrows(Exception.class,()->ChatGptProtocol.verifyAccessHash(claims,""));
    }
    @Test public void quotaFailureFromSseIsExplicit(){
        String failure="data: {\"type\":\"response.failed\",\"response\":{\"error\":{\"code\":\"subscription_sharing_usage_limit_exceeded\"}}}\n\n";
        Exception e=assertThrows(Exception.class,()->sse(failure));assertEquals(ChatGptProtocol.usageError(),e.getMessage());
    }
}
