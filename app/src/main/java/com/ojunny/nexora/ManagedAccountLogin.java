package com.ojunny.nexora;

import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.Base64;

/** Nexora-managed OIDC flow. The browser handles all identity credentials.
 * The app receives a short-lived transaction and proves possession of a random
 * verifier over HTTPS; it never receives an OpenClaw address or provider token.
 */
final class ManagedAccountLogin {
    record Start(String transaction,String browserUrl,String verifier,int expires){}
    record Result(String status,String token){}
    static boolean opaque(String s){return s!=null&&s.matches("[A-Za-z0-9_-]{43}");}
    static String challenge(String verifier)throws Exception{
        if(!opaque(verifier))throw new IllegalArgumentException("Invalid verifier");
        return Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
    }
    static String random(){byte[] bytes=new byte[32];new SecureRandom().nextBytes(bytes);return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);}
    static String validatedBrowser(String base,String raw){
        URI service=Endpoint.parse(base),url=URI.create(raw);
        if(!"https".equalsIgnoreCase(url.getScheme())||!service.getRawAuthority().equalsIgnoreCase(url.getRawAuthority())||url.getUserInfo()!=null||url.getFragment()!=null||!"/auth/browser".equals(url.getPath())||url.getRawQuery()==null||!url.getRawQuery().matches("ticket=[A-Za-z0-9_-]{43}"))throw new IllegalArgumentException("Destino de inicio no válido.");
        return url.toString();
    }
    static Start parseStart(String base,String verifier,JSONObject obj)throws Exception{
        if(obj.length()!=3)throw new IOException("El servicio no devolvió una sesión válida.");
        String tx=obj.getString("transaction"),url=validatedBrowser(base,obj.getString("browser_url"));Object time=obj.get("expires_in");
        if(!opaque(tx)||!opaque(verifier)||!(time instanceof Number)||obj.getInt("expires_in")<60||obj.getInt("expires_in")>900)throw new IOException("El servicio no devolvió una sesión válida.");
        return new Start(tx,url,verifier,obj.getInt("expires_in"));
    }
    static Result parseResult(JSONObject obj)throws Exception{
        String status=obj.getString("status");
        if(status.equals("ready")){
            String token=obj.getString("token");if(obj.length()!=2||!opaque(token))throw new IOException("Credencial Nexora inválida.");return new Result(status,token);
        }
        if(obj.length()!=1||!status.matches("pending|pending_activation|denied|invalid"))throw new IOException("Estado de inicio no válido.");
        return new Result(status,null);
    }
    static Start begin(String base,ConversationRequest control)throws Exception{
        String verifier=random();
        return parseStart(base,verifier,post(base,"/v1/auth/start",new JSONObject().put("device_challenge",challenge(verifier)),control));
    }
    static Result complete(String base,Start start,ConversationRequest control)throws Exception{
        return parseResult(post(base,"/v1/auth/complete",new JSONObject().put("transaction",start.transaction()).put("device_verifier",start.verifier()),control));
    }
    private static JSONObject post(String origin,String path,JSONObject body,ConversationRequest control)throws Exception{
        URI uri=Endpoint.parse(origin).resolve(path);
        HttpURLConnection conn=(HttpURLConnection)uri.toURL().openConnection();try{
            control.attach(conn);conn.setInstanceFollowRedirects(false);conn.setConnectTimeout(10000);conn.setReadTimeout(15000);
            conn.setRequestMethod("POST");conn.setDoOutput(true);conn.setRequestProperty("Content-Type","application/json");conn.setRequestProperty("Accept","application/json");
            byte[] data=body.toString().getBytes(StandardCharsets.UTF_8);conn.setFixedLengthStreamingMode(data.length);
            control.check();try(OutputStream stream=conn.getOutputStream()){stream.write(data);}
            int status=conn.getResponseCode();control.check();
            if(status==410)return new JSONObject().put("status","invalid");
            if(status==429)throw new IOException("Demasiados intentos. Espera antes de volver a iniciar sesión.");
            if(status!=200)throw new IOException("El servicio de inicio de Nexora no está disponible.");
            try(InputStream stream=conn.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] b=new byte[4096];int n;while((n=stream.read(b))!=-1){control.check();if(out.size()+n>8192)throw new IOException("Respuesta de inicio demasiado grande.");out.write(b,0,n);}
                return new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));
            }
        }finally{control.release(conn);conn.disconnect();}
    }
}
