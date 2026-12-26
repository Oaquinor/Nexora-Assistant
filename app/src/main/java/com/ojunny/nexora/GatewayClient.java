package com.ojunny.nexora;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import org.json.*;

final class GatewayClient {
    private static final int MAX_RESPONSE=512*1024;
    static String chat(String origin,String token,String model,JSONArray messages)throws Exception{
        URI base=Endpoint.parse(origin);
        HttpURLConnection c=(HttpURLConnection)base.resolve("/v1/chat/completions").toURL().openConnection();
        try{
            c.setInstanceFollowRedirects(false);
            c.setRequestMethod("POST"); c.setDoOutput(true);
            c.setConnectTimeout(12000); c.setReadTimeout(90000);
            c.setRequestProperty("Authorization","Bearer "+token);
            c.setRequestProperty("Content-Type","application/json; charset=utf-8");
            c.setRequestProperty("Accept","application/json");
            JSONObject payload=new JSONObject().put("model",Endpoint.model(model)).put("messages",messages).put("stream",false);
            try(OutputStream out=c.getOutputStream()){out.write(payload.toString().getBytes(StandardCharsets.UTF_8));}
            int status=c.getResponseCode();
            if(status==401||status==403)throw new IOException("Acceso rechazado. Revisa el token de tu conexión.");
            if(status==429)throw new IOException("El servicio alcanzó su límite de uso. Inténtalo más tarde.");
            if(status<200||status>=300)throw new IOException("El servidor respondió HTTP "+status+". Comprueba OpenClaw.");
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] b=new byte[4096];int n;
                while((n=in.read(b))!=-1){if(out.size()+n>MAX_RESPONSE)throw new IOException("Respuesta demasiado grande.");out.write(b,0,n);}
                JSONObject response=new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));
                String s=response.getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content","");
                if(s.trim().isEmpty())throw new IOException("El agente no devolvió texto.");
                return s;
            }
        } finally {c.disconnect();}
    }
}
