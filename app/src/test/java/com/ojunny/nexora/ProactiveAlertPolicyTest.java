package com.ojunny.nexora;
import org.junit.Test;
import static org.junit.Assert.*;
public class ProactiveAlertPolicyTest {
    private static final long NOW=100000000L;
    @Test public void optInFreshnessAndDuplicate(){
        assertFalse(ProactiveAlertPolicy.fresh(NOW-1,NOW,NOW));
        assertTrue(ProactiveAlertPolicy.fresh(NOW,NOW-1,NOW));
        assertFalse(ProactiveAlertPolicy.fresh(NOW-ProactiveAlertPolicy.FRESH-1,1,NOW));
        assertFalse(ProactiveAlertPolicy.fresh(NOW+5001,NOW-1,NOW));
        ProactiveAlertPolicy.Quota q=new ProactiveAlertPolicy.Quota(0,0,0);
        assertNull(ProactiveAlertPolicy.reserve(q,NOW,false,false));
        assertNull(ProactiveAlertPolicy.reserve(q,NOW,true,true));
    }
    @Test public void boundedRollingWindowAndClockRollback(){
        ProactiveAlertPolicy.Quota q=ProactiveAlertPolicy.reserve(new ProactiveAlertPolicy.Quota(0,0,0),NOW,true,false);
        assertEquals(1,q.count());assertNull(ProactiveAlertPolicy.reserve(q,NOW+1,true,false));
        q=ProactiveAlertPolicy.reserve(q,NOW+ProactiveAlertPolicy.GAP,true,false);
        q=ProactiveAlertPolicy.reserve(q,NOW+2*ProactiveAlertPolicy.GAP,true,false);
        assertEquals(3,q.count());assertNull(ProactiveAlertPolicy.reserve(q,NOW+3*ProactiveAlertPolicy.GAP,true,false));
        assertNull(ProactiveAlertPolicy.reserve(q,NOW-1,true,false));
        assertEquals(1,ProactiveAlertPolicy.reserve(q,NOW+ProactiveAlertPolicy.WINDOW,true,false).count());
    }
}
