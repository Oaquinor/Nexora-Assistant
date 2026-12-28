package com.ojunny.nexora;
import org.junit.Test;
import static org.junit.Assert.*;
public class ReplyPolicyTest {
    static final long START=100000L,NOW=START+60000L,END=START+3600000L;
    boolean check(String pkg,String id,String person,long msg,long last,boolean group,boolean incoming,boolean reply){
        return ReplyPolicy.shouldReply("com.whatsapp","chat1","sender1",START,END,last,NOW,pkg,id,person,msg,group,incoming,reply);
    }
    @Test public void correctConversationOnly(){
        assertTrue(check("com.whatsapp","chat1","sender1",NOW,0,false,true,true));
        assertFalse(check("com.whatsapp","chat2","sender1",NOW,0,false,true,true));
        assertFalse(check("com.whatsapp.w4b","chat1","sender1",NOW,0,false,true,true));
        assertFalse(check("com.whatsapp","chat1","sender2",NOW,0,false,true,true));
        assertFalse(check("com.whatsapp","chat1",null,NOW,0,false,true,true));
    }
    @Test public void unsafeAndStaleRejected(){
        assertFalse(check("com.whatsapp","chat1","sender1",NOW,0,true,true,true));
        assertFalse(check("com.whatsapp","chat1","sender1",NOW,0,false,false,true));
        assertFalse(check("com.whatsapp","chat1","sender1",NOW,0,false,true,false));
        assertFalse(check("com.whatsapp","chat1","sender1",START,0,false,true,true));
        assertFalse(check("com.whatsapp","chat1","sender1",NOW+6000,0,false,true,true));
        assertFalse(check("com.whatsapp","chat1","sender1",NOW,NOW-1000,false,true,true));
        assertFalse(ReplyPolicy.shouldReply("com.whatsapp","chat1","sender1",START,NOW,0,NOW,"com.whatsapp","chat1","sender1",NOW,false,true,true));
    }
    @Test public void sourceAllowlist(){
        assertTrue(ReplyPolicy.readableApp("com.google.android.gm"));
        assertFalse(ReplyPolicy.supportedApp("com.google.android.gm"));
        assertFalse(ReplyPolicy.readableApp("com.android.settings"));
        assertFalse(ReplyPolicy.eligible("com.whatsapp","", "sender1",false,true,true));
    }
    @Test public void deviceActions(){
        assertEquals("volume_up",LocalCommand.parse("Sube el volumen").type());
        assertEquals("torch_on",LocalCommand.parse("Enciende la linterna").type());
        assertEquals("inbox",LocalCommand.parse("Abre notificaciones").type());
        assertNull(LocalCommand.parse("borra todos mis datos"));
    }
    @Test public void notificationConsentRequiresExplicitAppSelection(){
        java.util.Set<String> chosen=java.util.Set.of("com.whatsapp");
        assertFalse(ReplyPolicy.consentedApp("com.whatsapp",true,java.util.Set.of()));
        assertTrue(ReplyPolicy.consentedApp("com.whatsapp",true,chosen));
        assertFalse(ReplyPolicy.consentedApp("com.whatsapp.w4b",true,chosen));
        assertFalse(ReplyPolicy.consentedApp("com.whatsapp",false,chosen));
        assertFalse(ReplyPolicy.consentedApp("unknown.app",true,java.util.Set.of("unknown.app")));
    }
    @Test public void meetingCommandOnlyOpensTheSetupForExactRequest(){
        assertEquals("meeting",LocalCommand.parse("Estoy en una reunión.").type());
        assertEquals("meeting",LocalCommand.parse("modo reunión").type());
        assertNull(LocalCommand.parse("no quiero el modo reunión"));
        assertNull(LocalCommand.parse("envía un mensaje a todos porque estoy en una reunión"));
    }
    @Test public void meetingAlwaysIdentifiesTheAssistant(){
        String response=ReplyPolicy.meetingTemplate("Está en una reunión.");
        assertTrue(ReplyPolicy.identifiedMeetingTemplate(response));
        assertTrue(response.startsWith(ReplyPolicy.MEETING_PREFIX));
        assertFalse(ReplyPolicy.identifiedMeetingTemplate("Soy Oliver"));
        assertFalse(ReplyPolicy.identifiedMeetingTemplate(ReplyPolicy.MEETING_PREFIX));
        assertThrows(IllegalArgumentException.class,()->ReplyPolicy.meetingTemplate(" "));
        assertThrows(IllegalArgumentException.class,()->ReplyPolicy.meetingTemplate("x".repeat(500)));
    }
}
