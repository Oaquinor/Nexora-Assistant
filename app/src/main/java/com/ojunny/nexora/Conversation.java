package com.ojunny.nexora;

import org.json.*;
import java.util.*;

/** Bounded private transcript. Only finished, explicit AI turns are forwarded as context. */
final class Conversation {
    static final int MAX_ROWS=60, MAX_TEXT=16000, MAX_CONTEXT_CHARS=48000, MAX_CONTEXT_ENTRY=8000, MAX_TRANSCRIPT_CHARS=160000, MAX_CONTEXT_TURNS=10;
    record Entry(String role,String text){
        Entry{if(!Arrays.asList("user","assistant","local","action","result","status","error","cancelled","pending").contains(role)||text==null||text.length()>MAX_TEXT)throw new IllegalArgumentException("Entrada de conversación inválida.");}
    }
    final ArrayList<Entry> entries=new ArrayList<>();
    void add(String role,String text){entries.add(new Entry(role,text.length()>MAX_TEXT?text.substring(0,MAX_TEXT):text));trim();}
    void trim(){int length=0;for(Entry e:entries)length+=e.text().length();while(entries.size()>MAX_ROWS||length>MAX_TRANSCRIPT_CHARS){length-=entries.remove(0).text().length();}}
    boolean empty(){return entries.isEmpty();}
    void clear(){entries.clear();}
    void settle(String role,String text){if(!entries.isEmpty()&&entries.get(entries.size()-1).role().equals("pending"))entries.remove(entries.size()-1);add(role,text);}
    void recover(){if(!entries.isEmpty()&&entries.get(entries.size()-1).role().equals("pending"))settle("cancelled","La solicitud anterior se interrumpió. No se volverá a ejecutar automáticamente.");}
    String retryText(){
        if(entries.size()<2)return "";Entry last=entries.get(entries.size()-1);
        if(!last.role().equals("error")&&!last.role().equals("cancelled"))return "";
        // Retry only a failed submitted AI message, not a local action or a prior completed reply.
        Entry previous=entries.get(entries.size()-2);return previous.role().equals("user")?previous.text():"";
    }
    JSONArray context(String current)throws JSONException{
        ArrayList<Entry[]> pairs=new ArrayList<>();Entry pending=null;
        for(Entry e:entries){
            switch(e.role()){
                case "user"->pending=e;
                case "assistant"->{if(pending!=null){pairs.add(new Entry[]{pending,e});pending=null;}}
                case "status"->{} // provider metadata only
                default->{pending=null;}
            }
        }
        JSONArray array=new JSONArray();int budget=Math.max(0,MAX_CONTEXT_CHARS-current.length()),from=pairs.size(),total=0;
        for(int i=pairs.size()-1;i>=0&&pairs.size()-i<=MAX_CONTEXT_TURNS;i--){Entry[] p=pairs.get(i);int size=p[0].text().length()+p[1].text().length();if(p[0].text().length()>MAX_CONTEXT_ENTRY||p[1].text().length()>MAX_CONTEXT_ENTRY||total+size>budget)break;total+=size;from=i;}
        for(int i=from;i<pairs.size();i++)for(Entry e:pairs.get(i))array.put(new JSONObject().put("role",e.role()).put("content",e.text()));
        array.put(new JSONObject().put("role","user").put("content",current));return array;
    }
    JSONArray encode()throws JSONException{JSONArray a=new JSONArray();for(Entry e:entries)a.put(new JSONObject().put("role",e.role()).put("text",e.text()));return a;}
    static Conversation decode(JSONArray a)throws JSONException{Conversation c=new Conversation();for(int i=Math.max(0,a.length()-MAX_ROWS);i<a.length();i++){JSONObject o=a.getJSONObject(i);c.add(o.getString("role"),o.getString("text"));}return c;}
}
