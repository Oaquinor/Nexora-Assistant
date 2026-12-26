package com.ojunny.nexora;

import android.app.*;
import android.os.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.provider.*;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;

public class MainActivity extends Activity {
    private static final int BG=0xff0a1020,PANEL=0xff18243c,MUTED=0xffa8b7d0,INK=0xfff4f7ff,ACCENT=0xffb5a8ff,TEAL=0xff67e7ce,SEND=91;
    private SecureConfig config; private TaskStore tasks; private boolean sessionVerified=false; private LinearLayout root,body,chatRows; private ScrollView chatScroll;
    private EditText input; private TextView connection; private Button send;
    private final ArrayList<Message> history=new ArrayList<>();
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private TextToSpeech tts; private boolean ttsReady=false,busy=false; private int screen=0,requestGeneration=0;
    private static final class Message { private final String role,text; Message(String r,String t){role=r;text=t;} String role(){return role;} String text(){return text;} }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);config=new SecureConfig(this);tasks=new TaskStore(this);
        tts=new TextToSpeech(this,status->{if(status==TextToSpeech.SUCCESS&&tts!=null){ttsReady=true;tts.setLanguage(new Locale("es","DO"));}});
        show(0);
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private GradientDrawable round(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private LinearLayout column(){LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.VERTICAL);return v;}
    private LinearLayout row(){LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.HORIZONTAL);v.setGravity(Gravity.CENTER_VERTICAL);return v;}
    private TextView text(String s,int sp,int color,boolean bold){TextView v=new TextView(this);v.setText(s);v.setTextSize(sp);v.setTextColor(color);v.setTypeface(Typeface.DEFAULT,bold?Typeface.BOLD:Typeface.NORMAL);v.setLineSpacing(dp(2),1f);return v;}
    private void add(LinearLayout parent,View v,int top,int bottom){LinearLayout.LayoutParams l=new LinearLayout.LayoutParams(-1,-2);l.topMargin=dp(top);l.bottomMargin=dp(bottom);parent.addView(v,l);}
    private Button button(String label,Runnable action,boolean primary){Button b=new Button(this);b.setAllCaps(false);b.setText(label);b.setTextColor(primary?BG:INK);b.setTextSize(14);b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);b.setMinHeight(dp(48));b.setPadding(dp(12),dp(10),dp(12),dp(10));b.setBackground(round(primary?TEAL:PANEL,16));b.setOnClickListener(v->action.run());return b;}
    private LinearLayout card(){LinearLayout c=column();c.setBackground(round(PANEL,22));c.setPadding(dp(18),dp(16),dp(18),dp(16));return c;}
    private void show(int target){
        screen=target;root=column();root.setBackgroundColor(BG);root.setPadding(dp(18),dp(12),dp(18),dp(8));
        root.setOnApplyWindowInsetsListener((v,i)->{
            if(Build.VERSION.SDK_INT>=30){android.graphics.Insets bars=i.getInsets(WindowInsets.Type.systemBars());root.setPadding(dp(18)+bars.left,dp(12)+bars.top,dp(18)+bars.right,dp(8)+Math.max(bars.bottom,i.getInsets(WindowInsets.Type.ime()).bottom));}
            return i;
        });
        LinearLayout header=row();TextView logo=text("✦",29,TEAL,true);logo.setGravity(Gravity.CENTER);logo.setBackground(round(PANEL,16));header.addView(logo,new LinearLayout.LayoutParams(dp(48),dp(48)));
        LinearLayout titles=column();titles.setPadding(dp(12),0,0,0);titles.addView(text("NEXORA",19,INK,true));titles.addView(text("PERSONAL AI  •  PREVIEW",10,MUTED,true));header.addView(titles,new LinearLayout.LayoutParams(0,-2,1));
        TextView profile=text("◉",24,ACCENT,true);profile.setGravity(Gravity.CENTER);profile.setContentDescription("Abrir perfil");profile.setOnClickListener(v->show(3));header.addView(profile,new LinearLayout.LayoutParams(dp(48),dp(48)));
        add(root,header,0,12);
        connection=text(sessionVerified?"●  Sesión verificada":config.paired()?"●  Sesión vinculada · por verificar":"●  Modo local  •  sin cuenta vinculada",12,sessionVerified?TEAL:MUTED,true);add(root,connection,0,11);
        body=column();root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        if(target==0)chat();else if(target==1)actions();else if(target==2)taskPage();else settings();
        LinearLayout nav=row();String[] tabs={"✦\nAsistente","▦\nAcciones","☷\nMi día","◉\nPerfil"};
        nav.setBackground(round(0xff101a2e,24));nav.setPadding(dp(4),dp(4),dp(4),dp(4));
        for(int k=0;k<4;k++){final int n=k;Button b=button(tabs[k],()->show(n),false);b.setTextSize(11);b.setTextColor(k==target?TEAL:MUTED);b.setBackground(round(k==target?0xff263e48:0xff101a2e,18));b.setPadding(dp(2),dp(8),dp(2),dp(8));b.setContentDescription(tabs[k].substring(2));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(56),1);p.setMargins(dp(2),0,dp(2),0);nav.addView(b,p);}
        add(root,nav,8,0);setContentView(root);root.requestApplyInsets();
    }
    private void chat(){
        chatScroll=new ScrollView(this);chatScroll.setFillViewport(true);chatScroll.setClipToPadding(false);chatRows=column();chatScroll.addView(chatRows);body.addView(chatScroll,new LinearLayout.LayoutParams(-1,0,1));
        if(history.isEmpty()){
            LinearLayout intro=card();GradientDrawable bg=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff202a50,0xff122839,0xff131d33});bg.setCornerRadius(dp(28));intro.setBackground(bg);
            TextView badge=text("✦   INTELIGENCIA PERSONAL",11,TEAL,true);badge.setGravity(Gravity.CENTER);add(intro,badge,0,4);
            NexoraOrb orb=new NexoraOrb(this);intro.addView(orb,new LinearLayout.LayoutParams(-1,dp(130)));
            TextView welcome=text("Hola, soy "+config.name()+".",28,INK,true);welcome.setGravity(Gravity.CENTER);add(intro,welcome,0,4);
            TextView subtitle=text("Tu día, tus ideas y tu teléfono. Todo comienza con una petición.",15,MUTED,false);subtitle.setGravity(Gravity.CENTER);add(intro,subtitle,0,12);
            add(intro,button("Hablar con "+config.name(),this::listen,true),4,0);add(chatRows,intro,0,12);
            if(!config.paired()){
                LinearLayout link=card();add(link,text("Desbloquea tu asistente",17,INK,true),0,4);add(link,text("Vincula tu cuenta con Nexora. Sin configurar servidores ni tokens.",13,MUTED,false),0,6);add(link,button("Vincular mi cuenta",this::pairDialog,true),4,0);add(chatRows,link,0,10);
            }
            add(chatRows,text("EXPLORA  •  ACCIONES LOCALES",11,MUTED,true),2,6);
            LinearLayout actionsRow=row();tile(actionsRow,"▦","Control del teléfono","Acciones rápidas",()->show(1));tile(actionsRow,"☷","Organiza tu día","Lista de tareas",()->show(2));add(chatRows,actionsRow,0,8);
        }else{for(Message m:history)addBubble(m);if(busy)add(chatRows,text("✦  "+config.name()+" está pensando…",14,TEAL,true),4,8);}
        LinearLayout composer=row();input=new EditText(this);input.setTextColor(INK);input.setHintTextColor(MUTED);input.setHint("Pide algo a "+config.name()+"…");input.setTextSize(16);input.setMaxLines(4);input.setPadding(dp(14),dp(11),dp(14),dp(11));input.setBackground(round(PANEL,22));composer.addView(input,new LinearLayout.LayoutParams(0,-2,1));
        Button mic=button("🎙",this::listen,false);mic.setContentDescription("Dictar comando por voz");LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(dp(48),dp(50));mp.leftMargin=dp(6);composer.addView(mic,mp);
        send=button(busy?"…":"➜",this::submit,true);send.setContentDescription("Enviar mensaje");send.setEnabled(!busy);LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(dp(48),dp(50));sp.leftMargin=dp(6);composer.addView(send,sp);add(body,composer,8,0);
        if(!history.isEmpty())add(body,button("＋  Nueva conversación",()->{requestGeneration++;history.clear();busy=false;if(tts!=null)tts.stop();show(0);},false),5,0);
        if(!history.isEmpty())scroll();
    }
    private void tile(LinearLayout parent,String icon,String title,String detail,Runnable action){
        LinearLayout c=card();c.setPadding(dp(12),dp(12),dp(12),dp(12));c.setMinimumHeight(dp(112));add(c,text(icon,24,TEAL,true),0,8);add(c,text(title,15,INK,true),0,3);add(c,text(detail,12,MUTED,false),0,0);c.setClickable(true);c.setFocusable(true);c.setContentDescription(title+", "+detail);c.setOnClickListener(v->action.run());LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(dp(3),0,dp(3),0);parent.addView(c,lp);
    }
    private void addBubble(Message m){
        LinearLayout c=card();if(m.role().equals("user"))c.setBackground(round(0xff303d65,22));
        add(c,text((m.role().equals("user")||m.role().equals("local"))?"TÚ":m.role().equals("assistant")?config.name().toUpperCase(Locale.ROOT):"ESTADO",10,m.role().equals("user")?ACCENT:TEAL,true),0,5);
        TextView content=text(m.text(),16,INK,false);content.setTextIsSelectable(true);add(c,content,0,2);add(chatRows,c,3,9);
    }
    private void scroll(){if(chatScroll!=null)chatScroll.post(()->chatScroll.fullScroll(View.FOCUS_DOWN));}
    private void append(String role,String message){history.add(new Message(role,message));while(history.size()>40)history.remove(0);if(screen==0){show(0);}}
    private void submit(){
        if(busy||input==null)return;String s=input.getText().toString().trim();if(s.isEmpty())return;
        if(s.length()>8000){notice("El mensaje es demasiado largo.");return;}
        java.util.regex.Matcher task=java.util.regex.Pattern.compile("(?iu)^(?:añade|agrega|crea) (?:una )?tarea:? +(.+)$").matcher(s);
        if(task.matches()){try{tasks.add(task.group(1));append("local",s);append("status","Tarea añadida a Mi día.");}catch(IllegalArgumentException e){notice(e.getMessage());}return;}
        LocalCommand cmd=LocalCommand.parse(s);
        append(cmd==null?"user":"local",s);
        if(cmd!=null){confirm(cmd);return;}
        if(!config.paired()){append("status","Vincula tu cuenta desde Perfil para conversar con IA. Las acciones del teléfono y Mi día funcionan sin conexión.");return;}
        busy=true;show(0);connection.setText("●  Consultando tu asistente…");
        final int request=++requestGeneration;final String origin=config.origin();final String model=config.model();
        JSONArray messages=new JSONArray();
        int start=Math.max(0,history.size()-20);
        try{for(int k=start;k<history.size();k++){Message m=history.get(k);if(m.role().equals("user")||m.role().equals("assistant"))messages.put(new JSONObject().put("role",m.role()).put("content",m.text()));}}
        catch(JSONException e){busy=false;append("status","No pude preparar el mensaje.");return;}
        worker.submit(()->{
            try{String answer=GatewayClient.chat(origin,config.token(),model,messages);
                runOnUiThread(()->{if(request!=requestGeneration||isDestroyed())return;busy=false;sessionVerified=true;append("assistant",answer);if(ttsReady&&config.speak()&&tts!=null)tts.speak(answer,TextToSpeech.QUEUE_FLUSH,null,"answer-"+request);});
            }catch(Exception e){runOnUiThread(()->{if(request!=requestGeneration||isDestroyed())return;busy=false;sessionVerified=false;append("status","No fue posible conectar. "+(e instanceof java.io.IOException?e.getMessage():"Inténtalo nuevamente."));});}
        });
    }
    private void listen(){
        Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE,"es-DO").putExtra(RecognizerIntent.EXTRA_PROMPT,"Habla con "+config.name());
        try{startActivityForResult(i,SEND);}catch(ActivityNotFoundException e){notice("Este dispositivo no tiene un reconocedor de voz disponible.");}
    }
    @Override protected void onActivityResult(int r,int code,Intent data){super.onActivityResult(r,code,data);if(r==SEND&&code==RESULT_OK&&data!=null){ArrayList<String> words=data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);if(words!=null&&!words.isEmpty()){if(screen!=0)show(0);input.setText(words.get(0));input.setSelection(input.length());}}}
    private void actions(){
        ScrollView sc=new ScrollView(this);LinearLayout content=column();sc.addView(content);body.addView(sc,new LinearLayout.LayoutParams(-1,-1));
        add(content,text("Tu teléfono, a tu alcance",26,INK,true),2,4);add(content,text("Elige una acción. Siempre tendrás la última palabra.",14,MUTED,false),0,14);
        String[][] quick={{"Conectividad","◉","Wi-Fi","Abre wifi","⌁","Bluetooth","Abre bluetooth","⚙","Ajustes","Abre ajustes"},{"Comunicación","◆","WhatsApp","Abre whatsapp","✉","Correo","Abre correo","◎","Contactos","Abre contactos"},{"Productividad","▣","Cámara","Abre cámara","▤","Calculadora","Abre calculadora","▦","Calendario","Abre calendario"},{"En movimiento","◷","5 minutos","Pon un temporizador de 5 minutos","◴","Alarma 07:30","Alarma a las 07:30","⌖","Mapa","Navega a Santo Domingo"}};
        for(String[] g:quick){add(content,text(g[0],16,INK,true),8,8);for(int i=1;i<g.length;i+=6){LinearLayout r=row();for(int j=i;j<Math.min(i+6,g.length);j+=3){String cmd=g[j+2];tile(r,g[j],g[j+1],"Abrir",()->{LocalCommand lc=LocalCommand.parse(cmd);if(lc!=null)confirm(lc);});}if(i+6>g.length){View spacer=new View(this);r.addView(spacer,new LinearLayout.LayoutParams(0,1,1));}add(content,r,0,8);}}
        LinearLayout c=card();add(c,text("Hazlo con tu voz",18,INK,true),0,5);add(c,text("Redacta un correo, prepara WhatsApp, marca un número, comparte texto o crea un evento. Nexora abre un borrador para que lo revises.",14,MUTED,false),0,8);add(c,button("Dictar una acción",this::listen,true),0,0);add(content,c,6,10);
    }
    private void taskPage(){
        ScrollView sc=new ScrollView(this);LinearLayout content=column();sc.addView(content);body.addView(sc,new LinearLayout.LayoutParams(-1,-1));
        ArrayList<TaskStore.Task> list=tasks.read();int done=0;for(TaskStore.Task t:list)if(t.done)done++;
        add(content,text("Mi día",28,INK,true),1,4);add(content,text("Un espacio para lo que realmente importa.",14,MUTED,false),0,12);
        LinearLayout summary=card();add(summary,text("TU PROGRESO",11,TEAL,true),0,6);add(summary,text(done+" de "+list.size()+" tareas",24,INK,true),0,7);
        ProgressBar bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);bar.setMax(Math.max(1,list.size()));bar.setProgress(done);bar.setProgressTintList(android.content.res.ColorStateList.valueOf(TEAL));add(summary,bar,4,4);add(summary,text("Se guardan en este dispositivo, incluso sin internet.",12,MUTED,false),4,0);add(content,summary,0,12);
        add(content,button("＋  Nueva tarea",this::newTask,true),0,12);
        if(list.isEmpty())add(content,text("Todavía no hay tareas. Añade lo primero que quieres hacer hoy.",15,MUTED,false),6,10);
        for(TaskStore.Task t:list){LinearLayout c=card();CheckBox check=new CheckBox(this);check.setText(t.title);check.setTextSize(16);check.setTextColor(t.done?MUTED:INK);check.setChecked(t.done);check.setOnCheckedChangeListener((b,v)->{tasks.toggle(t.id);show(2);});add(c,check,0,4);LinearLayout r=row();Button calendar=button("Agendar",()->confirm(new LocalCommand("event",t.title)),false);Button del=button("Eliminar",()->new AlertDialog.Builder(this).setTitle("Eliminar tarea").setMessage(t.title).setNegativeButton("Cancelar",null).setPositiveButton("Eliminar",(d,w)->{tasks.remove(t.id);show(2);}).show(),false);r.addView(calendar,new LinearLayout.LayoutParams(0,-2,1));r.addView(del,new LinearLayout.LayoutParams(0,-2,1));add(c,r,0,0);add(content,c,0,8);}
    }
    private void newTask(){EditText e=field("","Ej. Revisar pendientes",false);e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);new AlertDialog.Builder(this).setTitle("Nueva tarea").setView(e).setNegativeButton("Cancelar",null).setPositiveButton("Guardar",(d,w)->{try{tasks.add(e.getText().toString());show(2);}catch(Exception ex){notice(ex.getMessage());}}).show();}
    private void confirm(LocalCommand c){
        String label=switch(c.type()){case "dial"->"Abrir marcador";case "timer"->"Preparar temporizador";case "alarm"->"Preparar alarma";case "draft_sms","draft_email","draft_whatsapp"->"Preparar borrador (no enviar)";case "event"->"Preparar evento";case "share"->"Abrir hoja de compartir";default->"Abrir "+c.type();};
        new AlertDialog.Builder(this).setTitle(label).setMessage(c.arg().isEmpty()?"Continuar en la aplicación de Android correspondiente.":c.arg()).setNegativeButton("Cancelar",null).setPositiveButton("Continuar",(d,w)->execute(c)).show();
    }
    private void execute(LocalCommand c){
        try{
            Intent i=switch(c.type()){
                case "settings"->new Intent(Settings.ACTION_SETTINGS);
                case "wifi"->new Intent(Settings.ACTION_WIFI_SETTINGS);
                case "bluetooth"->new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
                case "camera"->new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA);
                case "calculator"->Intent.makeMainSelectorActivity(Intent.ACTION_MAIN,Intent.CATEGORY_APP_CALCULATOR);
                case "contacts"->new Intent(Intent.ACTION_VIEW,ContactsContract.Contacts.CONTENT_URI);
                case "whatsapp"->{Intent w=getPackageManager().getLaunchIntentForPackage("com.whatsapp");if(w==null)w=getPackageManager().getLaunchIntentForPackage("com.whatsapp.w4b");if(w==null)throw new ActivityNotFoundException();yield w;}
                case "email"->Intent.makeMainSelectorActivity(Intent.ACTION_MAIN,Intent.CATEGORY_APP_EMAIL);
                case "calendar"->Intent.makeMainSelectorActivity(Intent.ACTION_MAIN,Intent.CATEGORY_APP_CALENDAR);
                case "dial"->new Intent(Intent.ACTION_DIAL,Uri.fromParts("tel",c.arg(),null));
                case "timer"->new Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH,Integer.parseInt(c.arg())).putExtra(AlarmClock.EXTRA_SKIP_UI,false);
                case "alarm"->{String[] h=c.arg().split(":");yield new Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR,Integer.parseInt(h[0])).putExtra(AlarmClock.EXTRA_MINUTES,Integer.parseInt(h[1])).putExtra(AlarmClock.EXTRA_SKIP_UI,false);}
                case "web"->new Intent(Intent.ACTION_VIEW,Uri.parse("https://www.google.com/search?q="+Uri.encode(c.arg())));
                case "maps"->new Intent(Intent.ACTION_VIEW,Uri.parse("geo:0,0?q="+Uri.encode(c.arg())));
                case "share"->Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,c.arg()),"Compartir");
                case "event"->new Intent(Intent.ACTION_INSERT,CalendarContract.Events.CONTENT_URI).putExtra(CalendarContract.Events.TITLE,c.arg());
                case "draft_email"->new Intent(Intent.ACTION_SENDTO,Uri.parse("mailto:")).putExtra(Intent.EXTRA_TEXT,c.arg());
                case "draft_sms"->new Intent(Intent.ACTION_SENDTO,Uri.parse("smsto:")).putExtra("sms_body",c.arg());
                case "draft_whatsapp"->new Intent(Intent.ACTION_SEND).setType("text/plain").setPackage("com.whatsapp").putExtra(Intent.EXTRA_TEXT,c.arg());
                default->throw new IllegalArgumentException("Acción desconocida");
            };startActivity(i);
        }catch(ActivityNotFoundException e){notice("No hay una aplicación compatible instalada.");}catch(Exception e){notice("Android no permitió abrir esta acción.");}
    }
    private EditText field(String value,String hint,boolean password){EditText x=new EditText(this);x.setTextColor(INK);x.setHintTextColor(MUTED);x.setTextSize(15);x.setHint(hint);x.setSingleLine(true);x.setPadding(dp(12),dp(10),dp(12),dp(10));x.setBackground(round(BG,12));x.setInputType(password?InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD:InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);x.setText(value);return x;}
    private void settings(){
        ScrollView sc=new ScrollView(this);LinearLayout content=column();sc.addView(content);body.addView(sc,new LinearLayout.LayoutParams(-1,-1));
        add(content,text("Tu espacio",28,INK,true),2,4);add(content,text("Personaliza cómo te acompaña Nexora.",14,MUTED,false),0,12);
        LinearLayout account=card();add(account,text("Cuenta y asistente",18,INK,true),0,5);
        add(account,text(config.paired()?(sessionVerified?"Sesión de Nexora verificada":"Cuenta vinculada · aún sin verificar"):"Sin cuenta vinculada",15,config.paired()?TEAL:MUTED,true),0,7);
        add(account,text("Nexora gestiona la conexión al motor de IA. La autorización de ChatGPT/Codex se realiza con el proveedor oficial para cada cuenta.",13,MUTED,false),0,6);
        if(!config.paired())add(account,button("Vincular mi cuenta",this::pairDialog,true),4,0);
        else{add(account,button("Comprobar mi conexión",this::checkSession,true),4,6);add(account,button("Cerrar sesión",this::disconnect,false),0,0);}
        add(content,account,0,10);
        LinearLayout c=card();add(c,text("Personalización",18,INK,true),0,6);EditText name=field(config.name(),"Nombre del asistente",false);name.setInputType(InputType.TYPE_CLASS_TEXT);add(c,text("¿Cómo quieres llamarme?",13,MUTED,false),0,5);add(c,name,0,8);
        Switch voice=new Switch(this);voice.setText("Leer respuestas en voz alta");voice.setTextColor(INK);voice.setChecked(config.speak());add(c,voice,0,8);add(c,button("Guardar preferencias",()->{config.saveProfile(name.getText().toString(),voice.isChecked());notice("Preferencias guardadas.");show(3);},true),4,0);add(content,c,0,10);
        LinearLayout privacy=card();add(privacy,text("Permisos y privacidad",18,INK,true),0,6);add(privacy,text("Las tareas se guardan en el teléfono. Solo los mensajes que envíes a la IA pasan por tu servicio. Las acciones requieren confirmación. No escuchamos en segundo plano.",14,MUTED,false),0,8);
        add(privacy,button("Asistente digital de Android",()->{try{startActivity(new Intent(Settings.ACTION_VOICE_INPUT_SETTINGS));}catch(Exception e){notice("Busca Asistente digital en Ajustes.");}},false),3,0);add(content,privacy,0,10);
        add(content,text("Nexora Assistant  •  0.2 Preview\nVersión de prueba. Vinculación necesita un servicio administrado activo. La activación por nombre y acceso a notificaciones no están habilitados.",12,MUTED,false),5,13);
    }
    private void pairDialog(){
        EditText invite=field("","Código de invitación Nexora",true);
        new AlertDialog.Builder(this).setTitle("Vincula tu asistente").setMessage("Introduce la invitación que recibiste de Nexora. No necesitas escribir una dirección ni una contraseña de ChatGPT.").setView(invite).setNegativeButton("Cancelar",null).setPositiveButton("Continuar",(d,w)->{
            try{
                ManagedInvite parsed=ManagedInvite.parse(invite.getText().toString());
                new AlertDialog.Builder(this).setTitle("Confirmar servicio").setMessage("Vas a conectar con "+parsed.origin+". Continúa solo si reconoces este servicio de Nexora.").setNegativeButton("Cancelar",null).setPositiveButton("Vincular",(dd,ww)->pair(parsed)).show();
            }catch(IllegalArgumentException e){notice(e.getMessage());}
        }).show();
    }
    private void pair(ManagedInvite invite){
        if(busy){notice("Espera a que termine la solicitud actual.");return;}busy=true;final int generation=++requestGeneration;notice("Vinculando tu cuenta…");
        worker.submit(()->{try{JSONObject response=GatewayClient.exchange(invite.origin,invite.code);String token=response.getString("token"),model=response.getString("agent");if(token.length()<32)throw new IllegalStateException();
            runOnUiThread(()->{if(isDestroyed()||generation!=requestGeneration)return;try{config.save(invite.origin,model,config.name(),token,config.speak());config.markManaged();sessionVerified=false;busy=false;history.clear();notice("Vinculación guardada.");show(0);}catch(Exception e){busy=false;notice("No se pudo guardar la sesión de forma segura.");}});
        }catch(Exception e){runOnUiThread(()->{if(isDestroyed()||generation!=requestGeneration)return;busy=false;notice(e instanceof java.io.IOException?e.getMessage():"No se pudo vincular la cuenta.");});}});
    }
    private void checkSession(){if(busy||!config.paired())return;busy=true;final int generation=++requestGeneration;worker.submit(()->{try{JSONObject data=GatewayClient.health(config.origin(),config.token());if(!data.optBoolean("ready"))throw new java.io.IOException();
        runOnUiThread(()->{if(isDestroyed()||generation!=requestGeneration)return;busy=false;sessionVerified=true;notice("Sesión Nexora verificada. El proveedor se comprueba al conversar.");show(3);});
        }catch(Exception e){runOnUiThread(()->{if(isDestroyed()||generation!=requestGeneration)return;busy=false;sessionVerified=false;notice("No se pudo verificar. Comprueba tu conexión.");show(3);});}});
    }
    private void disconnect(){new AlertDialog.Builder(this).setTitle("Cerrar sesión").setMessage("Se eliminarán la sesión y conversación de este teléfono. Tus tareas locales se conservan.").setNegativeButton("Cancelar",null).setPositiveButton("Cerrar sesión",(d,w)->{
        if(busy){notice("Espera a que termine la solicitud actual.");return;}
        if(!config.managed()){clearSession();return;}
        busy=true;final int generation=++requestGeneration;worker.submit(()->{try{GatewayClient.revoke(config.origin(),config.token());runOnUiThread(()->{if(!isDestroyed()&&generation==requestGeneration)clearSession();});}
        catch(Exception e){runOnUiThread(()->{if(isDestroyed()||generation!=requestGeneration)return;busy=false;new AlertDialog.Builder(this).setTitle("No se pudo revocar en el servidor").setMessage("Puedes borrar la sesión local, pero el acceso del servidor puede seguir vigente hasta que expire.").setNegativeButton("Cancelar",null).setPositiveButton("Borrar localmente",(x,y)->clearSession()).show();});}});
    }).show();}
    private void clearSession(){requestGeneration++;busy=false;sessionVerified=false;config.disconnect();history.clear();if(tts!=null)tts.stop();show(3);}
    private void notice(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    @Override protected void onDestroy(){requestGeneration++;worker.shutdownNow();if(tts!=null)tts.shutdown();super.onDestroy();}
}
