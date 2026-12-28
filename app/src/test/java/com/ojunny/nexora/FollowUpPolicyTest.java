package com.ojunny.nexora;

import org.junit.Test;
import static org.junit.Assert.*;
import java.time.*;

public class FollowUpPolicyTest {
    static final ZoneId Z=ZoneId.of("America/Santo_Domingo");
    static long at(int hour,int minute){return ZonedDateTime.of(2026,12,28,hour,minute,0,0,Z).toInstant().toEpochMilli();}
    @Test public void boundedProductionAndSeparateQa(){
        assertTrue(FollowUpPolicy.validPlan(0,0,false));
        assertTrue(FollowUpPolicy.validPlan(15,2,false));
        assertTrue(FollowUpPolicy.validPlan(60,3,false));
        assertFalse(FollowUpPolicy.validPlan(1,2,false));
        assertTrue(FollowUpPolicy.validPlan(1,2,true));
        assertFalse(FollowUpPolicy.validPlan(15,4,true));
        assertFalse(FollowUpPolicy.validPlan(0,3,true));
        assertFalse(FollowUpPolicy.validPlan(5,2,true));
    }
    @Test public void silenceCrossesMidnightAndDoesNotConsumeBudget(){
        assertFalse(FollowUpPolicy.quietAt(at(21,59),true,1320,420,Z));
        assertTrue(FollowUpPolicy.quietAt(at(22,0),true,1320,420,Z));
        assertTrue(FollowUpPolicy.quietAt(at(6,59),true,1320,420,Z));
        assertFalse(FollowUpPolicy.quietAt(at(7,0),true,1320,420,Z));
        assertEquals(at(7,0),FollowUpPolicy.nextAllowed(at(6,15),true,1320,420,Z));
        assertEquals(at(7,0)+24*60*60000L,FollowUpPolicy.nextAllowed(at(23,0),true,1320,420,Z));
        assertEquals(at(23,0),FollowUpPolicy.nextAllowed(at(23,0),false,1320,420,Z));
        assertEquals(at(16,0),FollowUpPolicy.nextAllowed(at(13,0),true,720,960,Z));
    }
    @Test public void nextFromActualDeliveryAndNoAutomaticExtraRepeats(){
        assertEquals(at(10,15),FollowUpPolicy.nextAfterDelivery(at(10,0),15,true,1320,420,Z));
        assertEquals(at(7,0)+24*60*60000L,FollowUpPolicy.nextAfterDelivery(at(21,50),15,true,1320,420,Z));
        assertEquals(2,FollowUpPolicy.remainingAfter("first",2));
        assertEquals(1,FollowUpPolicy.remainingAfter("repeat",2));
        assertEquals(0,FollowUpPolicy.remainingAfter("snooze_repeat",1));
        assertEquals(0,FollowUpPolicy.remainingAfter("repeat",0));
    }
    @Test public void staleDuplicateOrCanceledTokensRejected(){
        String a="b55bf966-5fae-461a-8d9d-5bcd26523590",b="303ea1ba-673e-4bd3-bdef-630380da65c1";
        assertTrue(FollowUpPolicy.validAlarm(100,100,a,a));
        assertFalse(FollowUpPolicy.validAlarm(100,100,a,b));
        assertFalse(FollowUpPolicy.validAlarm(0,100,a,a));
        assertFalse(FollowUpPolicy.validAlarm(100,101,a,a));
        assertFalse(FollowUpPolicy.validAlarm(100,100,"",""));
        assertTrue(FollowUpPolicy.validAction(a,a,100,200,true));
        assertFalse(FollowUpPolicy.validAction(a,b,100,200,true));
        assertFalse(FollowUpPolicy.validAction(a,a,100,200,false));
        assertFalse(FollowUpPolicy.validAction(a,a,100,100+ReminderPolicy.MAX_LATENESS+1,true));
        assertFalse(FollowUpPolicy.validAction(a,a,100,99,true));
        assertFalse(FollowUpPolicy.validAction("",a,100,200,true));
    }
}
