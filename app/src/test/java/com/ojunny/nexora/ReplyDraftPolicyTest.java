package com.ojunny.nexora;

import org.junit.Test;
import static org.junit.Assert.*;

public class ReplyDraftPolicyTest {
    private static final long NOW=1_000_000L;
    private static ReplyDraftPolicy.Snapshot s(String key,String pkg,String title,String text,String thread,String sender,long at,boolean group,boolean incoming,boolean reply,boolean plain){
        return new ReplyDraftPolicy.Snapshot(key,pkg,title,text,thread,sender,at,group,incoming,reply,plain);
    }
    private static ReplyDraftPolicy.Snapshot valid(){return s("notification-a","com.whatsapp","Contacto QA","¿A qué hora llegas?","chat-a","sender-a",NOW-1,false,true,true,true);}
    @Test public void recentIndividualTextOnly(){
        assertTrue(ReplyDraftPolicy.eligible(valid(),NOW));
        assertTrue(ReplyDraftPolicy.eligible(s("key","com.whatsapp.w4b","B","Hola","chat","sender",NOW,false,true,true,true),NOW));
        assertFalse(ReplyDraftPolicy.eligible(s("key","org.telegram.messenger","B","Hola","chat","sender",NOW,false,true,true,true),NOW));
        assertFalse(ReplyDraftPolicy.eligible(s("key","com.whatsapp","B","Hola","chat","sender",NOW,true,true,true,true),NOW));
        assertFalse(ReplyDraftPolicy.eligible(s("key","com.whatsapp","B","Hola","chat","sender",NOW,false,false,true,true),NOW));
        assertFalse(ReplyDraftPolicy.eligible(s("key","com.whatsapp","B","Hola","chat","sender",NOW,false,true,false,true),NOW));
        assertFalse(ReplyDraftPolicy.eligible(s("key","com.whatsapp","B","Hola","chat","sender",NOW,false,true,true,false),NOW));
        assertFalse(ReplyDraftPolicy.eligible(s("key","com.whatsapp","B","Hola",null,"sender",NOW,false,true,true,true),NOW));
        assertFalse(ReplyDraftPolicy.eligible(s("key","com.whatsapp","B","Hola","chat","",NOW,false,true,true,true),NOW));
        assertFalse(ReplyDraftPolicy.eligible(s("key","com.whatsapp","B","Hola","chat","sender",NOW-ReplyPolicy.MAX_AGE-1,false,true,true,true),NOW));
        assertFalse(ReplyDraftPolicy.eligible(s("key","com.whatsapp","B","Hola","chat","sender",NOW+5001,false,true,true,true),NOW));
    }
    @Test public void changedMessageOrDestinationMustNotGenerateOrSend(){
        ReplyDraftPolicy.Snapshot a=valid();
        assertTrue(ReplyDraftPolicy.matches(a,a,NOW));
        assertFalse(ReplyDraftPolicy.matches(a,null,NOW));
        assertFalse(ReplyDraftPolicy.matches(a,a,NOW+ReplyPolicy.MAX_AGE));
        assertFalse(ReplyDraftPolicy.matches(a,s(a.key(),a.pkg(),a.title(),"Otro texto",a.shortcut(),a.sender(),a.time(),false,true,true,true),NOW));
        assertFalse(ReplyDraftPolicy.matches(a,s(a.key(),a.pkg(),a.title(),a.text(),"chat-b",a.sender(),a.time(),false,true,true,true),NOW));
        assertFalse(ReplyDraftPolicy.matches(a,s(a.key(),a.pkg(),a.title(),a.text(),a.shortcut(),"sender-b",a.time(),false,true,true,true),NOW));
        assertFalse(ReplyDraftPolicy.matches(a,s(a.key(),"com.whatsapp.w4b",a.title(),a.text(),a.shortcut(),a.sender(),a.time(),false,true,true,true),NOW));
        assertFalse(ReplyDraftPolicy.matches(a,s("other",a.pkg(),a.title(),a.text(),a.shortcut(),a.sender(),a.time(),false,true,true,true),NOW));
        assertFalse(ReplyDraftPolicy.matches(a,s(a.key(),a.pkg(),a.title(),a.text(),a.shortcut(),a.sender(),a.time()+1,false,true,true,true),NOW));
    }
    @Test public void sameCredentialIdentityIsRequired(){
        assertTrue(ReplyDraftPolicy.sameSession("encrypted-token-hash-a","encrypted-token-hash-a"));
        assertFalse(ReplyDraftPolicy.sameSession("encrypted-token-hash-a","encrypted-token-hash-b"));
        assertFalse(ReplyDraftPolicy.sameSession("encrypted-token-hash-a",""));
        assertFalse(ReplyDraftPolicy.sameSession("",""));
        assertFalse(ReplyDraftPolicy.sameSession(null,"example"));
    }
    @Test public void requestContainsOnlyReviewedTextModelAndOptionalInputs(){
        ReplyDraftPolicy.Request r=new ReplyDraftPolicy.Request("auto"," Hola ","Formal","Solo di la hora.");
        assertEquals(" Hola ",r.message());assertEquals("Formal",r.style());assertEquals("Solo di la hora.",r.context());
        assertEquals("openclaw/advanced",new ReplyDraftPolicy.Request("openclaw/advanced","Hola","","").model());
        assertThrows(IllegalArgumentException.class,()->new ReplyDraftPolicy.Request("other/admin","Hola","",""));
        assertThrows(IllegalArgumentException.class,()->new ReplyDraftPolicy.Request("auto"," ","",""));
        assertThrows(IllegalArgumentException.class,()->new ReplyDraftPolicy.Request("auto","x".repeat(1201),"",""));
        assertThrows(IllegalArgumentException.class,()->new ReplyDraftPolicy.Request("auto","Hola","x".repeat(201),""));
        assertThrows(IllegalArgumentException.class,()->new ReplyDraftPolicy.Request("auto","Hola","","x".repeat(1001)));
    }
    @Test public void resultNeverInventsReplyOrAcceptsInvalidLength(){
        assertEquals("Hola",new ReplyDraftPolicy.Result(" Hola ","Equilibrado",false).draft());
        assertNull(new ReplyDraftPolicy.Result(null,"Equilibrado",true).draft());
        assertThrows(IllegalArgumentException.class,()->new ReplyDraftPolicy.Result(null,"Agente",false));
        assertThrows(IllegalArgumentException.class,()->new ReplyDraftPolicy.Result("Texto","Agente",true));
        assertEquals(501,new ReplyDraftPolicy.Result("x".repeat(501),"Agente",false).draft().length());
        assertThrows(IllegalArgumentException.class,()->new ReplyDraftPolicy.Result("x".repeat(1201),"Agente",false));
        assertThrows(IllegalArgumentException.class,()->ReplyDraftPolicy.approvedText("x".repeat(501)));
        assertThrows(IllegalArgumentException.class,()->ReplyDraftPolicy.approvedText(" "));
        assertEquals("Agente autorizado",new ReplyDraftPolicy.Result("Hola","bad\nlabel",false).selected());
    }
}
