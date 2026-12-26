package com.ojunny.nexora;
import org.junit.Test;
import static org.junit.Assert.*;
public class ReminderPolicyTest {
    @Test public void permitsFutureOnlyWithinOneYear(){
        long now=123456L;
        assertFalse(ReminderPolicy.validSchedule(now,now));
        assertTrue(ReminderPolicy.validSchedule(now+1,now));
        assertFalse(ReminderPolicy.validSchedule(now+ReminderPolicy.MAX_LEAD+1,now));
    }
    @Test public void rejectsStaleCanceledOrEarlyAlarms(){
        assertEquals("ignore",ReminderPolicy.dueState(100,101,500,true,true));
        assertEquals("ignore",ReminderPolicy.dueState(100,100,99,true,true));
        assertEquals("ignore",ReminderPolicy.dueState(100,100,500,false,true));
        assertEquals("ignore",ReminderPolicy.dueState(0,100,500,true,true));
    }
    @Test public void duePermissionAndExpiration(){
        assertEquals("notify",ReminderPolicy.dueState(100,100,100,true,true));
        assertEquals("blocked",ReminderPolicy.dueState(100,100,100,true,false));
        assertEquals("expired",ReminderPolicy.dueState(100,100,100+ReminderPolicy.MAX_LATENESS+1,true,true));
    }
}
