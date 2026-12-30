package com.ojunny.nexora.qa;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.ContentUris;
import android.Manifest;
import android.net.Uri;
import android.provider.CalendarContract;
import android.os.SystemClock;
import android.widget.TextView;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import java.lang.reflect.*;
import java.io.*;
import java.time.ZonedDateTime;
import org.json.*;

/** Separate debug-signed instrumentation APK. No fixture path is present in
 * production code. The provider response is explicitly synthetic; UI actions,
 * storage, permissions and alarms belong to the exact target build.
 */
public final class DelegationInstrumentation extends Instrumentation {
    Activity activity;
    Class<?> planClass;boolean managedSessionQa;
    @Override public void onCreate(Bundle args){super.onCreate(args);managedSessionQa=args!=null&&"true".equals(args.getString("managedSessionQa"));start();}
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private void step(Runnable runnable){runOnMainSync(runnable);SystemClock.sleep(250);}
    private void progress(String stage){android.util.Log.i("NexoraDelegationQA",stage);Bundle b=new Bundle();b.putString("stream",stage+"\n");sendStatus(0,b);}
    private Button find(View v,String label){
        if(v instanceof Button b&&label.contentEquals(b.getText()))return b;
        if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++){Button hit=find(g.getChildAt(i),label);if(hit!=null)return hit;}
        return null;
    }
    private void click(String label){step(()->{
        Button b=find(activity.getWindow().getDecorView(),label);check(b!=null&&b.isEnabled(),"Missing/disabled control: "+label);check(b.performClick(),"Click not accepted");
    });}
    private JSONArray tasks()throws Exception{
        return new JSONArray(getTargetContext().getSharedPreferences("personal_tasks",Context.MODE_PRIVATE).getString("tasks","[]"));
    }
    private void present(String raw) throws Exception{
        Method parse=planClass.getDeclaredMethod("parse",String.class,ZonedDateTime.class);parse.setAccessible(true);
        Object proposal=parse.invoke(null,raw,ZonedDateTime.now());
        Field mode=activity.getClass().getDeclaredField("delegationMode");mode.setAccessible(true);
        Method present=activity.getClass().getDeclaredMethod("presentDelegation",planClass,String.class);present.setAccessible(true);
        step(()->{try{mode.setBoolean(activity,true);present.invoke(activity,proposal,"Encargo ficticio de control QA");}catch(Exception e){throw new AssertionError(e);}});
    }
    private void assertAlarmManager()throws Exception{
        // Instrumentation can finish by terminating its process. Verify the real
        // system registration while the reviewed plan is still live.
        try(InputStream in=new android.os.ParcelFileDescriptor.AutoCloseInputStream(getUiAutomation().executeShellCommand("dumpsys alarm"));
            ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] b=new byte[8192];int n;while((n=in.read(b))>=0){if(out.size()+n>4*1024*1024)throw new AssertionError("Alarm dump exceeded bound");out.write(b,0,n);}
            String all=out.toString("UTF-8"),action="com.ojunny.nexora.TASK_REMINDER",pkg=getTargetContext().getPackageName();
            int at=all.indexOf(action);while(at>=0){if(all.substring(Math.max(0,at-700),Math.min(all.length(),at+700)).contains(pkg))return;at=all.indexOf(action,at+action.length());}
            throw new AssertionError("Android AlarmManager has no matching scheduled task");
        }
    }
    private void screenshot(String name)throws Exception{
        Bitmap image=getUiAutomation().takeScreenshot();check(image!=null,"Screenshot unavailable");
        try(FileOutputStream out=getTargetContext().openFileOutput(name+".png",Context.MODE_PRIVATE)){check(image.compress(Bitmap.CompressFormat.PNG,100,out),"Screenshot failed");}finally{image.recycle();}
    }
    private boolean hasText(View root,String label){
        if(root instanceof TextView text&&text.getText().toString().contains(label))return true;
        if(root instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++)if(hasText(group.getChildAt(i),label))return true;return false;
    }
    private void awaitText(String label){
        for(int i=0;i<30;i++){boolean[] present={false};step(()->present[0]=hasText(activity.getWindow().getDecorView(),label));if(present[0])return;SystemClock.sleep(300);}
        throw new AssertionError("Timed out waiting for "+label);
    }
    private void calendarScenario()throws Exception{
        Context ctx=getTargetContext();check(ctx.checkSelfPermission(Manifest.permission.READ_CALENDAR)==PackageManager.PERMISSION_GRANTED,"Disposable fixture requires read permission");
        ContentResolver resolver=ctx.getContentResolver();final String account="nexora-calendar-fixture",name="Calendario QA Nexora";
        Uri sync=CalendarContract.Calendars.CONTENT_URI.buildUpon().appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER,"true")
            .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_NAME,account).appendQueryParameter(CalendarContract.Calendars.ACCOUNT_TYPE,CalendarContract.ACCOUNT_TYPE_LOCAL).build();
        Uri cal=null,event=null;
        // Only the disposable instrumentation APK adopts temporary shell access
        // to seed a fictitious local calendar. The shipping APK requests read only.
        try{
            getUiAutomation().adoptShellPermissionIdentity(Manifest.permission.READ_CALENDAR,Manifest.permission.WRITE_CALENDAR);
            ContentValues cv=new ContentValues();cv.put(CalendarContract.Calendars.ACCOUNT_NAME,account);cv.put(CalendarContract.Calendars.ACCOUNT_TYPE,CalendarContract.ACCOUNT_TYPE_LOCAL);cv.put(CalendarContract.Calendars.NAME,name);cv.put(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,name);cv.put(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,CalendarContract.Calendars.CAL_ACCESS_OWNER);cv.put(CalendarContract.Calendars.VISIBLE,1);cv.put(CalendarContract.Calendars.SYNC_EVENTS,1);cv.put(CalendarContract.Calendars.OWNER_ACCOUNT,account);cv.put(CalendarContract.Calendars.CALENDAR_TIME_ZONE,"America/Santo_Domingo");
            cal=resolver.insert(sync,cv);check(cal!=null,"Synthetic local calendar not created");
            ContentValues ev=new ContentValues();ev.put(CalendarContract.Events.CALENDAR_ID,ContentUris.parseId(cal));ev.put(CalendarContract.Events.TITLE,"QA cita de calendario");long start=System.currentTimeMillis()+3_600_000L;ev.put(CalendarContract.Events.DTSTART,start);ev.put(CalendarContract.Events.DTEND,start+1_800_000L);ev.put(CalendarContract.Events.EVENT_TIMEZONE,"America/Santo_Domingo");
            event=resolver.insert(CalendarContract.Events.CONTENT_URI,ev);check(event!=null,"Synthetic calendar event not created");
        }finally{getUiAutomation().dropShellPermissionIdentity();}
        try{
            Field screen=activity.getClass().getDeclaredField("screen");screen.setAccessible(true);
            Method show=activity.getClass().getDeclaredMethod("show",int.class);show.setAccessible(true);
            step(()->{try{show.invoke(activity,2);}catch(Exception ex){throw new AssertionError(ex);}});
            click("Consultar mi agenda");click("Consultar calendarios");awaitText("Ver agenda de "+name);
            click("Ver agenda de "+name);awaitText("QA cita de calendario");screenshot("calendar-agenda");
            // Check exact intent fields without handing the user off to a real external UI.
            Class<?> integration=Class.forName("com.ojunny.nexora.DeviceCalendar",true,activity.getClassLoader());
            Method editor=integration.getDeclaredMethod("eventEditor",String.class,long.class,long.class);editor.setAccessible(true);
            long begin=System.currentTimeMillis()+7_200_000,end=begin+1_800_000;
            Intent draft=(Intent)editor.invoke(null,"QA borrador",begin,end);
            check(Intent.ACTION_INSERT.equals(draft.getAction())&&CalendarContract.Events.CONTENT_URI.equals(draft.getData()),"Unexpected calendar intent");
            check(draft.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME,0)==begin&&draft.getLongExtra(CalendarContract.EXTRA_EVENT_END_TIME,0)==end,"Timed draft fields lost");
            check("QA borrador".equals(draft.getStringExtra(CalendarContract.Events.TITLE))&&!draft.hasExtra(Intent.EXTRA_EMAIL),"Unexpected invite field");
            click("Volver a Mi día");
            Field agenda=activity.getClass().getDeclaredField("localAgenda");agenda.setAccessible(true);check(agenda.get(activity)==null,"Calendar contents retained after navigation");
            check(tasks().length()==2,"Reading a calendar changed personal tasks");
        }finally{
            getUiAutomation().adoptShellPermissionIdentity(Manifest.permission.READ_CALENDAR,Manifest.permission.WRITE_CALENDAR);
            try{if(event!=null)resolver.delete(event,null,null);if(cal!=null){Uri delete=cal.buildUpon().appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER,"true").appendQueryParameter(CalendarContract.Calendars.ACCOUNT_NAME,account).appendQueryParameter(CalendarContract.Calendars.ACCOUNT_TYPE,CalendarContract.ACCOUNT_TYPE_LOCAL).build();resolver.delete(delete,null,null);}}
            finally{getUiAutomation().dropShellPermissionIdentity();}
        }
    }
    private void contextualRuleStoreScenario()throws Exception{
        Class<?> type=Class.forName("com.ojunny.nexora.AutomationStore",true,activity.getClassLoader());
        Constructor<?> constructor=type.getDeclaredConstructor(Context.class);constructor.setAccessible(true);Object store=constructor.newInstance(getTargetContext());
        Method enabled=type.getDeclaredMethod("setInboxEnabled",boolean.class);enabled.setAccessible(true);
        Method packages=type.getDeclaredMethod("setPackages",java.util.Set.class);packages.setAccessible(true);
        Method enable=type.getDeclaredMethod("enableContext",String.class,String.class,String.class,String.class,int.class);enable.setAccessible(true);
        Method reserve=type.getDeclaredMethod("reserveContext",String.class,String.class,String.class,String.class,long.class,boolean.class,boolean.class,boolean.class);reserve.setAccessible(true);
        Method stop=type.getDeclaredMethod("stop");stop.setAccessible(true);
        Method send=type.getDeclaredMethod("dispatchContext",String.class,java.util.function.BooleanSupplier.class);send.setAccessible(true);
        enabled.invoke(store,true);packages.invoke(store,java.util.Collections.singleton("com.whatsapp"));
        try{
            String id=(String)enable.invoke(store,"com.whatsapp","fixture-chat","fixture-sender","QA artificial",15);
            long now=System.currentTimeMillis()+10;
            check(!(Boolean)reserve.invoke(store,id,"com.whatsapp","other-chat","fixture-sender",now,false,true,true),"Wrong conversation used model quota");
            check(!(Boolean)reserve.invoke(store,id,"com.whatsapp","fixture-chat","fixture-sender",now,true,true,true),"Group used model quota");
            check((Boolean)reserve.invoke(store,id,"com.whatsapp","fixture-chat","fixture-sender",now,false,true,true),"Consented synthetic rule did not reserve");
            check(!(Boolean)reserve.invoke(store,id,"com.whatsapp","fixture-chat","fixture-sender",now,false,true,true),"Cooldown failed");
            stop.invoke(store);
            final int[] delivered={0};java.util.function.BooleanSupplier action=()->{delivered[0]++;return true;};
            check(!(Boolean)send.invoke(store,id,action)&&delivered[0]==0,"Revoked contextual result executed an action");
        }finally{stop.invoke(store);enabled.invoke(store,false);}
    }
    private Object member(String name)throws Exception{Field f=activity.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(activity);}
    private static Object call(Object target,String method,Class<?>[] params,Object... arguments)throws Exception{
        Method m=target.getClass().getDeclaredMethod(method,params);m.setAccessible(true);return m.invoke(target,arguments);
    }
    private void managedSessionScenario()throws Exception{
        // Only the separate CI instrumentation supplies a synthetic authenticated response.
        // The actual backend status/expiry check is independently exercised through Python HTTP tests.
        ClassLoader cl=activity.getClassLoader();
        Class<?> verified=Class.forName("com.ojunny.nexora.ManagedSession$Verified",true,cl);
        Class<?> state=Class.forName("com.ojunny.nexora.ManagedSession$State",true,cl);
        Constructor<?> create=verified.getDeclaredConstructor(String.class,int.class);create.setAccessible(true);
        Method apply=activity.getClass().getDeclaredMethod("applyManagedState",state,verified);apply.setAccessible(true);
        Field r=state.getField("READY"),o=state.getField("OFFLINE"),expiredField=state.getField("EXPIRED");r.setAccessible(true);o.setAccessible(true);expiredField.setAccessible(true);Object ready=r.get(null),offline=o.get(null),expired=expiredField.get(null);
        final String origin="https://nexora-fixture.private-test.ts.net",a="aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",b="bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb";
        Object config=member("config"),store=member("tasks"),reminder=member("reminders");
        long due=System.currentTimeMillis()+1200000L;
        String id=(String)call(store,"add",new Class<?>[]{String.class},"QA recordar mañana");
        check((Boolean)call(reminder,"schedule",new Class<?>[]{String.class,long.class},id,due),"No actual reminder scheduled");
        final Class<?>[] saveParams={String.class,String.class,String.class,String.class,boolean.class,String.class};
        Runnable assertPrivate=()->check(hasText(activity.getWindow().getDecorView(),"QA conversación de cuenta A"),"Expected history for verified A");
        Runnable assertLocked=()->check(!hasText(activity.getWindow().getDecorView(),"QA conversación de cuenta A"),"Private history leaked");
        step(()->{try{
            call(config,"save",saveParams,origin,"openclaw/default","Nexora","ttttttttttttttttttttttttttttttttttttttttttt",false,a);
            call(config,"markManaged",new Class<?>[]{});
            apply.invoke(activity,ready,create.newInstance(a,60));
            call(activity,"append",new Class<?>[]{String.class,String.class},"user","QA conversación de cuenta A");
            call(activity,"append",new Class<?>[]{String.class,String.class},"assistant","QA respuesta A");
        }catch(Exception e){throw new AssertionError(e);}});
        step(assertPrivate);screenshot("managed-active");step(()->{try{((TextView)member("input")).setText("QA borrador privado A");}catch(Exception e){throw new AssertionError(e);}});
        step(()->{try{apply.invoke(activity,offline,null);}catch(Exception e){throw new AssertionError(e);}});
        step(assertLocked);awaitText("No hay conexión con tu PC");awaitText("tus acciones locales y recordatorios siguen disponibles");step(()->{check(find(activity.getWindow().getDecorView(),"Verificar conexión")!=null,"No retry on unavailable PC");check(!hasText(activity.getWindow().getDecorView(),"QA borrador privado A"),"Unsent A text leaked");});screenshot("managed-offline");
        step(()->{try{apply.invoke(activity,ready,create.newInstance(a,1));}catch(Exception e){throw new AssertionError(e);}});
        awaitText("Sesión vencida o revocada");step(assertLocked);step(()->check(find(activity.getWindow().getDecorView(),"Volver a conectar")!=null,"Missing renew action"));screenshot("managed-expired");
        // A fresh token with the SAME authenticated opaque account must reopen its encrypted record.
        step(()->{try{call(config,"save",saveParams,origin,"openclaw/default","Nexora","uuuuuuuuuuuuuuuuuuuuuuuuuuuuuuuuuuuuuuuuuuu",false,a);
            apply.invoke(activity,ready,create.newInstance(a,60));}catch(Exception e){throw new AssertionError(e);}});
        step(assertPrivate);screenshot("managed-restored");
        // A different authenticated account, even at the same origin, cannot read A.
        step(()->{try{call(config,"save",saveParams,origin,"openclaw/default","Nexora","vvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvvv",false,b);
            apply.invoke(activity,ready,create.newInstance(b,60));}catch(Exception e){throw new AssertionError(e);}});
        step(assertLocked);screenshot("managed-other-account");
        step(()->{try{apply.invoke(activity,expired,null);}catch(Exception e){throw new AssertionError(e);}});
        step(assertLocked);
        check(tasks().length()==1,"Session changes deleted or duplicated local tasks");
        check(getTargetContext().getSharedPreferences("task_reminders",Context.MODE_PRIVATE).getLong("due_"+id,0)==due,"Local reminder changed");
        assertAlarmManager();
    }
    @Override public void onStart(){
        Bundle result=new Bundle();
        try{
            progress("QA: start");Context ctx=getTargetContext();check(ctx.getPackageName().equals("com.ojunny.nexora.preview16"),"Not the intended disposable preview");
            check((ctx.getApplicationInfo().flags&android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE)!=0,"Refusing non-debug target");
            Intent launch=new Intent().setClassName(ctx.getPackageName(),"com.ojunny.nexora.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            progress("QA: launch target");activity=startActivitySync(launch);SystemClock.sleep(400);progress("QA: target launched");
            if(managedSessionQa){managedSessionScenario();result.putString("stream","PASS: managed session UI locks on expiry/offline, same account resumes, other account isolated, actual local reminder retained. Synthetic authenticated response; HTTP tested independently.\n");finish(Activity.RESULT_OK,result);return;}
            planClass=Class.forName("com.ojunny.nexora.DelegationPlan",true,activity.getClassLoader());
            check(tasks().length()==0,"Expected a fresh disposable test profile");
            String due=ZonedDateTime.now().plusMinutes(20).toOffsetDateTime().toString();
            String raw=new JSONObject().put("kind","tasks").put("items",new JSONArray().put(new JSONObject().put("title","QA revisar documentos").put("at",JSONObject.NULL)).put(new JSONObject().put("title","QA revisar agenda").put("at",due))).toString();
            progress("QA: presenting review");present(raw);check(tasks().length()==0,"A proposal created tasks before consent");progress("QA: screenshot review");screenshot("delegation-review");progress("QA: review screenshot saved");
            click("Cancelar acción");check(tasks().length()==0,"Cancellation created tasks");progress("QA: cancellation passed");
            present(raw);check(tasks().length()==0,"Repeat proposal mutated storage");
            check(ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED,"Fixture requires explicitly granted notifications");
            click("Confirmar plan");JSONArray saved=tasks();check(saved.length()==2,"Expected exactly two saved tasks");
            String id="";for(int i=0;i<saved.length();i++)if(saved.getJSONObject(i).getString("title").equals("QA revisar agenda"))id=saved.getJSONObject(i).getString("id");
            check(!id.isEmpty(),"Reminder task missing");long alarm=ctx.getSharedPreferences("task_reminders",Context.MODE_PRIVATE).getLong("due_"+id,0);check(alarm>System.currentTimeMillis(),"Reminder missing");
            final String expectedId=id; check(ctx.getSharedPreferences("task_reminders",Context.MODE_PRIVATE).getString("state_"+expectedId,"").equals("scheduled"),"Reminder not scheduled");
            step(()->check(find(activity.getWindow().getDecorView(),"Confirmar plan")==null,"Old confirmation remains actionable"));check(tasks().length()==2,"Duplicate tasks");
            assertAlarmManager();progress("QA: batch saved, real Android AlarmManager registration verified");screenshot("delegation-result");
            // The parser rejects arbitrary action types before they get to the review surface.
            Method parse=planClass.getDeclaredMethod("parse",String.class,ZonedDateTime.class);parse.setAccessible(true);
            try{parse.invoke(null,"{\"kind\":\"android\",\"type\":\"send\",\"arg\":\"x\"}",ZonedDateTime.now());throw new AssertionError("Unsupported action parsed");}catch(InvocationTargetException rejected){check(rejected.getCause() instanceof JSONException,"Unexpected failure");}
            progress("QA: calendar fixture");calendarScenario();progress("QA: contextual store");contextualRuleStoreScenario();result.putString("stream","PASS: synthetic plan review, cancel, confirm, two persistent tasks, one Android reminder, no duplicate confirmation, unsafe action rejected; real local Calendar Provider fixture and timed editor intent, contextual restriction/cooldown/revocation, no real model invoked.\n");finish(Activity.RESULT_OK,result);
        }catch(Throwable e){result.putString("stream","FAIL: "+e.getClass().getSimpleName()+": "+e.getMessage()+"\n");finish(Activity.RESULT_CANCELED,result);}
    }
}
