package com.ojunny.nexora;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import org.json.*;

final class GatewayClient {
    private static final int MAX_RESPONSE=512*1024;
    static JSONObject exchange(String origin,String code)throws Exception{
        return request(origin,"/v1/session/redeem",null,new JSONObject().put("code",code));
    }
    static JSONObject health(String origin,String token)throws Exception{
        return request(origin,"/health",token,null);
    }
    static ManagedSession.Verified sessionStatus(String origin,String token)throws Exception{
        HttpURLConnection c=(HttpURLConnection)Endpoint.parse(origin).resolve("/v1/session/status").toURL().openConnection();
        try{
            c.setInstanceFollowRedirects(false);c.setConnectTimeout(8000);c.setReadTimeout(8000);
            c.setRequestProperty("Authorization","Bearer "+token);c.setRequestProperty("Accept","application/json");
            ManagedSession.State state=ManagedSession.classify(c.getResponseCode());
            if(state!=ManagedSession.State.READY)throw new ManagedSession.AccessException(state,BuildConfig.NEXORA_PRIVATE_PILOT);
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] b=new byte[1024];int n;while((n=in.read(b))!=-1){if(out.size()+n>4096)throw new IOException("Estado de sesión inválido.");out.write(b,0,n);}
                return ManagedSession.parse(new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8)));
            }
        }finally{c.disconnect();}
    }
    static JSONObject models(String origin,String token)throws Exception{return request(origin,"/v1/models",token,null);}
    static void revoke(String origin,String token)throws Exception{
        request(origin,"/v1/session/revoke",token,new JSONObject());
    }
    private static JSONObject request(String origin,String path,String token,JSONObject payload)throws Exception{
        HttpURLConnection c=(HttpURLConnection)Endpoint.parse(origin).resolve(path).toURL().openConnection();
        try{
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(12000); c.setReadTimeout(path.equals("/v1/replies/draft")?90000:12000);
            c.setRequestProperty("Accept","application/json");
            if(token!=null)c.setRequestProperty("Authorization","Bearer "+token);
            if(payload!=null){
                c.setRequestMethod("POST");c.setDoOutput(true);
                c.setRequestProperty("Content-Type","application/json; charset=utf-8");
                try(OutputStream out=c.getOutputStream()){out.write(payload.toString().getBytes(StandardCharsets.UTF_8));}
            }
            int status=c.getResponseCode();
            if(status==403&&path.equals("/v1/replies/draft"))throw new IOException("Tu servicio o agente aún no autoriza borradores con IA.");
            if(status==401||status==403||status==410)throw new IOException("Acceso vencido o invitación no válida.");
            if(status==429)throw new IOException("Demasiados intentos. Espera un momento.");
            if(status<200||status>=300)throw new IOException("No se pudo completar la conexión ("+status+").");
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] b=new byte[4096];int n;
                while((n=in.read(b))!=-1){if(out.size()+n>MAX_RESPONSE)throw new IOException("Respuesta demasiado grande.");out.write(b,0,n);}
                return new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));
            }
        }finally{c.disconnect();}
    }
    static ReplyDraftPolicy.Result replyDraft(String origin,String token,ReplyDraftPolicy.Request input)throws Exception{
        if(input.official()||token==null||token.isEmpty())throw new IOException("Vincula tu cuenta de IA primero.");
        JSONObject payload=new JSONObject().put("model",input.model()).put("message",input.message()).put("style",input.style()).put("context",input.context());
        JSONObject response=request(origin,"/v1/replies/draft",token,payload);
        Object review=response.opt("needs_review");Object raw=response.opt("draft");JSONObject selected=response.optJSONObject("selected");
        if(!(review instanceof Boolean)||selected==null||raw==null||(!(raw instanceof String)&&raw!=JSONObject.NULL))throw new IOException("El servicio devolvió un borrador no válido.");
        try{return new ReplyDraftPolicy.Result(raw==JSONObject.NULL?null:(String)raw,selected.optString("label",""),(Boolean)review);}
        catch(IllegalArgumentException ex){throw new IOException("El servicio devolvió un borrador no válido.");}
    }
    static final class ChatResult {final String text,selected;ChatResult(String t,String s){text=t;selected=s;}}
    static ChatResult chat(String origin,String token,String model,JSONArray messages,ConversationRequest control)throws Exception{
        return chatPath(origin,token,model,messages,control,false);
    }
    static ChatResult plan(String origin,String token,String model,JSONArray messages,ConversationRequest control)throws Exception{
        return chatPath(origin,token,model,messages,control,true);
    }
    private static ChatResult chatPath(String origin,String token,String model,JSONArray messages,ConversationRequest control,boolean planning)throws Exception{
        URI base=Endpoint.parse(origin);
        HttpURLConnection c=(HttpURLConnection)base.resolve(planning?"/v1/plans/propose":"/v1/chat/completions").toURL().openConnection();
        try{
            control.attach(c);c.setInstanceFollowRedirects(false);
            c.setRequestMethod("POST"); c.setDoOutput(true);
            c.setConnectTimeout(12000); c.setReadTimeout(90000);
            c.setRequestProperty("Authorization","Bearer "+token);
            c.setRequestProperty("Content-Type","application/json; charset=utf-8");
            c.setRequestProperty("Accept","application/json");
            JSONObject payload=new JSONObject().put("model",Endpoint.model(model)).put("messages",messages).put("stream",false);
            control.check();try(OutputStream out=c.getOutputStream()){out.write(payload.toString().getBytes(StandardCharsets.UTF_8));}
            int status=c.getResponseCode();
            if(planning&&status==403)throw new IOException("Tu operador aún no habilitó un agente de planificación sin herramientas.");
            if(status==401||status==403)throw new IOException("Tu sesión ha expirado. Vuelve a vincular tu cuenta.");
            if(status==429)throw new IOException("El servicio alcanzó su límite de uso. Inténtalo más tarde.");
            if(status<200||status>=300)throw new IOException("El servidor respondió HTTP "+status+". Inténtalo de nuevo más tarde.");
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] b=new byte[4096];int n;
                while((n=in.read(b))!=-1){control.check();if(out.size()+n>MAX_RESPONSE)throw new IOException("Respuesta demasiado grande.");out.write(b,0,n);}
                control.check();JSONObject response=new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));
                String s=response.getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content","");
                if(s.trim().isEmpty())throw new IOException("El agente no devolvió texto.");
                JSONObject selected=response.optJSONObject("selected");
                return new ChatResult(s,selected==null?"Agente seleccionado":selected.optString("label","Agente seleccionado"));
            }
        } finally {control.release(c);c.disconnect();}
    }
}
