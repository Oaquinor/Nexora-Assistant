package com.ojunny.nexora;
import org.junit.Test;
import java.time.*;
import org.json.*;
import static org.junit.Assert.*;

public class DelegationPlanTest {
    final ZonedDateTime now=ZonedDateTime.parse("2026-12-29T11:00:00-04:00[America/Santo_Domingo]");
    DelegationPlan parse(String s)throws Exception{return DelegationPlan.parse(s,now);}
    void reject(String s){try{parse(s);fail("Accepted invalid plan");}catch(JSONException expected){}catch(Exception e){throw new AssertionError(e);}}
    @Test public void parsesCompoundTasksAndExactReminders()throws Exception{
        DelegationPlan p=parse("{\"kind\":\"tasks\",\"items\":[{\"title\":\"Llamar al cliente\",\"at\":null},{\"title\":\"Revisar contrato\",\"at\":\"2026-12-30T08:00:00-04:00\"}]}");
        assertEquals(2,p.items.size());assertEquals("Llamar al cliente",p.items.get(0).title());
        assertEquals(Instant.parse("2026-12-30T12:00:00Z").toEpochMilli(),p.items.get(1).due());assertTrue(p.reminders());assertTrue(p.current(now.toInstant().toEpochMilli()));assertFalse(p.current(p.items.get(1).due()));
    }
    @Test public void noExecutionForQuestionAndNoArbitraryAndroid()throws Exception{
        assertEquals("¿A qué hora?",parse("{\"kind\":\"question\",\"question\":\"¿A qué hora?\"}").question);
        assertEquals("calculator",parse("{\"kind\":\"android\",\"type\":\"calculator\",\"arg\":\"\"}").command.type());
        assertEquals("Revisar informe",parse("{\"kind\":\"android\",\"type\":\"draft_email\",\"arg\":\"Revisar informe\"}").command.arg());
        for(String type:new String[]{"send","dial","shell","intent","call","payment","accessibility"})reject("{\"kind\":\"android\",\"type\":\""+type+"\",\"arg\":\"x\"}");
        reject("{\"kind\":\"android\",\"type\":\"calculator\",\"arg\":\"foo\"}");
    }
    @Test public void rejectsUnsafeOrAmbiguousPlans(){
        for(String s:new String[]{"{}","{}{}","[]","```json {} ```","{\"kind\":\"tasks\",\"items\":[]}","{\"kind\":\"tasks\",\"items\":[{\"title\":\"x\"}]}","{\"kind\":\"tasks\",\"items\":[{\"title\":\"x\",\"at\":\"2026-12-30T08:00:00+01:00\"}]}","{\"kind\":\"tasks\",\"items\":[{\"title\":\"x\",\"at\":\"2026-12-29T10:00:00-04:00\"}]}","{\"kind\":\"tasks\",\"items\":[{\"title\":\"x\",\"at\":\"2028-12-30T08:00:00-04:00\"}]}","{\"kind\":\"tasks\",\"items\":[{\"title\":\"x\",\"at\":null},{\"title\":\"X\",\"at\":null}]}","{\"kind\":\"question\",\"question\":\"x\",\"execute\":true}"})reject(s);
    }
    @Test public void eventIsTimedAndRevalidatesBeforeNativeEditor()throws Exception{
        DelegationPlan p=parse("{\"kind\":\"calendar_event\",\"title\":\"Reunión QA\",\"start\":\"2026-12-30T08:00:00-04:00\",\"end\":\"2026-12-30T09:00:00-04:00\"}");
        assertEquals("Reunión QA",p.calendarEvent.title());assertEquals(3600000L,p.calendarEvent.end()-p.calendarEvent.start());
        assertTrue(p.current(now.toInstant().toEpochMilli()));assertFalse(p.current(p.calendarEvent.start()));
        reject("{\"kind\":\"calendar_event\",\"title\":\"x\",\"start\":\"2026-12-30T09:00:00-04:00\",\"end\":\"2026-12-30T08:00:00-04:00\"}");
        reject("{\"kind\":\"calendar_event\",\"title\":\"x\",\"start\":\"2026-12-30T09:00:00-04:00\",\"end\":\"2026-12-30T10:00:00-04:00\",\"invite\":\"x@example.com\"}");
    }
    @Test public void onlyExplicitRequestSentNoHistory()throws Exception{
        JSONArray payload=DelegationPlan.request("Organiza tres pendientes",now);
        assertEquals(1,payload.length());assertEquals("user",payload.getJSONObject(0).getString("role"));
        assertTrue(payload.getJSONObject(0).getString("content").contains("Organiza tres pendientes"));
        assertTrue(payload.getJSONObject(0).getString("content").contains("America/Santo_Domingo"));
    }
}
