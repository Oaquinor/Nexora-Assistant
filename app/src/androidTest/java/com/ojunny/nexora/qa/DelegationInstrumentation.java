package com.ojunny.nexora.qa;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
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
    Class<?> planClass;
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private void step(Runnable runnable){runOnMainSync(runnable);waitForIdleSync();}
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
    private void screenshot(String name)throws Exception{
        Bitmap image=getUiAutomation().takeScreenshot();check(image!=null,"Screenshot unavailable");
        try(FileOutputStream out=getTargetContext().openFileOutput(name+".png",Context.MODE_PRIVATE)){check(image.compress(Bitmap.CompressFormat.PNG,100,out),"Screenshot failed");}finally{image.recycle();}
    }
    @Override public void onStart(){
        Bundle result=new Bundle();
        try{
            Context ctx=getTargetContext();check(ctx.getPackageName().equals("com.ojunny.nexora.preview13"),"Not the intended disposable preview");
            check((ctx.getApplicationInfo().flags&android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE)!=0,"Refusing non-debug target");
            Intent launch=new Intent().setClassName(ctx.getPackageName(),"com.ojunny.nexora.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity=startActivitySync(launch);waitForIdleSync();
            planClass=Class.forName("com.ojunny.nexora.DelegationPlan",true,activity.getClassLoader());
            check(tasks().length()==0,"Expected a fresh disposable test profile");
            String due=ZonedDateTime.now().plusMinutes(20).toOffsetDateTime().toString();
            String raw=new JSONObject().put("kind","tasks").put("items",new JSONArray().put(new JSONObject().put("title","QA revisar documentos").put("at",JSONObject.NULL)).put(new JSONObject().put("title","QA revisar agenda").put("at",due))).toString();
            present(raw);check(tasks().length()==0,"A proposal created tasks before consent");screenshot("delegation-review");
            click("Cancelar acción");check(tasks().length()==0,"Cancellation created tasks");
            present(raw);check(tasks().length()==0,"Repeat proposal mutated storage");
            check(ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED,"Fixture requires explicitly granted notifications");
            click("Confirmar plan");JSONArray saved=tasks();check(saved.length()==2,"Expected exactly two saved tasks");
            String id="";for(int i=0;i<saved.length();i++)if(saved.getJSONObject(i).getString("title").equals("QA revisar agenda"))id=saved.getJSONObject(i).getString("id");
            check(!id.isEmpty(),"Reminder task missing");long alarm=ctx.getSharedPreferences("task_reminders",Context.MODE_PRIVATE).getLong("due_"+id,0);check(alarm>System.currentTimeMillis(),"Reminder missing");
            final String expectedId=id; check(ctx.getSharedPreferences("task_reminders",Context.MODE_PRIVATE).getString("state_"+expectedId,"").equals("scheduled"),"Reminder not scheduled");
            step(()->check(find(activity.getWindow().getDecorView(),"Confirmar plan")==null,"Old confirmation remains actionable"));check(tasks().length()==2,"Duplicate tasks");
            screenshot("delegation-result");
            // The parser rejects arbitrary action types before they get to the review surface.
            Method parse=planClass.getDeclaredMethod("parse",String.class,ZonedDateTime.class);parse.setAccessible(true);
            try{parse.invoke(null,"{\"kind\":\"android\",\"type\":\"send\",\"arg\":\"x\"}",ZonedDateTime.now());throw new AssertionError("Unsupported action parsed");}catch(InvocationTargetException rejected){check(rejected.getCause() instanceof JSONException,"Unexpected failure");}
            result.putString("stream","PASS: synthetic plan review, cancel, confirm, two persistent tasks, one Android reminder, no duplicate confirmation, unsafe action rejected; no real model invoked.\n");finish(Activity.RESULT_OK,result);
        }catch(Throwable e){result.putString("stream","FAIL: "+e.getClass().getSimpleName()+": "+e.getMessage()+"\n");finish(Activity.RESULT_CANCELED,result);}
    }
}
