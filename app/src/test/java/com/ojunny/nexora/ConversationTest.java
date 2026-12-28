package com.ojunny.nexora;

import org.json.*;
import org.junit.Test;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import static org.junit.Assert.*;

public class ConversationTest {
    @Test public void onlyCompletedAiTurnsAndCurrentInputLeaveDevice()throws Exception{
        Conversation c=new Conversation();
        c.add("local","PRIVATE local task");c.add("result","PRIVATE result");
        c.add("user","First question");c.add("pending","waiting");c.settle("assistant","First reply");c.add("status","model label");
        c.add("user","PRIVATE unsuccessful request");c.add("pending","waiting");c.settle("error","failure");
        c.add("local","PRIVATE reminder");c.add("action","private preview");c.add("pending","waiting");c.settle("cancelled","cancelled");
        JSONArray sent=c.context("New question");assertEquals(3,sent.length());assertEquals("First question",sent.getJSONObject(0).getString("content"));assertEquals("First reply",sent.getJSONObject(1).getString("content"));assertEquals("New question",sent.getJSONObject(2).getString("content"));assertFalse(sent.toString().contains("PRIVATE"));
    }
    @Test public void restartRecoversInterruptedTurnWithoutExecutingAndRetryOnlyAi()throws Exception{
        Conversation c=new Conversation();c.add("user","question");c.add("pending","working");
        Conversation restored=Conversation.decode(c.encode());restored.recover();assertEquals("question",restored.retryText());assertEquals("cancelled",restored.entries.get(restored.entries.size()-1).role());assertEquals(1,restored.context("other").length());
        c.clear();c.add("local","local request");c.add("action","plan");c.add("pending","working");c.recover();assertEquals("",c.retryText());
    }
    @Test public void scopedVaultKeysDoNotContainIdentityAndDoNotCollide()throws Exception{
        String local=ConversationVault.scope("local","device"),first=ConversationVault.scope("chatgpt","account-one"),second=ConversationVault.scope("chatgpt","account-two");
        assertNotEquals(first,second);assertNotEquals(local,first);assertNotEquals(first,ConversationVault.scope("openclaw","account-one"));assertFalse(first.contains("account-one"));assertEquals(first,ConversationVault.scope("chatgpt","account-one"));
    }
    @Test public void contextLimitsManagedBridgeAndHistoryBounded()throws Exception{
        Conversation c=new Conversation();for(int i=0;i<100;i++){c.add("user","u"+i);c.add("assistant","a"+i);}
        assertTrue(c.entries.size()<=Conversation.MAX_ROWS);assertEquals(21,c.context("current").length());
        c.add("user","long question");c.add("assistant","x".repeat(8001));
        assertEquals(1,c.context("current").length());
        for(int i=0;i<100;i++)c.add("local","x".repeat(Conversation.MAX_TEXT));
        int count=0;for(Conversation.Entry e:c.entries)count+=e.text().length();assertTrue(count<=Conversation.MAX_TRANSCRIPT_CHARS);
    }
    @Test public void explicitReminderOnlyNoGuessing(){
        assertEquals("Revisar correo",ConversationAction.reminder("recuérdame en 15 minutos Revisar correo").title());
        assertEquals(120,ConversationAction.reminder("recuérdame Revisar correo en 2 horas").minutes());
        assertNull(ConversationAction.reminder("¿Qué significa recuérdame en 15 minutos?"));
        assertNull(ConversationAction.reminder("recuérdame mañana"));assertNull(ConversationAction.reminder("recuérdame en 0 minutos revisar"));assertNull(ConversationAction.reminder("recuérdame en 9999 horas revisar"));
        assertEquals("Revisar",ConversationAction.taskTitle("anota tarea Revisar"));
    }
    @Test public void realTransportControlDisconnectsAndRejectsReuse()throws Exception{
        ConversationRequest control=new ConversationRequest();java.util.concurrent.CountDownLatch closed=new java.util.concurrent.CountDownLatch(1);
        HttpURLConnection fake=new HttpURLConnection(new URL("http://127.0.0.1")){public void disconnect(){closed.countDown();}public boolean usingProxy(){return false;}public void connect(){}};
        control.attach(fake);control.cancel();assertTrue(closed.await(2,java.util.concurrent.TimeUnit.SECONDS));assertFalse(control.active());assertThrows(IOException.class,control::check);
        assertThrows(IOException.class,()->control.attach(fake));
    }
    @Test public void streamingPartialCallbackButOnlyCompletedStreamReturnsText()throws Exception{
        String delta="data: {\"type\":\"response.output_text.delta\",\"delta\":\"Partial\"}\n\n";
        ArrayList<String> updates=new ArrayList<>();ConversationRequest control=new ConversationRequest();
        assertThrows(IOException.class,()->ChatGptProtocol.stream(new BufferedReader(new StringReader(delta)),control,updates::add));assertEquals("Partial",updates.get(0));
        ConversationRequest cancelled=new ConversationRequest();cancelled.cancel();assertThrows(IOException.class,()->ChatGptProtocol.stream(new BufferedReader(new StringReader(delta+"data: {\"type\":\"response.completed\"}\n\n")),cancelled,updates::add));
        assertEquals("Partial",ChatGptProtocol.stream(new BufferedReader(new StringReader(delta+"data: {\"type\":\"response.completed\"}\n\n")),new ConversationRequest(),updates::add));
    }
}
