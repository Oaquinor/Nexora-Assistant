package com.ojunny.nexora;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

final class ChatGptClient {
    private static HttpURLConnection connection(String url,String bearer)throws Exception{
        if(!url.startsWith(ChatGptProtocol.ISSUER+"/")&&!url.startsWith(ChatGptProtocol.RESOURCE+"/"))throw new IOException("Destino no autorizado.");
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(12000);c.setReadTimeout(30000);c.setUseCaches(false);c.setRequestProperty("Accept","application/json");
        if(bearer!=null){if(bearer.contains("\r")||bearer.contains("\n")||bearer.isEmpty())throw new IOException("Sesión inválida.");c.setRequestProperty("Authorization","Bearer "+bearer);}return c;
    }
    private static void send(HttpURLConnection c,String body,String mime)throws Exception{c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Content-Type",mime);byte[] bytes=body.getBytes(StandardCharsets.UTF_8);c.setFixedLengthStreamingMode(bytes.length);try(OutputStream o=c.getOutputStream()){o.write(bytes);}}
    private static void status(HttpURLConnection c)throws Exception{
        int code=c.getResponseCode();if(code==401)throw new IOException("Sesión vencida o revocada. Continúa con ChatGPT otra vez.");
        if(code==403)throw new IOException("Tu cuenta no autorizó este acceso.");
        if(code==402||code==429)throw new IOException(ChatGptProtocol.usageError());
        if(code<200||code>=300)throw new IOException("No se completó la conexión oficial (HTTP "+code+").");
    }
    private static JSONObject json(HttpURLConnection c)throws Exception{
        status(c);try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] buffer=new byte[4096];int n;while((n=in.read(buffer))!=-1){if(out.size()+n>1024*1024)throw new IOException("Respuesta demasiado grande.");out.write(buffer,0,n);}return new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));}
    }
    private static JSONObject get(String url,String token)throws Exception{HttpURLConnection c=connection(url,token);try{return json(c);}finally{c.disconnect();}}
    private static JSONObject token(Map<String,String> params)throws Exception{HttpURLConnection c=connection(ChatGptProtocol.TOKEN,null);try{send(c,ChatGptProtocol.form(params),"application/x-www-form-urlencoded");return json(c);}finally{c.disconnect();}}
    static JSONObject exchange(ChatGptProtocol.Attempt attempt,ChatGptProtocol.Grant grant,JSONObject existing)throws Exception{
        JSONObject token=token(attempt.exchange(grant));String jwt=token.getString("id_token");
        JSONObject claims=ChatGptProtocol.verifiedIdentity(jwt,get(ChatGptProtocol.JWKS,null),grant.client(),attempt.nonce(),System.currentTimeMillis()/1000);
        ChatGptProtocol.verifyAccessHash(claims,token.optString("access_token"));
        if(existing!=null&&(!grant.client().equals(existing.getString("client"))||!claims.getString("sub").equals(existing.getString("sub"))))throw new IOException("La identidad no coincide con la cuenta guardada.");
        JSONObject account=new JSONObject().put("client",grant.client()).put("sub",claims.getString("sub")).put("email",claims.optString("email","Cuenta ChatGPT")).put("id_token",jwt);if(existing!=null&&existing.has("manual"))account.put("manual",existing.getString("manual"));return ChatGptProtocol.applyTokens(account,token,"",System.currentTimeMillis());
    }
    static synchronized JSONObject valid(ChatGptAccounts store)throws Exception{
        JSONObject a=store.active();if(a==null||!a.has("access")||!ChatGptProtocol.plan(a.optString("scopes")))throw new IOException("El uso del plan no está autorizado.");
        if(a.optLong("expires")>System.currentTimeMillis()+60000)return a;
        String refresh=a.optString("refresh");if(refresh.isEmpty())throw new IOException("Continúa con ChatGPT para renovar tu sesión.");
        Map<String,String> fields=ChatGptProtocol.refresh(a.getString("client"),refresh);
        JSONObject next=ChatGptProtocol.applyTokens(a,token(fields),a.getString("scopes"),System.currentTimeMillis());store.replaceIfCurrent(a,next);
        if(!ChatGptProtocol.plan(next.optString("scopes")))throw new IOException("El uso del plan no está autorizado.");return next;
    }
    static JSONArray models(ChatGptAccounts s)throws Exception{return ChatGptProtocol.catalog(get(ChatGptProtocol.RESOURCE+"/models",valid(s).getString("access")));}
    static GatewayClient.ChatResult chat(ChatGptAccounts s,String model,JSONArray messages,ConversationRequest control,java.util.function.Consumer<String> progress)throws Exception{
        control.check();JSONObject a=valid(s);control.check();
        JSONArray catalog=ChatGptProtocol.catalog(get(ChatGptProtocol.RESOURCE+"/models",a.getString("access")));
        String selected=ChatGptProtocol.select(catalog,model,"auto".equals(model));
        control.check();return new GatewayClient.ChatResult(respond(a.getString("access"),ChatGptProtocol.payload(selected,messages),control,progress),selected);
    }
    static GatewayClient.ChatResult chatBound(ChatGptAccounts s,String model,JSONArray messages,ConversationRequest control,String expectedStamp,java.util.function.BooleanSupplier current)throws Exception{
        control.check();if(!current.getAsBoolean())throw new IOException("La autorización dejó de estar vigente.");
        JSONObject a=valid(s);if(!expectedStamp.equals(ChatGptAccounts.stamp(a)))throw new IOException("La cuenta cambió.");
        String bearer=a.getString("access");JSONArray catalog=ChatGptProtocol.catalog(get(ChatGptProtocol.RESOURCE+"/models",bearer));
        String selected=ChatGptProtocol.select(catalog,model,"auto".equals(model));
        control.check();if(!current.getAsBoolean())throw new IOException("La autorización dejó de estar vigente.");
        return new GatewayClient.ChatResult(respond(bearer,ChatGptProtocol.payload(selected,messages),control,null),selected);
    }
    static ReplyDraftPolicy.Result draft(ChatGptAccounts s,ReplyDraftPolicy.Request request,java.util.function.BooleanSupplier current)throws Exception{
        if(!request.official()||!current.getAsBoolean())throw new IOException("La revisión dejó de estar vigente.");
        JSONObject a=valid(s);String bearer=a.getString("access");
        JSONArray catalog=ChatGptProtocol.catalog(get(ChatGptProtocol.RESOURCE+"/models",bearer));
        String selected=ChatGptProtocol.select(catalog,request.model(),"auto".equals(request.model()));
        if(!current.getAsBoolean())throw new IOException("La revisión dejó de estar vigente.");
        ReplyDraftPolicy.Result result=ChatGptProtocol.draftResult(respond(bearer,ChatGptProtocol.draftPayload(selected,request),null,null),selected);
        if(!current.getAsBoolean())throw new IOException("La revisión dejó de estar vigente.");
        // Same bearer, not an inference request; fail closed if its authorization no longer works.
        JSONArray verify=ChatGptProtocol.catalog(get(ChatGptProtocol.RESOURCE+"/models",bearer));ChatGptProtocol.select(verify,selected,false);
        if(!current.getAsBoolean())throw new IOException("La revisión dejó de estar vigente.");return result;
    }
    private static String respond(String bearer,JSONObject payload,ConversationRequest control,java.util.function.Consumer<String> progress)throws Exception{
        HttpURLConnection c=connection(ChatGptProtocol.RESOURCE+"/responses",bearer);try{
            if(control!=null)control.attach(c);c.setReadTimeout(90000);c.setRequestProperty("Accept","text/event-stream");if(control!=null)control.check();send(c,payload.toString(),"application/json");status(c);
            try(BufferedReader in=new BufferedReader(new InputStreamReader(c.getInputStream(),StandardCharsets.UTF_8))){return ChatGptProtocol.stream(in,control,progress);}
        }finally{if(control!=null)control.release(c);c.disconnect();}
    }
    static boolean revoke(JSONObject a){
        if(a==null||a.optString("refresh").isEmpty())return false;
        try{String endpoint=get(ChatGptProtocol.DISCOVERY,null).getString("revocation_endpoint");if(!endpoint.equals(ChatGptProtocol.ISSUER+"/api/accounts/oauth/revoke"))return false;
            Map<String,String> fields=ChatGptProtocol.revoke(a.getString("client"),a.getString("refresh"));
            HttpURLConnection c=connection(endpoint,null);try{send(c,ChatGptProtocol.form(fields),"application/x-www-form-urlencoded");return c.getResponseCode()==200;}finally{c.disconnect();}
        }catch(Exception e){return false;}
    }
}
