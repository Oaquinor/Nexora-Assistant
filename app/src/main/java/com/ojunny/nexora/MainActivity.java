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
    private static final int BG=0xff10172b,PANEL=0xff1d2942,MUTED=0xffa9b7d0,INK=0xfff7f8ff,ACCENT=0xffa5b4fc,TEAL=0xff5eead4,SEND=91;
    private SecureConfig config; private LinearLayout root,body,chatRows; private ScrollView chatScroll;
    private EditText input; private TextView connection; private Button send;
    private final ArrayList<Message> history=new ArrayList<>();
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private TextToSpeech tts; private boolean ttsReady=false,busy=false; private int screen=0,requestGeneration=0;
    private static final class Message { private final String role,text; Message(String r,String t){role=r;text=t;} String role(){return role;} String text(){return text;} }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);config=new SecureConfig(this);
        tts=new TextToSpeech(this,status->{if(status==TextToSpeech.SUCCESS){ttsReady=true;tts.setLanguage(new Locale("es","DO"));}});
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
        screen=target;root=column();root.setBackgroundColor(BG);root.setPadding(dp(16),dp(12),dp(16),dp(10));
        root.setOnApplyWindowInsetsListener((v,i)->{
            if(Build.VERSION.SDK_INT>=30){android.graphics.Insets bars=i.getInsets(WindowInsets.Type.systemBars());root.setPadding(dp(16)+bars.left,dp(12)+bars.top,dp(16)+bars.right,dp(10)+Math.max(bars.bottom,i.getInsets(WindowInsets.Type.ime()).bottom));}
            return i;
        });
        LinearLayout header=row();TextView logo=text("N",26,TEAL,true);logo.setGravity(Gravity.CENTER);logo.setBackground(round(PANEL,15));header.addView(logo,new LinearLayout.LayoutParams(dp(52),dp(52)));
        LinearLayout titles=column();titles.setPadding(dp(12),0,0,0);titles.addView(text(config.name(),24,INK,true));titles.addView(text("TU INTELIGENCIA, CONECTADA",10,MUTED,true));header.addView(titles,new LinearLayout.LayoutParams(0,-2,1));
        add(root,header,0,12);
        connection=text(config.origin().isEmpty()?"●  Sin conexión · acciones locales disponibles":"●  Conexión guardada · comprueba al enviar",12,config.origin().isEmpty()?MUTED:TEAL,true);add(root,connection,0,12);
        body=column();root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        if(target==0)chat();else if(target==1)actions();else settings();
        LinearLayout nav=row();String[] tabs={"Asistente","Acciones","Conexión"};
        for(int k=0;k<3;k++){final int n=k;Button b=button(tabs[k],()->show(n),k==target);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(50),1);p.setMargins(dp(3),0,dp(3),0);nav.addView(b,p);}
        add(root,nav,8,0);setContentView(root);root.requestApplyInsets();
    }
    private void chat(){
        chatScroll=new ScrollView(this);chatScroll.setFillViewport(true);chatRows=column();chatScroll.addView(chatRows);body.addView(chatScroll,new LinearLayout.LayoutParams(-1,0,1));
        if(history.isEmpty()){
            LinearLayout intro=card();TextView orb=text("✦",55,ACCENT,true);orb.setGravity(Gravity.CENTER);add(intro,orb,5,5);
            TextView welcome=text("¿Qué hacemos hoy?",25,INK,true);welcome.setGravity(Gravity.CENTER);add(intro,welcome,2,4);
            TextView subtitle=text("Habla conmigo, consulta tu agente o ejecuta una acción del teléfono.",15,MUTED,false);subtitle.setGravity(Gravity.CENTER);add(intro,subtitle,6,12);
            add(intro,button("Abrir acciones rápidas",()->show(1),false),4,0);add(chatRows,intro,0,10);
            if(config.origin().isEmpty())add(chatRows,button("Configurar OpenClaw",()->show(2),true),4,8);
        }else for(Message m:history)addBubble(m);
        LinearLayout composer=row();input=new EditText(this);input.setTextColor(INK);input.setHintTextColor(MUTED);input.setHint("Escribe o dicta…");input.setTextSize(16);input.setMaxLines(4);input.setPadding(dp(14),dp(11),dp(14),dp(11));input.setBackground(round(PANEL,18));composer.addView(input,new LinearLayout.LayoutParams(0,-2,1));
        Button mic=button("🎙",this::listen,false);mic.setContentDescription("Dictar comando por voz");LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(dp(52),dp(52));mp.leftMargin=dp(7);composer.addView(mic,mp);
        send=button(busy?"…":"➜",this::submit,true);send.setContentDescription("Enviar mensaje");send.setEnabled(!busy);LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(dp(52),dp(52));sp.leftMargin=dp(7);composer.addView(send,sp);add(body,composer,10,0);
        add(body,button("Nueva conversación",()->{requestGeneration++;history.clear();busy=false;if(tts!=null)tts.stop();show(0);},false),6,0);
        scroll();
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
        LocalCommand cmd=LocalCommand.parse(s);
        append(cmd==null?"user":"local",s);
        if(cmd!=null){confirm(cmd);return;}
        if(config.origin().isEmpty()){append("status","Conecta primero tu agente OpenClaw en la pestaña Conexión. Puedes usar las acciones locales sin servidor.");return;}
        busy=true;show(0);connection.setText("●  Consultando tu agente…");
        final int request=++requestGeneration;final String origin=config.origin();final String model=config.model();
        JSONArray messages=new JSONArray();
        int start=Math.max(0,history.size()-20);
        try{for(int k=start;k<history.size();k++){Message m=history.get(k);if(m.role().equals("user")||m.role().equals("assistant"))messages.put(new JSONObject().put("role",m.role()).put("content",m.text()));}}
        catch(JSONException e){busy=false;append("status","No pude preparar el mensaje.");return;}
        worker.submit(()->{
            try{String answer=GatewayClient.chat(origin,config.token(),model,messages);
                runOnUiThread(()->{if(request!=requestGeneration||isDestroyed())return;busy=false;append("assistant",answer);if(ttsReady&&config.speak()&&tts!=null)tts.speak(answer,TextToSpeech.QUEUE_FLUSH,null,"answer-"+request);});
            }catch(Exception e){runOnUiThread(()->{if(request!=requestGeneration||isDestroyed())return;busy=false;append("status","No fue posible conectar. "+(e instanceof java.io.IOException?e.getMessage():"Revisa la configuración del servidor."));});}
        });
    }
    private void listen(){
        Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE,"es-DO").putExtra(RecognizerIntent.EXTRA_PROMPT,"Habla con "+config.name());
        try{startActivityForResult(i,SEND);}catch(ActivityNotFoundException e){notice("Este dispositivo no tiene un reconocedor de voz disponible.");}
    }
    @Override protected void onActivityResult(int r,int code,Intent data){super.onActivityResult(r,code,data);if(r==SEND&&code==RESULT_OK&&data!=null){ArrayList<String> words=data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);if(words!=null&&!words.isEmpty()){if(screen!=0)show(0);input.setText(words.get(0));input.setSelection(input.length());}}}
    private void actions(){
        ScrollView sc=new ScrollView(this);LinearLayout content=column();sc.addView(content);body.addView(sc,new LinearLayout.LayoutParams(-1,-1));
        add(content,text("Control de tu teléfono",23,INK,true),2,6);add(content,text("No necesitas conectarte al servidor. Nexora te muestra la acción y tú decides.",14,MUTED,false),0,12);
        String[][] quick={{"Sistema","Ajustes","Abre ajustes","Wi-Fi","Abre wifi","Bluetooth","Abre bluetooth"},{"Comunicación","WhatsApp","Abre whatsapp","Correo","Abre correo","Contactos","Abre contactos"},{"Productividad","Cámara","Abre cámara","Calculadora","Abre calculadora","Calendario","Abre calendario"},{"Ejemplos por voz","Temporizador 5 min","Pon un temporizador de 5 minutos","Alarma 07:30","Alarma a las 07:30","Mapa","Navega a Santo Domingo"}};
        for(String[] g:quick){LinearLayout c=card();add(c,text(g[0],15,TEAL,true),0,5);for(int n=1;n<g.length;n+=2){String command=g[n+1];add(c,button(g[n],()->{LocalCommand lc=LocalCommand.parse(command);if(lc!=null)confirm(lc);},false),5,0);}add(content,c,0,9);}
        add(content,text("También: «marca 809…», «busca…», «comparte…», «crea evento…», «redacta correo…», «redacta mensaje…», «envía por WhatsApp…». Los borradores se abren para que los revises; Nexora no envía mensajes ni realiza llamadas silenciosamente.",14,MUTED,false),5,15);
    }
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
        add(content,text("Tu conexión privada",23,INK,true),2,6);add(content,text("Usa un servidor Nexora Bridge conectado a OpenClaw. El inicio de sesión de ChatGPT ocurre en OpenClaw, no dentro de Nexora.",14,MUTED,false),0,12);
        LinearLayout c=card();EditText host=field(config.origin(),"https://tu-servidor.example",false),model=field(config.model(),"openclaw/default",false),token=field("","Token de Nexora Bridge",true),name=field(config.name(),"Nombre del asistente",false);
        name.setInputType(InputType.TYPE_CLASS_TEXT);model.setInputType(InputType.TYPE_CLASS_TEXT);
        add(c,text("Servidor HTTPS",13,TEAL,true),0,5);add(c,host,0,10);add(c,text("Agente / modelo",13,TEAL,true),0,5);add(c,model,0,10);add(c,text("Token de conexión",13,TEAL,true),0,5);add(c,token,0,6);
        add(c,text(config.origin().isEmpty()?"Guárdalo en el llavero cifrado de Android.":"Deja el token vacío para conservar el actual si no cambias de servidor.",12,MUTED,false),0,10);
        add(c,text("Nombre personalizado",13,TEAL,true),0,5);add(c,name,0,10);
        Switch voice=new Switch(this);voice.setText("Leer las respuestas en voz alta");voice.setTextColor(INK);voice.setChecked(config.speak());add(c,voice,4,8);
        add(c,button("Guardar conexión",()->{try{String u=Endpoint.parse(host.getText().toString()).toString();String t=token.getText().toString().trim();if(t.isEmpty()&&u.equals(config.origin()))t=config.token();config.save(u,model.getText().toString(),name.getText().toString(),t,voice.isChecked());requestGeneration++;busy=false;history.clear();notice("Configuración cifrada guardada.");show(0);}catch(Exception e){notice(e instanceof IllegalArgumentException?e.getMessage():"No se pudo guardar la conexión.");}},true),8,2);
        add(content,c,0,12);
        LinearLayout security=card();add(security,text("Privacidad y acceso",16,TEAL,true),0,5);
        add(security,text("El token se guarda cifrado en Android Keystore. La conversación se conserva en memoria durante la sesión. El servidor recibe únicamente los mensajes que envías; las acciones locales nunca se ejecutan a partir de las respuestas de IA.",14,MUTED,false),0,10);
        add(security,button("Guía de inicio de sesión OpenClaw",()->startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://docs.openclaw.ai/providers/openai/setup"))),false),4,3);
        add(security,button("Abrir ajustes de asistente de Android",()->{try{startActivity(new Intent(Settings.ACTION_VOICE_INPUT_SETTINGS));}catch(Exception e){notice("Busca Asistente digital en Ajustes.");}},false),4,3);
        add(security,button("Desconectar y borrar configuración",()->new AlertDialog.Builder(this).setTitle("Desconectar Nexora").setMessage("Se borrará el token y la conversación de esta aplicación. No se cerrará la sesión de OpenClaw.").setNegativeButton("Cancelar",null).setPositiveButton("Desconectar",(d,w)->{requestGeneration++;busy=false;config.disconnect();history.clear();if(tts!=null)tts.stop();show(0);}).show(),false),4,0);
        add(content,security,0,10);add(content,text("Nexora 0.1.0 alpha · No escucha permanentemente. La activación por palabra personalizada y el control de pantallas de otras aplicaciones no están incluidos en esta versión.",12,MUTED,false),4,12);
    }
    private void notice(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    @Override protected void onDestroy(){requestGeneration++;worker.shutdownNow();if(tts!=null)tts.shutdown();super.onDestroy();}
}
