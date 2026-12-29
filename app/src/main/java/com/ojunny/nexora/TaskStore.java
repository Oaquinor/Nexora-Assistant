package com.ojunny.nexora;
import android.content.Context;
import android.content.SharedPreferences;
import org.json.*;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class TaskStore {
    static final class Task {
        final String id,title; final boolean done;
        Task(String id,String title,boolean done){this.id=id;this.title=title;this.done=done;}
    }
    private final SharedPreferences prefs;
    TaskStore(Context ctx){prefs=ctx.getSharedPreferences("personal_tasks",Context.MODE_PRIVATE);}
    ArrayList<Task> read(){
        ArrayList<Task> result=new ArrayList<>();
        try{JSONArray a=new JSONArray(prefs.getString("tasks","[]"));for(int i=0;i<a.length();i++){
            JSONObject o=a.getJSONObject(i);result.add(new Task(o.getString("id"),o.getString("title"),o.getBoolean("done")));
        }}catch(JSONException ignored){}
        return result;
    }
    private void write(ArrayList<Task> tasks){
        JSONArray a=new JSONArray();try{for(Task t:tasks)a.put(new JSONObject().put("id",t.id).put("title",t.title).put("done",t.done));}catch(JSONException e){throw new IllegalStateException(e);}
        if(!prefs.edit().putString("tasks",a.toString()).commit())throw new IllegalStateException("No se pudieron guardar las tareas.");
    }
    String add(String title){String s=title.trim();if(s.isEmpty()||s.length()>200)throw new IllegalArgumentException("Escribe una tarea de hasta 200 caracteres.");ArrayList<Task>a=read();if(a.size()>=200)throw new IllegalArgumentException("Elimina algunas tareas primero.");String id=UUID.randomUUID().toString();a.add(0,new Task(id,s,false));write(a);return id;}
    // One committed task-store write, not one write per selected action.
    synchronized List<String> addBatch(List<String> titles){
        if(titles==null||titles.isEmpty()||titles.size()>5)throw new IllegalArgumentException("Plan inválido.");
        ArrayList<Task> a=read();if(a.size()+titles.size()>200)throw new IllegalArgumentException("Elimina algunas tareas primero.");
        ArrayList<String> ids=new ArrayList<>();
        for(String title:titles){String s=title.trim();if(s.isEmpty()||s.length()>200)throw new IllegalArgumentException("Tarea inválida.");
            String id=UUID.randomUUID().toString();ids.add(id);a.add(0,new Task(id,s,false));}
        write(a);return ids;
    }
    void toggle(String id){ArrayList<Task>a=read();for(int i=0;i<a.size();i++){Task t=a.get(i);if(t.id.equals(id)){a.set(i,new Task(t.id,t.title,!t.done));break;}}write(a);}
    boolean complete(String id){ArrayList<Task>a=read();for(int i=0;i<a.size();i++){Task t=a.get(i);if(t.id.equals(id)){if(!t.done){a.set(i,new Task(t.id,t.title,true));write(a);}return true;}}return false;}
    void remove(String id){ArrayList<Task>a=read();a.removeIf(t->t.id.equals(id));write(a);}
}
