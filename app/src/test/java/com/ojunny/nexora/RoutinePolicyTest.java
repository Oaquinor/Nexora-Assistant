package com.ojunny.nexora;
import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class RoutinePolicyTest {
    private static final RoutinePolicy.Step MEDIA=new RoutinePolicy.Step("volume","50"), TASK=new RoutinePolicy.Step("task","Revisar pendientes"), OPEN=new RoutinePolicy.Step("open","wifi");
    @Test public void safePlanIsImmutableAndExternalAppIsLast(){
        assertEquals(3,RoutinePolicy.plan(List.of(MEDIA,TASK,OPEN)).size());
        assertThrows(IllegalArgumentException.class,()->RoutinePolicy.plan(List.of(OPEN,TASK)));
        assertThrows(IllegalArgumentException.class,()->RoutinePolicy.plan(List.of()));
        assertThrows(IllegalArgumentException.class,()->RoutinePolicy.plan(List.of(TASK,TASK,TASK,TASK,TASK,TASK)));
    }
    @Test public void rejectsUnknownOrOutOfRangeActions(){
        assertThrows(IllegalArgumentException.class,()->new RoutinePolicy.Step("send","hola"));
        assertThrows(IllegalArgumentException.class,()->new RoutinePolicy.Step("volume","101"));
        assertThrows(IllegalArgumentException.class,()->new RoutinePolicy.Step("open","custom-intent"));
        assertThrows(IllegalArgumentException.class,()->new RoutinePolicy.Step("task"," "));
        assertThrows(IllegalArgumentException.class,()->RoutinePolicy.name(" "));
    }
    @Test public void noDuplicateReplayOrExecutionAfterStop(){
        RoutinePolicy.Run r=new RoutinePolicy.Run(List.of(MEDIA,TASK,OPEN));
        assertTrue(r.begin(0));assertFalse(r.begin(0));r.finish(true);
        assertEquals(1,r.completed());assertFalse(r.begin(0));assertTrue(r.begin(1));r.finish(true);
        r.stop();assertFalse(r.begin(2));assertTrue(r.stopped());assertEquals(2,r.completed());
    }
    @Test public void failureStopsWithoutCountingOrRetry(){
        RoutinePolicy.Run r=new RoutinePolicy.Run(List.of(TASK,OPEN));
        assertTrue(r.begin(0));r.finish(false);assertTrue(r.failed());assertEquals(0,r.completed());assertFalse(r.begin(0));
    }
    @Test public void completionIsTerminal(){
        RoutinePolicy.Run r=new RoutinePolicy.Run(List.of(TASK));assertTrue(r.begin(0));r.finish(true);assertFalse(r.active());assertFalse(r.begin(1));assertEquals(1,r.completed());
    }
}
