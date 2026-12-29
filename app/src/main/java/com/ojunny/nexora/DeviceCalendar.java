package com.ojunny.nexora;

import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract;
import java.time.*;
import java.util.*;

/** Local Calendar Provider connector. No account secrets, contacts, remote API,
 * persistence of calendar contents, or AI context. Calendar queries run off UI.
 */
final class DeviceCalendar {
    record Calendar(long id,String name,String account,String accountType){}
    record Event(long id,String title,long start,long end,boolean allDay){}
    record Agenda(List<Event> events,boolean truncated){}
    static boolean allowed(Context context){return context.checkSelfPermission(Manifest.permission.READ_CALENDAR)==PackageManager.PERMISSION_GRANTED;}
    private static void require(Context c){if(!allowed(c))throw new SecurityException("Permiso de calendario no concedido.");}
    static List<Calendar> calendars(Context c){
        require(c);
        ArrayList<Calendar> list=new ArrayList<>();
        String[] fields={CalendarContract.Calendars._ID,CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,CalendarContract.Calendars.ACCOUNT_NAME,CalendarContract.Calendars.ACCOUNT_TYPE};
        try(Cursor rows=c.getContentResolver().query(CalendarContract.Calendars.CONTENT_URI,fields,CalendarContract.Calendars.VISIBLE+"=?",new String[]{"1"},CalendarContract.Calendars.CALENDAR_DISPLAY_NAME+" ASC")){
            if(rows==null)throw new IllegalStateException("No se pudo consultar Calendar Provider.");
            while(rows.moveToNext()&&list.size()<100)list.add(new Calendar(rows.getLong(0),value(rows.getString(1),"Calendario"),value(rows.getString(2),""),value(rows.getString(3),"")));
        }
        require(c);return Collections.unmodifiableList(new ArrayList<>(list));
    }
    static Agenda upcoming(Context c,Calendar selected,ZonedDateTime now,boolean todayOnly){
        require(c);if(selected==null||!calendars(c).contains(selected))throw new SecurityException("El calendario ya no está disponible. Selecciónalo otra vez.");
        long from=now.toInstant().toEpochMilli(),to=(todayOnly?now.toLocalDate().plusDays(1).atStartOfDay(now.getZone()):now.plusDays(7)).toInstant().toEpochMilli();
        Uri.Builder builder=CalendarContract.Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(builder,from);ContentUris.appendId(builder,to);
        String[] fields={CalendarContract.Instances.EVENT_ID,CalendarContract.Instances.TITLE,CalendarContract.Instances.BEGIN,CalendarContract.Instances.END,CalendarContract.Instances.ALL_DAY};
        String selection=CalendarContract.Instances.CALENDAR_ID+"=? AND ("+CalendarContract.Instances.STATUS+" IS NULL OR "+CalendarContract.Instances.STATUS+"<>?)";
        ArrayList<Event> events=new ArrayList<>();boolean truncated=false;
        try(Cursor rows=c.getContentResolver().query(builder.build(),fields,selection,new String[]{Long.toString(selected.id()),Integer.toString(CalendarContract.Events.STATUS_CANCELED)},CalendarContract.Instances.BEGIN+" ASC")){
            if(rows==null)throw new IllegalStateException("No se pudo consultar la agenda.");
            while(rows.moveToNext()){
                if(events.size()==100){truncated=true;break;}
                long start=rows.getLong(2),end=rows.getLong(3);
                if(end<=from||start>=to||end<start)continue;
                events.add(new Event(rows.getLong(0),value(rows.getString(1),"Evento sin título"),start,end,rows.getInt(4)!=0));
            }
        }
        require(c);return new Agenda(Collections.unmodifiableList(new ArrayList<>(events)),truncated);
    }
    private static String value(String s,String fallback){
        if(s==null||s.trim().isEmpty())return fallback;
        // Display local data only. Limit per row and strip directional override/control characters.
        return s.codePoints().filter(cp->!Character.isISOControl(cp)&&Character.getType(cp)!=Character.FORMAT).limit(160).collect(StringBuilder::new,StringBuilder::appendCodePoint,StringBuilder::append).toString();
    }
    static Intent eventEditor(String title,long start,long end){
        return new Intent(Intent.ACTION_INSERT,CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE,title)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME,start)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME,end)
            .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY,false);
    }
    static Intent viewEvent(Event event){
        return new Intent(Intent.ACTION_VIEW,ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI,event.id()))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME,event.start())
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME,event.end());
    }
}
