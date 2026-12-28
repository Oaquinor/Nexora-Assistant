package com.ojunny.nexora;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.*;
import java.util.*;

/** Definitions only. A run is never resumed automatically after a process restart. */
final class RoutineStore {
    record Routine(String id,String name,List<RoutinePolicy.Step> steps){
        Routine { name=RoutinePolicy.name(name);steps=RoutinePolicy.plan(steps); }
    }
    private final SharedPreferences prefs;
    RoutineStore(Context c){prefs=c.getSharedPreferences("local_routines",Context.MODE_PRIVATE);}
    List<Routine> read(){
        ArrayList<Routine> out=new ArrayList<>();
        try{
            JSONArray a=new JSONArray(prefs.getString("definitions","[]"));
            for(int i=0;i<Math.min(a.length(),RoutinePolicy.MAX_ROUTINES);i++){
                try{
                    JSONObject obj=a.getJSONObject(i);JSONArray seq=obj.getJSONArray("steps");
                    if(seq.length()>RoutinePolicy.MAX_STEPS)continue;
                    ArrayList<RoutinePolicy.Step> steps=new ArrayList<>();
                    for(int j=0;j<seq.length();j++){JSONObject v=seq.getJSONObject(j);steps.add(new RoutinePolicy.Step(v.getString("type"),v.getString("value")));}
                    out.add(new Routine(obj.getString("id"),obj.getString("name"),steps));
                }catch(RuntimeException|JSONException ignored){/* ignore invalid definition; never execute it */}
            }
        }catch(JSONException ignored){}
        return out;
    }
    void save(String id,String title,List<RoutinePolicy.Step> steps){
        ArrayList<Routine> all=new ArrayList<>(read());Routine item=new Routine(id==null?UUID.randomUUID().toString():id,title,steps);
        int found=-1;for(int i=0;i<all.size();i++)if(all.get(i).id().equals(item.id())){found=i;break;}
        if(found>=0)all.set(found,item);else{if(all.size()>=RoutinePolicy.MAX_ROUTINES)throw new IllegalArgumentException("Elimina una rutina primero.");all.add(0,item);}
        write(all);
    }
    void remove(String id){ArrayList<Routine> all=new ArrayList<>(read());all.removeIf(v->v.id().equals(id));write(all);}
    private void write(List<Routine> all){
        JSONArray a=new JSONArray();
        try{for(Routine r:all){JSONArray steps=new JSONArray();for(RoutinePolicy.Step s:r.steps())steps.put(new JSONObject().put("type",s.type()).put("value",s.value()));a.put(new JSONObject().put("id",r.id()).put("name",r.name()).put("steps",steps));}}
        catch(JSONException e){throw new IllegalStateException("No se pudo guardar.");}
        if(!prefs.edit().putString("definitions",a.toString()).commit())throw new IllegalStateException("No se pudo guardar.");
    }
}
