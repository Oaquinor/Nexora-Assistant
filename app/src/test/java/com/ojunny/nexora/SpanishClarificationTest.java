package com.ojunny.nexora;
import org.junit.Test;
import java.time.*;
import static org.junit.Assert.*;

public class SpanishClarificationTest {
    private static final ZonedDateTime NOW=ZonedDateTime.of(2027,1,2,14,30,0,0,ZoneId.of("America/Santo_Domingo"));
    private static long due(int day,int hour,int minute){return ZonedDateTime.of(2027,1,day,hour,minute,0,0,NOW.getZone()).toInstant().toEpochMilli();}
    @Test public void oliverMeetingPhraseAndSafeForms(){
        assertEquals(SpanishClarification.Meeting.OPEN,SpanishClarification.meeting("Mira, estoy en una reunión, contéstame un mensaje"));
        assertEquals("meeting",LocalCommand.parse("Mira estoy en una reunion contestame un mensaje").type());
        assertEquals(SpanishClarification.Meeting.OPEN,SpanishClarification.meeting("Modo reunión"));
        assertEquals(SpanishClarification.Meeting.BLOCK,SpanishClarification.meeting("¿Puedo activar modo reunión?"));
        assertEquals(SpanishClarification.Meeting.BLOCK,SpanishClarification.meeting("No estoy en una reunion"));
        assertEquals(SpanishClarification.Meeting.BLOCK,SpanishClarification.meeting("Estoy en una reunión, no contestes"));
        assertEquals(SpanishClarification.Meeting.CLARIFY,SpanishClarification.meeting("Estoy en una reunión, hazlo todo"));
        assertEquals(SpanishClarification.Meeting.NONE,SpanishClarification.meeting("Tenemos reunión mañana"));
        assertNull(LocalCommand.parse("No estoy en una reunion"));
    }
    @Test public void retainTitleAndTomorrowAcrossClarificationThenReviewExactDeadline(){
        SpanishClarification.Draft first=SpanishClarification.start("Recuérdame mañana revisar el correo",NOW);
        assertEquals("revisar el correo",first.title());assertEquals(NOW.toLocalDate().plusDays(1),first.day());assertFalse(first.ready());assertTrue(first.questionText().contains("¿A qué hora"));
        SpanishClarification.Draft ambiguous=SpanishClarification.answer(first,"a las 8",NOW);assertFalse(ambiguous.ready());assertEquals(first.title(),ambiguous.title());assertEquals(first.day(),ambiguous.day());
        SpanishClarification.Draft resolved=SpanishClarification.answer(ambiguous,"8 a.m.",NOW);
        assertTrue(resolved.ready());assertEquals(due(3,8,0),resolved.due());
        assertEquals("revisar el correo",resolved.title());
        SpanishClarification.Draft moved=SpanishClarification.answer(first,"pasado mañana",NOW);
        assertFalse(moved.ready());assertEquals(NOW.toLocalDate().plusDays(2),moved.day());assertEquals(due(4,8,0),SpanishClarification.answer(moved,"ocho de la mañana",NOW).due());
        assertFalse(ReminderPolicy.validSchedule(resolved.due(),resolved.due())); // confirmation after deadline must not create
        assertEquals("3 tareas",SpanishClarification.start("recuérdame mañana 3 tareas",NOW).title());
    }
    @Test public void explicitDatesRelativeDurationAndMissingDate(){
        assertEquals(due(4,18,30),SpanishClarification.start("recuerdame revisar correo el 4/1/2027 a las 18:30",NOW).due());
        assertEquals(due(3,20,0),SpanishClarification.start("recuérdame mañana a las 8 de la noche revisar correo",NOW).due());
        assertEquals(due(3,0,0),SpanishClarification.start("recuérdame mañana a las 12 de la noche revisar correo",NOW).due());
        assertEquals(due(3,12,0),SpanishClarification.start("recuérdame mañana a las 12 de la tarde revisar correo",NOW).due());
        assertFalse(SpanishClarification.start("recuérdame mañana a las 12 de la mañana revisar correo",NOW).ready());
        assertEquals(NOW.plusMinutes(15).toInstant().toEpochMilli(),SpanishClarification.start("recuérdame en 15 minutos revisar correo",NOW).due());
        SpanishClarification.Draft timeOnly=SpanishClarification.start("recuerdame revisar correo a las 08:30",NOW);assertFalse(timeOnly.ready());assertEquals(LocalTime.of(8,30),timeOnly.clock());
        assertEquals(due(3,8,30),SpanishClarification.answer(timeOnly,"mañana",NOW).due());
        SpanishClarification.Draft noTitle=SpanishClarification.start("recuérdame",NOW);assertTrue(noTitle.questionText().contains("Qué quieres"));
        assertEquals("Revisar correo",SpanishClarification.answer(noTitle,"Revisar correo",NOW).title());
    }
    @Test public void rejectsPastAndInvalidAmbiguousDatesAndNoCommandFallback(){
        SpanishClarification.Draft first=SpanishClarification.start("recuérdame revisar correo",NOW);
        assertFalse(SpanishClarification.answer(first,"hoy a las 08:30",NOW).ready());
        assertFalse(SpanishClarification.answer(first,"31/02/2027 a las 18:30",NOW).ready());
        assertFalse(SpanishClarification.answer(first,"mañana a las 25:00",NOW).ready());
        assertFalse(SpanishClarification.answer(first,"abre calculadora",NOW).ready());
        assertFalse(SpanishClarification.answer(first,"mañana a las 8:00",NOW).ready());
        assertFalse(SpanishClarification.answer(first,"no programes nada",NOW).ready());
        assertTrue(SpanishClarification.cancellation("no lo hagas"));
        assertTrue(SpanishClarification.reminderRequest("¿Puedes recordarme revisar correo?"));
        assertTrue(SpanishClarification.blockedReminder("¿Puedes recordarme revisar correo?"));
        assertTrue(SpanishClarification.blockedReminder("No me recuerdes revisar correo"));assertTrue(SpanishClarification.reminderRequest("No quiero que me pongas un recordatorio"));
    }
}
