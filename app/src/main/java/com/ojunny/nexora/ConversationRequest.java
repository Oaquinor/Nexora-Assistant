package com.ojunny.nexora;

import java.net.HttpURLConnection;
import java.io.IOException;

/** Cancellation belongs to this request, not an account or the entire assistant. */
final class ConversationRequest {
    private volatile boolean cancelled;
    private HttpURLConnection connection;
    synchronized void attach(HttpURLConnection c)throws IOException{if(cancelled){c.disconnect();throw new IOException("Solicitud cancelada.");}connection=c;}
    synchronized void release(HttpURLConnection c){if(connection==c)connection=null;}
    void check()throws IOException{if(cancelled)throw new IOException("Solicitud cancelada.");}
    synchronized void cancel(){cancelled=true;HttpURLConnection c=connection;connection=null;if(c!=null)new Thread(c::disconnect,"nexora-cancel").start();}
    boolean active(){return !cancelled;}
}
