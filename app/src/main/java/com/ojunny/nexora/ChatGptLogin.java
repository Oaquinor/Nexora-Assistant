package com.ojunny.nexora;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/** One temporary listener bound only to loopback. Never echoes codes or credentials. */
final class ChatGptLogin implements AutoCloseable {
    private final ServerSocket listener;
    final ChatGptProtocol.Attempt attempt;
    private volatile boolean cancelled; private volatile Socket accepted;
    ChatGptLogin(String client,String host)throws Exception{
        listener=new ServerSocket();listener.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"),0),4);listener.setSoTimeout(1000);
        attempt=new ChatGptProtocol.Attempt(client,host,"http://127.0.0.1:"+listener.getLocalPort()+ChatGptProtocol.CALLBACK,ChatGptProtocol.random(),ChatGptProtocol.random(),ChatGptProtocol.random());
    }
    private static String line(InputStream in,long deadline)throws IOException{
        ByteArrayOutputStream b=new ByteArrayOutputStream();int c;while((c=in.read())!=-1&&c!='\n'){if(System.nanoTime()>deadline||b.size()>=16000)throw new IOException("Solicitud inválida.");if(c!='\r')b.write(c);}return b.toString("US-ASCII");
    }
    private static void reply(Socket s,boolean ok)throws IOException{
        byte[] body=(ok?"<!doctype html><meta charset=utf-8><title>Nexora</title><h1>Autorización recibida</h1><p>Vuelve a Nexora para comprobar tu cuenta.</p>":"<!doctype html><meta charset=utf-8><title>Nexora</title><p>Solicitud no válida. Vuelve a Nexora.</p>").getBytes(StandardCharsets.UTF_8);
        OutputStream o=s.getOutputStream();o.write(("HTTP/1.1 "+(ok?"200 OK":"400 Bad Request")+"\r\nContent-Type: text/html; charset=utf-8\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nContent-Security-Policy: default-src 'none'\r\nConnection: close\r\nContent-Length: "+body.length+"\r\n\r\n").getBytes(StandardCharsets.US_ASCII));o.write(body);o.flush();
    }
    JSONObject finish(JSONObject existing)throws Exception{
        long deadline=System.nanoTime()+600_000_000_000L;
        while(!cancelled&&System.nanoTime()<deadline){
            ChatGptProtocol.Grant grant=null;
            try(Socket s=listener.accept()){
                accepted=s;s.setSoTimeout(1000);InputStream in=s.getInputStream();long readDeadline=System.nanoTime()+3_000_000_000L;
                String first=line(in,readDeadline),host="";int size=first.length(),headers=0;boolean end=false;
                for(int i=0;i<32;i++){String h=line(in,readDeadline);size+=h.length();if(size>24000)throw new IOException("Solicitud inválida.");if(h.isEmpty()){end=true;break;}if(h.regionMatches(true,0,"Host:",0,5)){host=h.substring(5).trim();headers++;}}
                String[] p=first.split(" ",3);
                if(end&&headers==1&&p.length==3&&p[0].equals("GET")&&p[2].startsWith("HTTP/1.")&&host.equals("127.0.0.1:"+listener.getLocalPort())){
                    // Invalid local requests cannot terminate the OAuth attempt or initiate exchange.
                    try{java.util.Map<String,String> params=ChatGptProtocol.params(new URI(p[1]).getRawQuery());
                        if(ChatGptProtocol.CALLBACK.equals(new URI(p[1]).getPath())&&attempt.state().equals(params.get("state"))&&params.containsKey("error")){reply(s,false);throw new Denied();}
                        grant=attempt.callback(p[1]);
                    }catch(Denied denied){throw denied;}catch(Exception invalid){reply(s,false);continue;}
                }
                reply(s,grant!=null);
            }catch(Denied denied){throw denied;}catch(IOException invalid){if(cancelled)throw new IOException("Autorización cancelada.");continue;}finally{accepted=null;}
            if(grant!=null){listener.close();if(cancelled)throw new IOException("Autorización cancelada.");return ChatGptClient.exchange(attempt,grant,existing);}
        }
        throw new IOException("La autorización venció o fue cancelada.");
    }
    private static final class Denied extends IOException{Denied(){super("Autorización cancelada o no concedida.");}}
    @Override public void close(){cancelled=true;try{listener.close();}catch(IOException ignored){}Socket s=accepted;if(s!=null)try{s.close();}catch(IOException ignored){}}
}
