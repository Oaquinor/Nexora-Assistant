package com.ojunny.nexora;

import android.app.*;
import android.os.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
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
    private static final int SEND=91;
    private ThemeMode themeMode=ThemeMode.SYSTEM;
    private DesignPolicy.Palette palette;
    private int BG,PANEL,MUTED,INK,ACCENT,TEAL;
    private boolean darkAppearance;
    private boolean systemDark(){return (getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;}
    private void loadAppearance(boolean first){
        themeMode=ThemeMode.parse(getSharedPreferences("appearance",MODE_PRIVATE).getString("mode","SYSTEM"));
        boolean dark=themeMode.dark(systemDark());
        if(!first&&palette!=null&&dark==darkAppearance)return;
        darkAppearance=dark;palette=DesignPolicy.palette(dark);
        BG=palette.bg();PANEL=palette.panel();MUTED=palette.muted();INK=palette.ink();ACCENT=palette.accent();TEAL=palette.teal();
        int style=dark?R.style.NexoraDark:R.style.NexoraLight;
        setTheme(style);
        if(!first){
            android.content.res.Resources.Theme clean=getResources().newTheme();clean.applyStyle(style,true);getTheme().setTo(clean);
            updateSystemBars();
        }
    }
    private void updateSystemBars(){
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        View decor=getWindow().getDecorView();
        // The window controller does not exist before the decor view has attached.
        // Calling PhoneWindow.getInsetsController during initial onCreate can crash.
        if(Build.VERSION.SDK_INT>=30){
            WindowInsetsController controller=decor.getWindowInsetsController();
            if(controller!=null){int mask=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(darkAppearance?0:mask,mask);return;}
        }
        int mask=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        decor.setSystemUiVisibility((decor.getSystemUiVisibility()&~mask)|(darkAppearance?0:mask));
    }
    private void selectTheme(ThemeMode mode){
        if(busy||chatRunning()||catalogLoading){notice("Espera a que termine la solicitud actual.");return;}
        if(!getSharedPreferences("appearance",MODE_PRIVATE).edit().putString("mode",mode.name()).commit()){notice("No se guardó el tema.");return;}
        loadAppearance(false);show(4);
    }
    private JSONArray modelCatalog=new JSONArray(); private boolean catalogLoading=false; private String catalogStatus="",lastRoute="";
    private RoutineStore routines; private RoutinePolicy.Run routineRun; private RoutineStore.Routine runningRoutine; private String runResult="";
    private ReminderManager reminders; private ProactiveStore proactive; private String pendingReminderId; private long pendingReminderAt; private int pendingFollowInterval,pendingFollowRepeats;private boolean pendingAlertOptIn;
    private ChatGptAccounts direct; private volatile ChatGptLogin login; private volatile boolean directMode; private boolean configuredManaged(){return !BuildConfig.NEXORA_MANAGED_ORIGIN.isEmpty();}
    private ManagedSession.State managedState=ManagedSession.State.CHECKING;
    private String verifiedManagedAccount="";private long managedUntil;private boolean checkingManaged;
    private final android.os.Handler managedTimer=new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean managedBound(){return !directMode&&config.paired()&&(!configuredManaged()||BuildConfig.NEXORA_MANAGED_ORIGIN.equals(config.origin()))&&getPreferences(MODE_PRIVATE).getBoolean("prefer_managed",true);}
    private boolean managedSelected(){return managedBound()&&(!configuredManaged()||managedState==ManagedSession.State.READY&&!verifiedManagedAccount.isEmpty()&&android.os.SystemClock.elapsedRealtime()<managedUntil);}
    private String managedStateLabel(){return ManagedSession.label(managedState,BuildConfig.NEXORA_PRIVATE_PILOT);}
    private String managedAction(){return managedState==ManagedSession.State.EXPIRED?"Volver a conectar":managedState==ManagedSession.State.READY?"Renovar sesión Nexora":"Verificar conexión";}
    private void managedActionClicked(){if(managedState==ManagedSession.State.EXPIRED||managedState==ManagedSession.State.READY)startManagedLogin();else verifyManagedSession();}
    private void applyManagedState(ManagedSession.State state,ManagedSession.Verified valid){
        managedTimer.removeCallbacksAndMessages(null);managedState=state;verifiedManagedAccount=valid==null?"":valid.accountId();
        managedUntil=valid==null?0:android.os.SystemClock.elapsedRealtime()+valid.remainingSeconds()*1000L;
        sessionVerified=valid!=null;
        if(valid==null){draftEpoch++;modelCatalog=new JSONArray();lastRoute="";clearDelegation();if(automations.contextual())automations.stop();}
        String scope=currentScope();if(!scope.equals(chatScope)){if(chatRunning())cancelChat();pendingCommand=null;pendingChatReminder=null;reminderClarification=null;awaitingChatPermission=false;if(input!=null)input.setText("");chatDraft="";loadConversation();}
        if(root!=null)show(screen);
        if(valid!=null){final long ends=managedUntil;managedTimer.postDelayed(()->{if(!isDestroyed()&&managedUntil==ends&&managedBound()&&!managedSelected()){if(chatRunning())cancelChat();applyManagedState(ManagedSession.State.EXPIRED,null);}},valid.remainingSeconds()*1000L+50);}
    }
    private void verifyManagedSession(){
        if(!configuredManaged()||!managedBound()||checkingManaged||busy||catalogLoading)return;
        checkingManaged=true;final String origin=config.origin(),stamp=config.sessionStamp();
        if(!managedSelected())applyManagedState(ManagedSession.State.CHECKING,null);
        worker.submit(()->{ManagedSession.Verified details=null;ManagedSession.State state=ManagedSession.State.OFFLINE;
            try{details=GatewayClient.sessionStatus(origin,config.token());state=ManagedSession.State.READY;}
            catch(ManagedSession.AccessException ex){state=ex.state;}catch(Exception ignored){}
            final ManagedSession.Verified result=details;final ManagedSession.State resolution=state;
            runOnUiThread(()->{checkingManaged=false;if(isDestroyed()||!managedBound()||!origin.equals(config.origin())||!stamp.equals(config.sessionStamp())||managedLogin!=null)return;
                if(result!=null)try{
                    String prior=config.savedAccountId();if(!prior.isEmpty()&&!prior.equals(result.accountId()))throw new IllegalStateException("Cuenta distinta");
                    if(prior.isEmpty()){
                        String legacy=ConversationVault.scope("openclaw",origin+"|"+stamp),target=ManagedSession.scope(origin,result.accountId());
                        vault.migrateVerified(legacy,target);config.bindVerifiedAccount(result.accountId());
                    }
                }catch(Exception ex){applyManagedState(ManagedSession.State.FORBIDDEN,null);return;}
                applyManagedState(resolution,result);
            });
        });
    }
    private String loginButton(){return BuildConfig.NEXORA_PRIVATE_PILOT?"Conectar con mi PC":"Continuar con ChatGPT";}
    private String managedLabel(){return configuredManaged()?"Nexora · servicio administrado":"OpenClaw · servicio privado";} private SecureConfig config; private TaskStore tasks; private AutomationStore automations; private boolean pendingTorch,pendingTorchChat; private boolean sessionVerified=false; private LinearLayout root,body,chatRows; private ScrollView chatScroll;
    private EditText input; private TextView connection; private View send,conversationReset,conversationFooter; private String chatDraft="";
    private Conversation history=new Conversation();private ConversationVault vault;private String chatScope="",partialText="";private TextView streamingText;
    private ConversationRequest chatRequest,providerProbe,managedLogin;private String probeScope="",probeStatus="";private long probeCheckedAt;private LocalCommand pendingCommand;private SpanishClarification.Draft pendingChatReminder,reminderClarification;
    private boolean awaitingChatPermission,historyWarning,delegationMode;
    private List<DeviceCalendar.Calendar> deviceCalendars=Collections.emptyList();
    private DeviceCalendar.Calendar selectedCalendar;private DeviceCalendar.Agenda localAgenda;
    private boolean calendarLoading,calendarToday;private String calendarStatus="";private int calendarEpoch;
    private void clearCalendar(){calendarEpoch++;calendarLoading=false;deviceCalendars=Collections.emptyList();selectedCalendar=null;localAgenda=null;calendarStatus="";}

    private DelegationPlan pendingDelegation;private String delegationClarification="";private Button delegationToggle;
    private void clearDelegation(){pendingDelegation=null;delegationClarification="";delegationMode=false;}
    private boolean chatRunning(){return chatRequest!=null;}
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private TextToSpeech tts; private boolean ttsReady=false,busy=false,drafting=false; private int screen=0; private volatile int requestGeneration=0; private volatile int draftEpoch=0;
    @Override public void onCreate(Bundle state){
        loadAppearance(true);super.onCreate(state);if(Build.VERSION.SDK_INT>=30)getWindow().setDecorFitsSystemWindows(false);config=new SecureConfig(this);direct=new ChatGptAccounts(this);directMode=!configuredManaged()&&direct.signedIn()&&!getPreferences(MODE_PRIVATE).getBoolean("prefer_managed",false);tasks=new TaskStore(this);automations=new AutomationStore(this);routines=new RoutineStore(this);registerShortcuts();reminders=new ReminderManager(this);proactive=new ProactiveStore(this);reminders.restore();vault=new ConversationVault(this);loadConversation();
        tts=new TextToSpeech(this,status->{if(status==TextToSpeech.SUCCESS&&tts!=null){ttsReady=true;tts.setLanguage(new Locale("es","DO"));}});
        show(ReminderManager.OPEN.equals(getIntent().getAction())?2:ProactiveAlertManager.OPEN.equals(getIntent().getAction())?8:ContextReviewNotice.OPEN.equals(getIntent().getAction())?5:"com.ojunny.nexora.OPEN_ROUTINES".equals(getIntent().getAction())?7:0);
        if(Intent.ACTION_ASSIST.equals(getIntent().getAction()))root.post(this::listen);
    }
    @Override protected void onResume(){super.onResume();if(configuredManaged()&&managedBound()&&!busy)verifyManagedSession();if(automations.inboxEnabled()&&!notificationAccess()){automations.setInboxEnabled(false);NotificationInboxService.clear();proactive.setAlerts(false);}if(screen==9&&root!=null){if(!DeviceCalendar.allowed(this))clearCalendar();show(9);}else if(root!=null&&(screen==2||screen==7||screen==8)){if(screen==2||screen==8)reminders.restore();show(screen);}else if(root!=null&&(screen==1||screen==3||screen==4||screen==5)){if(automations.inboxEnabled()&&!notificationAccess()){automations.setInboxEnabled(false);NotificationInboxService.clear();}else if(automations.inboxEnabled())NotificationInboxService.refreshActive();show(screen);}}
    @Override protected void onStop(){draftEpoch++;if(screen==9)clearCalendar();if(routineRun!=null&&routineRun.active()){routineRun.stop();runResult="Rutina detenida al dejar Nexora en segundo plano.";}super.onStop();}
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);if(ContextReviewNotice.OPEN.equals(intent.getAction())){show(5);return;}if(ProactiveAlertManager.OPEN.equals(intent.getAction())){show(8);return;}if("com.ojunny.nexora.OPEN_ROUTINES".equals(intent.getAction())){show(7);return;}if(ReminderManager.OPEN.equals(intent.getAction())){show(2);return;}if(Intent.ACTION_ASSIST.equals(intent.getAction())){show(0);root.post(this::listen);}}
    @Override public void onConfigurationChanged(Configuration next){super.onConfigurationChanged(next);loadAppearance(false);if(root!=null)show(screen);}
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private int windowWidth(){return getResources().getConfiguration().screenWidthDp;}
    private int pageWidth(){return DesignPolicy.contentWidth(windowWidth()-2*DesignPolicy.margin(windowWidth()));}
    private float fontScale(){return getResources().getConfiguration().fontScale;}
    private GradientDrawable round(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private GradientDrawable outline(int color,int radius,int stroke){GradientDrawable d=round(color,radius);d.setStroke(Math.max(1,dp(1)),stroke);return d;}
    private Drawable ripple(int fill,int radius,int stroke){GradientDrawable shape=stroke==0?round(fill,radius):outline(fill,radius,stroke);return new RippleDrawable(ColorStateList.valueOf(palette.ripple()),shape,round(0xffffffff,radius));}
    private LinearLayout column(){LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.VERTICAL);return v;}
    private LinearLayout row(){LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.HORIZONTAL);v.setGravity(Gravity.CENTER_VERTICAL);return v;}
    private Typeface typeface(int weight){Typeface base=Typeface.create("sans-serif",Typeface.NORMAL);return Build.VERSION.SDK_INT>=28?Typeface.create(base,weight,false):Typeface.create(weight>=600?"sans-serif-medium":"sans-serif",weight>=700?Typeface.BOLD:Typeface.NORMAL);}
    private TextView text(String s,int sp,int color,boolean bold){
        TextView v=new TextView(this);v.setText(s);v.setTextSize(sp);v.setTextColor(color);v.setTypeface(typeface(bold?(sp>=25?650:570):400));
        v.setIncludeFontPadding(false);v.setLineSpacing(dp(sp>=24?2:3),1f);if(bold&&sp>=25)v.setLetterSpacing(-.025f);else if(bold&&sp<=12)v.setLetterSpacing(.045f);return v;
    }
    private void add(LinearLayout parent,View v,int top,int bottom){LinearLayout.LayoutParams l=new LinearLayout.LayoutParams(-1,-2);l.topMargin=dp(top);l.bottomMargin=dp(bottom);parent.addView(v,l);}
    private Button button(String label,Runnable action,boolean primary){
        Button b=new Button(this);b.setAllCaps(false);b.setText(label);int fg=primary?palette.accentInk():INK;
        b.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},new int[]{MUTED,fg}));
        b.setTextSize(14);b.setTypeface(typeface(550));b.setGravity(Gravity.CENTER);b.setIncludeFontPadding(false);
        b.setMinWidth(0);b.setMinHeight(dp(DesignPolicy.TOUCH_MIN));b.setMinimumHeight(dp(DesignPolicy.TOUCH_MIN));
        b.setPadding(dp(12),dp(10),dp(12),dp(10));b.setStateListAnimator(null);b.setElevation(0);
        b.setBackground(ripple(primary?TEAL:palette.panelAlt(),15,primary?0:palette.border()));
        b.setOnClickListener(v->action.run());return b;
    }
    private Button quickButton(String label,String glyph,Runnable action){
        Button b=button(label,action,false);b.setTextSize(13);
        NexoraGlyph icon=new NexoraGlyph(glyph,TEAL);icon.setBounds(0,0,dp(18),dp(18));b.setCompoundDrawablesRelative(icon,null,null,null);
        b.setCompoundDrawablePadding(dp(6));b.setGravity(Gravity.CENTER);return b;
    }
    private ImageButton iconButton(String glyph,String desc,Runnable action,boolean primary){
        ImageButton b=new ImageButton(this);b.setImageDrawable(new NexoraGlyph(glyph,primary?palette.accentInk():INK));b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        b.setPadding(dp(12),dp(12),dp(12),dp(12));b.setBackground(ripple(primary?TEAL:PANEL,24,primary?0:palette.border()));b.setContentDescription(desc);
        b.setMinimumWidth(dp(48));b.setMinimumHeight(dp(48));b.setStateListAnimator(null);b.setElevation(0);b.setOnClickListener(v->action.run());return b;
    }
    private LinearLayout card(){LinearLayout c=column();c.setBackground(outline(PANEL,18,palette.border()));c.setPadding(dp(14),dp(13),dp(14),dp(13));c.setElevation(dp(1));return c;}
    private ScrollView pageScroll(){ScrollView sc=new ScrollView(this);sc.setClipToPadding(false);sc.setPadding(0,0,0,dp(14));sc.setVerticalScrollBarEnabled(true);sc.setScrollbarFadingEnabled(true);return sc;}
    private LinearLayout boundedColumn(){
        LinearLayout v=new LinearLayout(this){
            @Override protected void onMeasure(int width,int height){int available=View.MeasureSpec.getSize(width);int limit=dp(DesignPolicy.MAX_CONTENT);super.onMeasure(View.MeasureSpec.makeMeasureSpec(Math.min(available,limit),View.MeasureSpec.EXACTLY),height);}
        };v.setOrientation(LinearLayout.VERTICAL);return v;
    }
    private void show(int target){
        boolean restoreFocus=screen==0&&target==0&&input!=null&&input.hasFocus();
        if(screen==0&&input!=null)chatDraft=input.getText().toString();input=null;conversationReset=null;conversationFooter=null;
        if(screen==5&&target!=5)draftEpoch++;
        if(screen==9&&target!=9){clearCalendar();calendarToday=false;}
        if(screen==0&&target!=0&&delegationMode&&chatRunning()){cancelChat();clearDelegation();}
        if(screen==0&&target!=0&&(pendingCommand!=null||pendingChatReminder!=null||reminderClarification!=null||pendingDelegation!=null||!delegationClarification.isEmpty())){pendingCommand=null;pendingChatReminder=null;reminderClarification=null;awaitingChatPermission=false;clearDelegation();history.settle("cancelled","Acción cancelada al salir de la conversación. No se ejecutó.");persistConversation();}
        if(screen==0&&target!=0)clearDelegation();
        if(target!=7&&routineRun!=null&&routineRun.active()){routineRun.stop();runResult="Rutina detenida al salir. Los pasos completados se conservan.";}
        screen=target;final LinearLayout outer=column();root=outer;outer.setGravity(Gravity.CENTER_HORIZONTAL);outer.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{palette.top(),BG,BG}));
        int margin=DesignPolicy.margin(windowWidth());outer.setPadding(dp(margin),dp(8),dp(margin),dp(6));
        LinearLayout shell=boundedColumn();outer.addView(shell,new LinearLayout.LayoutParams(-1,-1));
        LinearLayout header=row();ImageView logo=new ImageView(this);logo.setImageResource(R.drawable.ic_nexora);logo.setScaleType(ImageView.ScaleType.FIT_CENTER);logo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);header.addView(logo,new LinearLayout.LayoutParams(dp(42),dp(42)));
        LinearLayout titles=column();titles.setPadding(dp(10),0,dp(5),0);TextView brand=text("NEXORA",19,INK,true);brand.setLetterSpacing(.075f);titles.addView(brand);
        connection=text(connectionLabel(),12,(directMode&&direct.plan()||sessionVerified)?TEAL:MUTED,false);add(titles,connection,3,0);header.addView(titles,new LinearLayout.LayoutParams(0,-2,1));
        ImageButton profile=iconButton("profile","Abrir perfil",()->show(4),false);header.addView(profile,new LinearLayout.LayoutParams(dp(48),dp(48)));
        add(shell,header,0,10);View divider=new View(this);divider.setBackgroundColor(palette.border());shell.addView(divider,new LinearLayout.LayoutParams(-1,Math.max(1,dp(1))));
        body=column();body.setPadding(0,dp(8),0,0);shell.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        if(target==0)chat();else if(target==1)actions();else if(target==2)taskPage();else if(target==3)connections();else if(target==4)settings();else if(target==6)modelPanel();else if(target==7)routinePage();else if(target==8)proactivePage();else if(target==9)calendarPage();else inbox();
        LinearLayout nav=row();nav.setBackground(outline(PANEL,24,palette.border()));nav.setPadding(dp(3),dp(3),dp(3),dp(3));
        String[] tabs={"Inicio","Flujos","Mi día","Conexiones"},glyphs={"home","flows","day","connections"};
        for(int k=0;k<4;k++){
            final int n=k;boolean selected=k==target||(k==1&&(target==5||target==7))||(k==3&&(target==4||target==6))||(k==2&&(target==8||target==9));
            LinearLayout tab=column();tab.setGravity(Gravity.CENTER);tab.setMinimumHeight(dp(52));tab.setPadding(0,dp(3),0,dp(3));tab.setBackground(ripple(0x00000000,18,0));
            FrameLayout pill=new FrameLayout(this);if(selected)pill.setBackground(round(palette.tint(),16));
            ImageView icon=new ImageView(this);icon.setImageDrawable(new NexoraGlyph(glyphs[k],selected?TEAL:MUTED));icon.setScaleType(ImageView.ScaleType.FIT_CENTER);icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            FrameLayout.LayoutParams ip=new FrameLayout.LayoutParams(dp(24),dp(24),Gravity.CENTER);pill.addView(icon,ip);tab.addView(pill,new LinearLayout.LayoutParams(dp(48),dp(30)));
            TextView caption=text(DesignPolicy.dockCaption(tabs[k],windowWidth(),fontScale()),11,selected?TEAL:MUTED,selected);caption.setMaxLines(1);caption.setEllipsize(android.text.TextUtils.TruncateAt.END);caption.setGravity(Gravity.CENTER);caption.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);tab.addView(caption,new LinearLayout.LayoutParams(-1,-2));
            tab.setContentDescription(tabs[k]);tab.setSelected(selected);tab.setFocusable(true);tab.setClickable(true);tab.setOnClickListener(v->show(n));
            tab.setAccessibilityDelegate(new View.AccessibilityDelegate(){@Override public void onInitializeAccessibilityNodeInfo(View host,android.view.accessibility.AccessibilityNodeInfo info){super.onInitializeAccessibilityNodeInfo(host,info);info.setClassName(android.widget.Button.class.getName());info.setSelected(selected);}});
            nav.addView(tab,new LinearLayout.LayoutParams(0,-2,1));
        }
        add(shell,nav,6,0);
        outer.setOnApplyWindowInsetsListener((v,i)->{
            if(Build.VERSION.SDK_INT>=30){android.graphics.Insets bars=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());android.graphics.Insets ime=i.getInsets(WindowInsets.Type.ime());
                boolean typing=i.isVisible(WindowInsets.Type.ime());outer.setPadding(dp(margin)+bars.left,dp(8)+bars.top,dp(margin)+bars.right,dp(6)+Math.max(bars.bottom,ime.bottom));nav.setVisibility(typing?View.GONE:View.VISIBLE);if(conversationFooter!=null)conversationFooter.setVisibility(typing?View.GONE:View.VISIBLE);}
            return i;
        });
        setContentView(outer);updateSystemBars();outer.post(()->{if(root==outer&&!isDestroyed())updateSystemBars();});outer.requestApplyInsets();
        if(target==0&&restoreFocus&&input!=null){input.requestFocus();input.setSelection(input.length());}
    }
    private String connectionLabel(){
        if(chatRunning())return "● "+(partialText.isEmpty()?"Consultando…":"Recibiendo respuesta…");
        if(directMode)return direct.plan()?sessionVerified?"● ChatGPT · respuesta comprobada":"● ChatGPT · plan autorizado":"● ChatGPT · solo identidad";
        if(configuredManaged()&&managedBound())return "● "+switch(managedState){case READY->"Sesión Nexora verificada";case CHECKING->"Verificando sesión…";case EXPIRED->"Sesión requiere renovación";case OFFLINE->BuildConfig.NEXORA_PRIVATE_PILOT?"PC sin conexión":"Servicio sin conexión";case FORBIDDEN->"Acceso privado no confirmado";};
        return managedSelected()?(sessionVerified?"● "+(configuredManaged()?"Nexora":"OpenClaw")+" · sesión verificada":"● "+(configuredManaged()?"Nexora":"OpenClaw")+" · por verificar"):"● Modo local · sin cuenta";
    }
    private void chat(){
        chatScroll=pageScroll();chatScroll.setFillViewport(true);chatRows=column();chatScroll.addView(chatRows);body.addView(chatScroll,new LinearLayout.LayoutParams(-1,0,1));
        chatDraft=chatDraft==null?"":chatDraft;
        LinearLayout composer=row();composer.setGravity(Gravity.BOTTOM);input=new EditText(this);input.setTextColor(INK);input.setHintTextColor(MUTED);input.setHint(delegationMode?"Describe el encargo…":"Pide algo a "+config.name()+"…");input.setContentDescription("Escribe un mensaje");input.setTextSize(16);input.setTypeface(typeface(400));input.setMaxLines(4);input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES|InputType.TYPE_TEXT_FLAG_MULTI_LINE);input.setPadding(dp(14),dp(11),dp(14),dp(11));input.setMinimumHeight(dp(48));input.setBackground(outline(PANEL,24,palette.border()));input.setText(chatDraft);composer.addView(input,new LinearLayout.LayoutParams(0,-2,1));
        ImageButton mic=iconButton("mic","Dictar comando por voz",this::listen,false);LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(dp(48),dp(48));mp.leftMargin=dp(6);composer.addView(mic,mp);
        send=iconButton("send","Enviar mensaje",()->{if(chatRunning())cancelChat();else submit();},true);LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(dp(48),dp(48));sp.leftMargin=dp(6);composer.addView(send,sp);add(body,composer,6,0);
        LinearLayout controls=column();TextView hint=text(vault.enabled()?"Historial cifrado en este teléfono":"Historial no guardado",11,MUTED,false);hint.setGravity(Gravity.CENTER);add(controls,hint,3,3);
        LinearLayout lower=row();conversationReset=button("＋  Nueva conversación",this::newConversation,false);
        LinearLayout.LayoutParams first=new LinearLayout.LayoutParams(0,-2,1);first.rightMargin=dp(4);lower.addView(conversationReset,first);
        delegationToggle=button(delegationMode?"Volver al chat":"✦  Delegar con IA",this::toggleDelegation,delegationMode);
        lower.addView(delegationToggle,new LinearLayout.LayoutParams(0,-2,1));add(controls,lower,0,0);conversationFooter=controls;add(body,controls,3,0);
        renderChat();
    }
    private void fillComposer(String value){if(screen!=0)show(0);input.setText(value);input.setSelection(value.length());input.requestFocus();}
    private void commandExamples(){
        String[] examples={"agrega tarea Revisar pendientes","recuérdame mañana Revisar correo","recuérdame en 15 minutos Revisar correo","abre calculadora","modo reunión","enciende linterna","busca cafeterías"};
        new AlertDialog.Builder(this).setTitle("¿Qué quieres que haga?").setItems(examples,(d,i)->fillComposer(examples[i])).setNegativeButton("Cerrar",null).show();
    }
    private void renderChat(){
        if(screen!=0||chatRows==null)return;chatRows.removeAllViews();streamingText=null;connection.setText(connectionLabel());
        if(configuredManaged()&&managedBound()&&!managedSelected()){LinearLayout status=card();add(status,text(managedStateLabel(),14,INK,false),0,5);add(status,button(managedAction(),this::managedActionClicked,true),0,0);add(chatRows,status,0,10);}
        if(history.empty()){
            LinearLayout intro=row();LinearLayout story=column();story.setPadding(0,0,dp(8),0);add(story,text("TU ASISTENTE PERSONAL",11,TEAL,true),4,5);
            add(story,text("Hola, soy "+config.name()+".",windowWidth()>=600?34:29,INK,true),0,5);add(story,text("¿En qué puedo ayudarte hoy?",15,MUTED,false),0,0);
            intro.addView(story,new LinearLayout.LayoutParams(0,-2,1));NexoraOrb orb=new NexoraOrb(this,palette);int size=windowWidth()>=600?94:68;intro.addView(orb,new LinearLayout.LayoutParams(dp(size),dp(size)));add(chatRows,intro,8,14);
            if(!managedSelected()&&(!directMode||!direct.plan())&&!(configuredManaged()&&managedBound())){
                LinearLayout link=card();if(windowWidth()<=350)link.setPadding(dp(10),dp(8),dp(10),dp(8));
                add(link,text(directMode?"Has verificado tu identidad; autoriza el uso del plan para conversar." :BuildConfig.NEXORA_PRIVATE_PILOT?"Conecta tu PC para conversar con IA. Tus acciones locales no necesitan una cuenta.":"Conecta ChatGPT para conversar con IA. Tus acciones locales no necesitan una cuenta.",14,MUTED,false),0,6);
                add(link,button(loginButton(),this::accountPicker,true),0,0);add(chatRows,link,0,9);
            }else add(chatRows,text(configuredManaged()&&managedBound()&&!managedSelected()?"Mientras recuperas la conexión, tus acciones locales y recordatorios siguen disponibles.":"Puedes conversar o pedir una acción de Android. Las acciones se ejecutan solo con tu autorización.",14,MUTED,false),0,8);
            add(chatRows,text("PARA EMPEZAR",11,TEAL,true),5,4);
            if(fontScale()<=1.2f){
                LinearLayout quick=row();LinearLayout.LayoutParams first=new LinearLayout.LayoutParams(0,-2,1);first.rightMargin=dp(5);
                quick.addView(quickButton("Recuérdame algo","clock",()->fillComposer("recuérdame ")),first);
                quick.addView(quickButton("Modo reunión","message",()->submitText("modo reunión")),new LinearLayout.LayoutParams(0,-2,1));add(chatRows,quick,0,5);
            }else{
                add(chatRows,quickButton("Recuérdame algo","clock",()->fillComposer("recuérdame ")),0,5);
                add(chatRows,quickButton("Modo reunión","message",()->submitText("modo reunión")),0,5);
            }
            add(chatRows,button("Ver ejemplos de comandos",this::commandExamples,false),0,8);
        }else{
            for(Conversation.Entry m:history.entries)addBubble(m);
            if(chatRunning()){
                LinearLayout pending=card();add(pending,text(partialText.isEmpty()?"Consultando al proveedor…":"Respuesta en curso",13,TEAL,true),0,4);
                streamingText=text(partialText.isEmpty()?"Esperando respuesta. Puedes detenerla.":partialText,16,INK,false);add(pending,streamingText,0,3);add(pending,text("El texto parcial no se guarda ni se ejecuta.",12,MUTED,false),2,0);add(chatRows,pending,0,8);
            }
            if(reminderClarification!=null){
                LinearLayout clarification=card();add(clarification,text("FALTA UN DATO",12,TEAL,true),0,4);
                add(clarification,text("Responde aquí para completar el recordatorio.",14,MUTED,false),0,5);
                add(clarification,button("Cancelar recordatorio",this::cancelLocal,false),0,0);add(chatRows,clarification,0,8);
            }
            if(pendingCommand!=null||pendingChatReminder!=null||pendingDelegation!=null){
                LinearLayout pending=card();add(pending,text(awaitingChatPermission?"Esperando permiso de Android":"Confirmación requerida",13,TEAL,true),0,4);
                if(!awaitingChatPermission)add(pending,button(pendingDelegation!=null?"Confirmar plan":"Confirmar acción",this::approveLocal,true),0,5);
                add(pending,button("Cancelar acción",this::cancelLocal,false),0,0);add(chatRows,pending,0,8);
            }
            if(!delegationClarification.isEmpty()){
                LinearLayout prompt=card();add(prompt,text("Completa el encargo con tu respuesta. No se ha creado ninguna acción.",13,MUTED,false),0,5);
                add(prompt,button("Cancelar encargo",this::cancelLocal,false),0,0);add(chatRows,prompt,0,8);
            }
            String retry=history.retryText();if(!retry.isEmpty()&&!busy&&!chatRunning()){
                add(chatRows,button(directMode&&direct.plan()||managedSelected()?"Reintentar mensaje":"Conectar para conversar",directMode&&direct.plan()||managedSelected()?()->fillComposer(retry):this::accountPicker,false),0,6);
            }
        }
        if(send instanceof ImageButton){ImageButton b=(ImageButton)send;b.setImageDrawable(new NexoraGlyph(chatRunning()?"stop":"send",palette.accentInk()));b.setContentDescription(chatRunning()?"Detener respuesta":"Enviar mensaje");b.setEnabled(chatRunning()||!busy&&pendingCommand==null&&pendingChatReminder==null&&pendingDelegation==null);b.setAlpha(b.isEnabled()?1f:.55f);}
        if(conversationReset!=null)conversationReset.setEnabled(!busy||chatRunning());
        if(delegationToggle!=null){delegationToggle.setText(delegationMode?"Volver al chat":"✦  Delegar con IA");delegationToggle.setEnabled(!busy&&pendingCommand==null&&pendingChatReminder==null&&pendingDelegation==null&&reminderClarification==null);}
        if(input!=null)input.setHint(delegationMode?"Describe el encargo…":"Pide algo a "+config.name()+"…");
        if(!history.empty())scroll();
    }
    private boolean restoreInputScroll(){return !chatDraft.isEmpty();}
    private String glyphFor(String title){
        String t=title.toLowerCase(Locale.ROOT);
        if(t.contains("mi día")||t.contains("agenda")||t.contains("calendario")||t.contains("tarea"))return "day";
        if(t.contains("conex")||t.contains("bluetooth"))return "connections";
        if(t.contains("reunión")||t.contains("minutos")||t.contains("alarma")||t.contains("seguimiento"))return "clock";
        if(t.contains("whatsapp")||t.contains("bandeja")||t.contains("correo")||t.contains("mensaj"))return "message";
        if(t.contains("wifi")||t.contains("wi-fi"))return "wifi";
        if(t.contains("ajustes")||t.contains("batería")||t.contains("molestar"))return "settings";
        if(t.contains("cámara"))return "camera";if(t.contains("calculadora"))return "calculator";if(t.contains("volumen"))return "volume";
        if(t.contains("linterna"))return "flash";if(t.contains("contactos"))return "profile";if(t.contains("mapa"))return "map";
        return "flows";
    }
    private void addTilePair(LinearLayout parent,String ia,String ta,String da,Runnable aa,String ib,String tb,String db,Runnable ab){
        LinearLayout a=row();tile(a,ia,ta,da,aa);if(DesignPolicy.columns(pageWidth(),fontScale())==1){add(parent,a,0,6);a=row();}tile(a,ib,tb,db,ab);add(parent,a,0,8);
    }
    private void tile(LinearLayout parent,String icon,String title,String detail,Runnable action){
        LinearLayout c=column();c.setBackground(ripple(PANEL,18,palette.border()));c.setPadding(dp(11),dp(10),dp(11),dp(10));c.setMinimumHeight(dp(84));
        ImageView symbol=new ImageView(this);symbol.setImageDrawable(new NexoraGlyph(glyphFor(title),TEAL));symbol.setScaleType(ImageView.ScaleType.FIT_CENTER);symbol.setPadding(dp(5),dp(5),dp(5),dp(5));symbol.setBackground(round(palette.tint(),12));symbol.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        if(pageWidth()<400){c.addView(symbol,new LinearLayout.LayoutParams(dp(30),dp(30)));add(c,text(title,14,INK,true),5,3);}
        else{LinearLayout heading=row();heading.addView(symbol,new LinearLayout.LayoutParams(dp(30),dp(30)));TextView name=text(title,14,INK,true);name.setPadding(dp(8),0,0,0);heading.addView(name,new LinearLayout.LayoutParams(0,-2,1));add(c,heading,0,4);}
        add(c,text(detail,12,MUTED,false),0,0);c.setClickable(true);c.setFocusable(true);c.setContentDescription(title+", "+detail);c.setOnClickListener(v->action.run());
        parent.setGravity(Gravity.TOP);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.MATCH_PARENT,1);lp.setMargins(dp(3),0,dp(3),0);parent.addView(c,lp);
    }
    private void addBubble(Conversation.Entry m){
        if(m.role().equals("pending"))return;
        if(Arrays.asList("status","result","error","cancelled","action").contains(m.role())){
            LinearLayout state=column();state.setPadding(dp(10),dp(7),dp(10),dp(7));state.setBackground(outline(PANEL,16,palette.border()));
            String label=switch(m.role()){case "result"->"RESULTADO";case "action"->"ACCIÓN LOCAL";case "error"->"NO COMPLETADO";case "cancelled"->"CANCELADO";default->"INFORMACIÓN";};
            add(state,text(label,11,m.role().equals("error")?palette.error():TEAL,true),0,3);add(state,text(m.text(),14,INK,false),0,0);add(chatRows,state,1,6);return;
        }
        boolean own=m.role().equals("user")||m.role().equals("local");LinearLayout c=column();c.setPadding(dp(14),dp(10),dp(14),dp(10));
        if(own)c.setBackground(outline(palette.tint(),18,palette.tintBorder()));
        add(c,text(own?"TÚ":config.name().toUpperCase(Locale.ROOT),11,own?TEAL:ACCENT,true),0,5);
        TextView content=text(m.text(),16,INK,false);content.setTextIsSelectable(true);add(c,content,0,0);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(5);p.bottomMargin=dp(6);if(own)p.leftMargin=dp(24);else p.rightMargin=dp(12);chatRows.addView(c,p);
    }
    private void scroll(){if(chatScroll!=null)chatScroll.post(()->chatScroll.fullScroll(View.FOCUS_DOWN));}
    private String currentScope(){
        try{if(directMode){JSONObject a=direct.active();return a==null?"":ConversationVault.scope("chatgpt",a.getString("client")+"|"+a.getString("sub"));}if(managedSelected())return configuredManaged()?ManagedSession.scope(config.origin(),verifiedManagedAccount):ConversationVault.scope("openclaw",config.origin()+"|"+config.sessionStamp());return ConversationVault.scope("local","device");}catch(Exception e){return "";}
    }
    private void loadConversation(){
        chatScope=currentScope();try{history=vault.read(chatScope);history.recover();persistConversation();}
        catch(Exception e){history=new Conversation();if(!historyWarning){historyWarning=true;notice("No se pudo abrir el historial cifrado.");}}
    }
    private void persistConversation(){
        try{vault.write(chatScope,history);}catch(Exception e){if(!historyWarning){historyWarning=true;notice("No se pudo guardar el historial cifrado.");}}
    }
    private void append(String role,String message){history.add(role,message);persistConversation();renderChat();}
    private void finishTurn(String role,String message){history.settle(role,message);persistConversation();renderChat();}
    private void newConversation(){
        if(busy&&!chatRunning())return;
        new AlertDialog.Builder(this).setTitle("Nueva conversación").setMessage("Borrarás el historial actual de este dispositivo. Las tareas y recordatorios se conservan.").setNegativeButton("Cancelar",null).setPositiveButton("Borrar y continuar",(d,w)->{
            if(chatRunning())cancelChat();pendingCommand=null;pendingChatReminder=null;reminderClarification=null;awaitingChatPermission=false;clearDelegation();history.clear();vault.clear(chatScope);chatDraft="";if(input!=null)input.setText("");if(tts!=null)tts.stop();renderChat();
        }).show();
    }
    private void hideComposerKeyboard(){if(input!=null){((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(input.getWindowToken(),0);input.clearFocus();}}
    private void submit(){if(input!=null)submitText(input.getText().toString());}
    private void submitText(String value){
        if(busy||pendingCommand!=null||pendingChatReminder!=null||pendingDelegation!=null)return;String s=value.trim();if(s.isEmpty())return;
        if(s.length()>8000){notice("El mensaje es demasiado largo.");return;}if(input!=null)input.setText("");chatDraft="";
        if(reminderClarification!=null){clarifyReminder(s);return;}
        if(delegationMode){submitDelegation(s);return;}
        String task=ConversationAction.taskTitle(s);
        if(task!=null){append("local",s);try{tasks.add(task);append("result","Tarea añadida a Mi día.");}catch(IllegalArgumentException e){append("error",e.getMessage());}return;}
        if(SpanishClarification.reminderRequest(s)){
            hideComposerKeyboard();append("local",s);
            if(SpanishClarification.blockedReminder(s)){append("status","No se programó ningún aviso. Para crear uno, escribe una instrucción explícita como «recuérdame mañana revisar el correo».");return;}
            offerReminder(SpanishClarification.start(s,java.time.ZonedDateTime.now()));return;
        }
        SpanishClarification.Meeting meeting=SpanishClarification.meeting(s);
        if(meeting!=SpanishClarification.Meeting.NONE){
            hideComposerKeyboard();append("local",s);
            if(meeting==SpanishClarification.Meeting.OPEN){
                append("result","Abriendo Mensajería. Selecciona una conversación y revisa la respuesta antes de activar Modo reunión.");show(5);
            }else if(meeting==SpanishClarification.Meeting.BLOCK){
                append("status","No activé ni envié nada. Si quieres configurar respuestas temporales, escribe «modo reunión».");
            }else append("status","¿Quieres configurar una respuesta temporal durante tu reunión? Escribe «modo reunión». No activé ni envié nada.");
            return;
        }
        if(s.toLowerCase(Locale.ROOT).matches("(?iu)^(?:mu[eé]strame|consulta|mira|revisa) (?:mi |la )?agenda(?: de hoy)?[.?]?$")||s.matches("(?iu)^¿?qu[eé] tengo (?:hoy|en (?:mi|la) agenda)\\??$")){
            hideComposerKeyboard();append("local",s);append("result","Abriendo la agenda del dispositivo. Selecciona el calendario que quieres consultar; no envío sus datos a IA.");calendarToday=s.toLowerCase(Locale.ROOT).contains("hoy");show(9);return;
        }
        LocalCommand cmd=LocalCommand.parse(s);
        if(cmd!=null){hideComposerKeyboard();append("local",s);if(cmd.type().equals("meeting")){append("result","Abriendo Mensajería. Selecciona una conversación y revisa la respuesta antes de activar Modo reunión.");show(5);return;}
            pendingCommand=cmd;append("action",commandLabel(cmd)+(cmd.arg().isEmpty()?"":" · "+cmd.arg())+". Acción de Android; no se enviará nada automáticamente.");append("pending","Esperando confirmación");return;}
        // AI input is strictly user-supplied; failed/interrupted turns and local actions are never reused.
        JSONArray messages;try{messages=history.context(s);}catch(JSONException e){append("error","No pude preparar el mensaje.");return;}
        append("user",s);
        if(directMode&&!direct.plan()){append("error","Tu identidad está verificada, pero aún no autorizaste el uso del plan de ChatGPT.");return;}
        if(!managedSelected()&&!directMode){append("error",BuildConfig.NEXORA_PRIVATE_PILOT?"Necesitas conectar tu PC para conversar con IA. Las acciones locales y Mi día ya funcionan.":"Necesitas conectar ChatGPT para conversar con IA. Las acciones locales y Mi día ya funcionan.");return;}
        final int request=++requestGeneration;final boolean official=directMode;final String origin=config.origin();final String model=official?directRequestedModel():config.requestedModel();final String scope=chatScope;
        final ConversationRequest operation=new ConversationRequest();chatRequest=operation;busy=true;partialText="";append("pending","Consultando al proveedor");
        worker.submit(()->{
            try{GatewayClient.ChatResult result=official?ChatGptClient.chat(direct,model,messages,operation,part->runOnUiThread(()->{
                    if(chatRequest!=operation||request!=requestGeneration||isDestroyed()||!operation.active())return;partialText=part;
                    if(streamingText!=null&&screen==0){streamingText.setText(part);connection.setText(connectionLabel());scroll();}
                })):GatewayClient.chat(origin,config.token(),model,messages,operation);
                operation.check();String answer=result.text;if(answer.length()>Conversation.MAX_TEXT)throw new java.io.IOException("La respuesta es demasiado larga.");
                runOnUiThread(()->{if(chatRequest!=operation||request!=requestGeneration||isDestroyed()||!scope.equals(chatScope))return;chatRequest=null;busy=false;partialText="";sessionVerified=true;lastRoute=result.selected;
                    finishTurn("assistant",answer);append("status","Agente utilizado: "+result.selected);if(ttsReady&&config.speak()&&tts!=null)tts.speak(answer,TextToSpeech.QUEUE_FLUSH,null,"answer-"+request);});
            }catch(Exception e){runOnUiThread(()->{if(chatRequest!=operation||request!=requestGeneration||isDestroyed())return;chatRequest=null;busy=false;partialText="";sessionVerified=false;
                finishTurn("error","No se completó la respuesta. "+safeFailure(e)+" Puedes revisar y volver a enviar.");if(!official&&configuredManaged())verifyManagedSession();});}
        });
    }
    private void toggleDelegation(){
        if(busy||pendingCommand!=null||pendingChatReminder!=null||pendingDelegation!=null||reminderClarification!=null)return;
        if(!delegationClarification.isEmpty()){cancelLocal();show(0);return;}
        if(!delegationMode&&(!directMode||!direct.plan())&&!managedSelected()){
            notice("Conecta tu cuenta de IA para interpretar encargos libres. Las acciones locales siguen disponibles.");
            accountPicker();return;
        }
        delegationMode=!delegationMode;show(0);if(input!=null){input.requestFocus();input.setSelection(input.length());}
    }
    private void submitDelegation(String value){
        if(SpanishClarification.cancellation(value)&&!delegationClarification.isEmpty()){cancelLocal();show(0);return;}
        String previous=delegationClarification;
        String requestText=previous.isEmpty()?value:previous+"\nRespuesta adicional del usuario: "+value;
        if(requestText.length()>4000){notice("Describe el encargo en hasta 4000 caracteres.");return;}
        if((!directMode||!direct.plan())&&!managedSelected()){append("local",value);append("error","Conecta una cuenta con acceso a IA para interpretar el encargo.");return;}
        if(!previous.isEmpty())history.settle("local",value);else append("local",value);
        delegationClarification="";hideComposerKeyboard();
        final int gen=++requestGeneration; final boolean official=directMode; final String origin=config.origin();
        final String model=official?directRequestedModel():config.requestedModel(),scope=chatScope;
        final ConversationRequest op=new ConversationRequest();chatRequest=op;busy=true;partialText="";
        append("pending","Interpretando el encargo");
        worker.submit(()->{
            try{
                JSONArray messages=DelegationPlan.request(requestText,java.time.ZonedDateTime.now());
                GatewayClient.ChatResult result=official?ChatGptClient.chat(direct,model,messages,op,null):GatewayClient.plan(origin,config.token(),model,messages,op);
                op.check();DelegationPlan proposal=DelegationPlan.parse(result.text,java.time.ZonedDateTime.now());op.check();
                runOnUiThread(()->{
                    if(chatRequest!=op||gen!=requestGeneration||isDestroyed()||!scope.equals(chatScope))return;
                    chatRequest=null;busy=false;partialText="";sessionVerified=true;lastRoute=result.selected;
                    if(screen!=0||!delegationMode){finishTurn("cancelled","El encargo dejó de estar vigente. No se ejecutó nada.");return;}
                    presentDelegation(proposal,requestText);
                });
            }catch(Exception e){runOnUiThread(()->{
                if(chatRequest!=op||gen!=requestGeneration||isDestroyed())return;
                chatRequest=null;busy=false;partialText="";sessionVerified=false;
                finishTurn("error",e instanceof JSONException?"La IA no devolvió una propuesta válida y permitida. No se ejecutó nada.":"No se completó el encargo. "+safeFailure(e)+" No se ejecutó nada.");if(!official&&configuredManaged())verifyManagedSession();
            });}
        });
    }
    private void presentDelegation(DelegationPlan proposal,String requestText){
        if(proposal.question!=null){delegationClarification=requestText;finishTurn("status",proposal.question);append("pending","Esperando datos del encargo");return;}
                    if(proposal.command!=null){pendingCommand=proposal.command;finishTurn("action",commandLabel(proposal.command)+(proposal.command.arg().isEmpty()?"":" · "+proposal.command.arg())+". Revisa esta propuesta. No se ejecutó nada.");append("pending","Esperando confirmación");return;}
pendingDelegation=proposal;
        if(proposal.calendarEvent!=null){DelegationPlan.CalendarEvent event=proposal.calendarEvent;
            finishTurn("action","Preparar evento: "+event.title()+"\nDesde "+java.text.DateFormat.getDateTimeInstance().format(new Date(event.start()))+"\nHasta "+java.text.DateFormat.getDateTimeInstance().format(new Date(event.end()))+"\nSe abrirá el editor de calendario para que elijas dónde guardar. No se enviarán invitaciones ni se guardará automáticamente.");
            append("pending","Esperando confirmación del evento");return;
        }
        StringBuilder review=new StringBuilder("Propuesta de IA. Revisa antes de confirmar; no se ha creado nada.\n");
                    for(DelegationPlan.Item item:proposal.items){
                        review.append("• ").append(item.title());
                        if(item.due()!=0)review.append(" · ").append(java.text.DateFormat.getDateTimeInstance().format(new Date(item.due())));
                        else review.append(" · sin aviso");
                        review.append("\n");
                    }
                    finishTurn("action",review.toString().trim());append("pending","Esperando confirmación del plan");
    }
    private void approveDelegation(){
        DelegationPlan plan=pendingDelegation;if(plan==null||awaitingChatPermission)return;
        if(!plan.current(System.currentTimeMillis())){pendingDelegation=null;finishTurn("error","Una hora del plan ya venció. No se ejecutó ninguna acción; solicita una nueva propuesta.");return;}
        if(plan.calendarEvent!=null){
            pendingDelegation=null;try{DelegationPlan.CalendarEvent event=plan.calendarEvent;startActivity(DeviceCalendar.eventEditor(event.title(),event.start(),event.end()));finishTurn("result","Editor de calendario abierto con título y horario. Guarda el evento allí; Nexora no puede confirmar que lo guardaste.");}
            catch(RuntimeException e){finishTurn("error","Android no encontró un editor de calendario compatible. No se guardó ningún evento.");}
            return;
        }
        if(plan.reminders()&&Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){
            awaitingChatPermission=true;renderChat();requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},125);return;
        }
        applyDelegation();
    }
    private void applyDelegation(){
        DelegationPlan plan=pendingDelegation;pendingDelegation=null;awaitingChatPermission=false;if(plan==null)return;
        if(!plan.current(System.currentTimeMillis())||plan.reminders()&&!reminders.allowed()){finishTurn("error","El plan venció o Android no permite notificaciones. No se creó ninguna tarea.");return;}
        List<String> ids;
        try{
            ArrayList<String> titles=new ArrayList<>();for(DelegationPlan.Item item:plan.items)titles.add(item.title());
            ids=tasks.addBatch(titles);
        }catch(Exception e){finishTurn("error","No se pudieron guardar las tareas del plan. Revisa el espacio en Mi día.");return;}
        int scheduled=0,failed=0;StringBuilder details=new StringBuilder();
        for(int i=0;i<ids.size();i++){
            DelegationPlan.Item item=plan.items.get(i);
            if(item.due()==0)continue;
            try{if(reminders.schedule(ids.get(i),item.due(),0,0)){scheduled++;continue;}}catch(Exception ignored){}
            failed++;details.append("\n• ").append(item.title());
        }
        finishTurn(failed==0?"result":"error",ids.size()+" tareas creadas en Mi día. "+scheduled+" avisos programados."
            +(failed==0?(scheduled>0?" Android puede retrasar los avisos.":""):" "+failed+" avisos no se programaron; estas tareas sí se guardaron, sin aviso:"+details+"\nRevísalas en Mi día. No repitas todo el plan."));
    }
    private void offerReminder(SpanishClarification.Draft draft){
        if(draft.ready()){
            reminderClarification=null;pendingChatReminder=draft;
            append("action","Crear tarea: "+draft.title()+" y programar un aviso para "+java.text.DateFormat.getDateTimeInstance().format(new Date(draft.due()))+". Android puede retrasar el aviso.");append("pending","Esperando confirmación");
        }else{
            reminderClarification=draft;pendingChatReminder=null;
            append("status",draft.questionText());append("pending","Esperando datos del recordatorio");
        }
    }
    private void clarifyReminder(String s){
        // A pending clarification consumes the next explicit text as data only, never as an unrelated command.
        SpanishClarification.Draft previous=reminderClarification;reminderClarification=null;
        if(SpanishClarification.cancellation(s)){cancelLocal();return;}
        history.settle("local",s);persistConversation();
        hideComposerKeyboard();offerReminder(SpanishClarification.answer(previous,s,java.time.ZonedDateTime.now()));
    }
    private void cancelChat(){
        if(chatRequest==null)return;ConversationRequest old=chatRequest;chatRequest=null;old.cancel();requestGeneration++;busy=false;partialText="";if(tts!=null)tts.stop();
        finishTurn("cancelled","Respuesta detenida en Nexora; el proveedor podría haber procesado parte de la solicitud. No se reintentará automáticamente.");
    }
    private void cancelLocal(){pendingCommand=null;pendingChatReminder=null;reminderClarification=null;awaitingChatPermission=false;clearDelegation();finishTurn("cancelled","Acción cancelada. No se ejecutó.");}
    private void approveLocal(){
        if(pendingDelegation!=null){approveDelegation();return;}
        if(pendingCommand!=null){LocalCommand c=pendingCommand;pendingCommand=null;renderChat();execute(c,true);return;}
        if(pendingChatReminder==null||awaitingChatPermission)return;
        if(!ReminderPolicy.validSchedule(pendingChatReminder.due(),System.currentTimeMillis())){pendingChatReminder=null;finishTurn("error","La hora confirmada ya venció o no es válida. No se creó el recordatorio. Vuelve a solicitarlo.");return;}
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){
            awaitingChatPermission=true;renderChat();requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},124);return;}
        createChatReminder();
    }
    private void createChatReminder(){
        SpanishClarification.Draft plan=pendingChatReminder;pendingChatReminder=null;awaitingChatPermission=false;if(plan==null)return;
        if(!reminders.allowed()){finishTurn("error","Notificaciones de Nexora desactivadas. No se creó el recordatorio.");return;}
        long at=plan.due();
        if(!ReminderPolicy.validSchedule(at,System.currentTimeMillis())){finishTurn("error","La hora confirmada ya venció o no es válida. No se creó el recordatorio. Vuelve a solicitarlo.");return;}
        String id=null;try{id=tasks.add(plan.title());
            if(!reminders.schedule(id,at,0,0)){tasks.remove(id);finishTurn("error","Android no aceptó el recordatorio. No se programó.");return;}
            proactive.forget(id);finishTurn("result","Recordatorio programado para "+java.text.DateFormat.getDateTimeInstance().format(new Date(at))+". Puedes verlo en Mi día; Android puede retrasarlo.");
        }catch(Exception e){if(id!=null){reminders.cancelReminder(id);tasks.remove(id);}finishTurn("error","No se pudo crear el recordatorio.");}
    }
    private void listen(){
        Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE,"es-DO").putExtra(RecognizerIntent.EXTRA_PROMPT,"Habla con "+config.name());
        try{startActivityForResult(i,SEND);}catch(ActivityNotFoundException e){notice("Este dispositivo no tiene un reconocedor de voz disponible.");}
    }
    @Override protected void onActivityResult(int r,int code,Intent data){super.onActivityResult(r,code,data);if(r==127){notice(digitalAssistantHeld()?"Android confirmó Nexora como asistente digital.":"Android no confirmó el cambio de asistente.");if(screen==3)show(3);}if(r==SEND&&code==RESULT_OK&&data!=null){ArrayList<String> words=data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);if(words!=null&&!words.isEmpty()){if(screen!=0)show(0);fillComposer(words.get(0));}}}
    private void actions(){
        ScrollView sc=pageScroll();LinearLayout content=column();sc.addView(content);body.addView(sc,new LinearLayout.LayoutParams(-1,-1));
        add(content,text("Centro de automatización",26,INK,true),2,4);add(content,text("Delega rutinas, respuestas y acciones en tu teléfono.",14,MUTED,false),0,14);
        LinearLayout hero=card();add(hero,text("MENSAJERÍA Y MODO REUNIÓN",11,TEAL,true),0,4);
        add(hero,text(automations.active()?(automations.meeting()?"Modo reunión activo":"Regla activa"):"Cuando estás ocupado",20,INK,true),0,6);
        add(hero,text(automations.active()?"Conversación: "+automations.target():"Configura una respuesta temporal de tu asistente para una conversación permitida. No atiende llamadas de voz.",14,MUTED,false),0,8);
        add(hero,button(automations.active()?"Administrar regla":"Configurar respuestas",()->show(5),true),0,0);add(content,hero,0,10);
        LinearLayout routine=card();add(routine,text("✦  RUTINAS PERSONALES",11,ACCENT,true),0,5);add(routine,text("Tu flujo, a tu manera",20,INK,true),0,5);add(routine,text("Encadena acciones locales sin consumir IA. Revisa cada paso y conserva el control.",14,MUTED,false),0,8);add(routine,button("Mis rutinas",()->show(7),false),0,0);add(content,routine,0,10);
        addTilePair(content,"✉","Bandeja inteligente","Avisos de mensajes y correo",()->show(5),"◉","Conexiones","Permisos e integraciones",()->show(3));
        LinearLayout scheduled=card();add(scheduled,text("Recordatorios programados",18,INK,true),0,4);add(scheduled,text("Programa un aviso personal desde Mi día. Funciona sin conexión; Android puede retrasar el aviso.",14,MUTED,false),0,8);add(scheduled,button("Administrar recordatorios",()->show(2),false),0,0);add(content,scheduled,0,10);
        add(content,text("CONTROL DEL DISPOSITIVO",11,TEAL,true),6,7);
        String[][] quick={{"Conectividad","◉","Wi-Fi","Abre wifi","⌁","Bluetooth","Abre bluetooth","⚙","Ajustes","Abre ajustes"},{"Comunicación","◆","WhatsApp","Abre whatsapp","✉","Correo","Abre correo","◎","Contactos","Abre contactos"},{"Productividad","▣","Cámara","Abre cámara","▤","Calculadora","Abre calculadora","▦","Calendario","Abre calendario"},{"En movimiento","◷","5 minutos","Pon un temporizador de 5 minutos","◴","Alarma 07:30","Alarma a las 07:30","⌖","Mapa","Navega a Santo Domingo"},{"Control de hardware","◈","Linterna +","Enciende linterna","◇","Linterna −","Apaga linterna","▴","Subir volumen","Sube volumen","▾","Bajar volumen","Baja volumen","◐","No molestar","Abre no molestar","▣","Batería","Abre batería"}};
        int columns=DesignPolicy.columns(pageWidth(),fontScale());for(String[] g:quick){add(content,text(g[0],16,INK,true),8,5);for(int i=1;i<g.length;i+=3*columns){LinearLayout r=row();int used=0;for(int j=i;j<Math.min(i+3*columns,g.length);j+=3){String cmd=g[j+2];tile(r,g[j],g[j+1],"Abrir",()->{LocalCommand lc=LocalCommand.parse(cmd);if(lc!=null)confirm(lc);});used++;}while(used++<columns){View spacer=new View(this);r.addView(spacer,new LinearLayout.LayoutParams(0,1,1));}add(content,r,0,6);}}
        LinearLayout c=card();add(c,text("Hazlo con tu voz",18,INK,true),0,5);add(c,text("Redacta un correo, prepara WhatsApp, marca un número, comparte texto o crea un evento. Nexora abre un borrador para que lo revises.",14,MUTED,false),0,8);add(c,button("Dictar una acción",this::listen,true),0,0);add(content,c,6,10);
    }
    private void registerShortcuts(){
        if(Build.VERSION.SDK_INT<26)return;
        try{
            android.content.pm.ShortcutManager manager=getSystemService(android.content.pm.ShortcutManager.class);
            if(manager==null)return;
            android.content.pm.ShortcutInfo shortcut=new android.content.pm.ShortcutInfo.Builder(this,"routines")
                .setShortLabel("Mis rutinas").setLongLabel("Abrir mis rutinas Nexora")
                .setIcon(android.graphics.drawable.Icon.createWithResource(this,getApplicationInfo().icon))
                .setIntent(new Intent(this,MainActivity.class).setAction("com.ojunny.nexora.OPEN_ROUTINES"))
                .build();
            manager.setDynamicShortcuts(java.util.Collections.singletonList(shortcut));
        }catch(RuntimeException ignored){/* launcher support differs by device */}
    }
    private void routinePage(){
        ScrollView sc=pageScroll();LinearLayout content=column();sc.addView(content);body.addView(sc,new LinearLayout.LayoutParams(-1,-1));
        add(content,text("Mis rutinas",28,INK,true),2,4);
        add(content,text("Acciones locales que tú defines. No necesitan cuenta, Internet ni permisos amplios.",14,MUTED,false),0,10);
        if(routineRun!=null){
            LinearLayout panel=card();add(panel,text("EJECUCIÓN SUPERVISADA",11,TEAL,true),0,5);
            add(panel,text(runningRoutine.name(),20,INK,true),0,5);
            add(panel,text(routineRun.completed()+" de "+routineRun.size()+" pasos completados",14,TEAL,true),0,5);
            ProgressBar progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(routineRun.size());progress.setProgress(routineRun.completed());progress.setProgressTintList(android.content.res.ColorStateList.valueOf(TEAL));add(panel,progress,3,8);
            if(!runResult.isEmpty())add(panel,text(runResult,13,MUTED,false),0,6);
            if(routineRun.active()){
                RoutinePolicy.Run run=routineRun;int index=run.completed();RoutinePolicy.Step step=run.current();
                add(panel,text("Siguiente: "+RoutinePolicy.label(step),16,INK,true),0,6);
                add(panel,button("Ejecutar paso "+(index+1),()->confirmRoutineStep(run,index,step),true),0,6);
                add(panel,button("Detener rutina",()->{run.stop();runResult="Rutina detenida. No se ejecutarán más pasos.";show(7);},false),0,0);
            }else{
                add(panel,text(routineRun.failed()?"Interrumpida por un error":routineRun.stopped()?"Detenida":"Rutina completada",16,INK,true),0,5);
                add(panel,button("Cerrar ejecución",()->{routineRun=null;runningRoutine=null;runResult="";show(7);},false),0,0);
            }
            add(content,panel,0,12);if(routineRun.active())return;
        }
        add(content,button("＋ Crear rutina",()->editRoutine(null),true),0,10);
        for(RoutineStore.Routine routine:routines.read()){
            LinearLayout c=card();add(c,text(routine.name(),20,INK,true),0,5);
            for(int i=0;i<routine.steps().size();i++)add(c,text((i+1)+". "+RoutinePolicy.label(routine.steps().get(i)),14,MUTED,false),0,3);
            add(c,button("Revisar e iniciar",()->reviewRoutine(routine),true),5,6);
            LinearLayout controls=row();controls.addView(button("Editar",()->editRoutine(routine),false),new LinearLayout.LayoutParams(0,-2,1));
            controls.addView(button("Eliminar",()->new AlertDialog.Builder(this).setTitle("Eliminar rutina").setMessage(routine.name()).setNegativeButton("Cancelar",null).setPositiveButton("Eliminar",(d,w)->{try{routines.remove(routine.id());show(7);}catch(RuntimeException e){notice(e.getMessage());}}).show(),false),new LinearLayout.LayoutParams(0,-2,1));
            add(c,controls,0,0);add(content,c,0,10);
        }
        if(routines.read().isEmpty()){
            LinearLayout empty=card();add(empty,text("Empieza por tu primera rutina",18,INK,true),0,5);
            add(empty,text("Ejemplo: baja el volumen, añade una tarea y abre el calendario. Nexora te mostrará cada paso antes de ejecutarlo.",14,MUTED,false),0,4);add(content,empty,0,10);
        }
        add(content,text("Los pasos solo se ejecutan con Nexora visible y tu confirmación. Salir o cerrar la app detiene la ejecución.",12,MUTED,false),6,8);
    }
    private void reviewRoutine(RoutineStore.Routine routine){
        StringBuilder preview=new StringBuilder();
        for(int i=0;i<routine.steps().size();i++)preview.append(i+1).append(". ").append(RoutinePolicy.label(routine.steps().get(i))).append("\n");
        new AlertDialog.Builder(this).setTitle("Revisar "+routine.name()).setMessage(preview+"\nCada paso pide confirmación. Puedes detener la rutina en cualquier momento. No se enviarán mensajes ni se usarán modelos de IA.")
            .setNegativeButton("Cancelar",null).setPositiveButton("Iniciar revisión",(d,w)->{routineRun=new RoutinePolicy.Run(routine.steps());runningRoutine=routine;runResult="Lista para comenzar.";show(7);}).show();
    }
    private void editRoutine(RoutineStore.Routine existing){
        LinearLayout panel=column();panel.setPadding(dp(20),dp(8),dp(20),dp(12));
        EditText name=field(existing==null?"":existing.name(),"Nombre de la rutina",false);name.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);add(panel,name,0,8);
        ArrayList<RoutinePolicy.Step> steps=new ArrayList<>(existing==null?Collections.emptyList():existing.steps());
        LinearLayout list=column();add(panel,list,0,6);
        renderRoutineEditor(list,steps);
        add(panel,button("Agregar paso",()->{
            if(steps.size()>=RoutinePolicy.MAX_STEPS){notice("Máximo 5 pasos.");return;}
            if(!steps.isEmpty()&&steps.get(steps.size()-1).type().equals("open")){notice("Abrir una aplicación debe ser el último paso. Quita ese paso para continuar.");return;}
            String[] choices={"Volumen multimedia al 20%","Volumen multimedia al 50%","Volumen multimedia al 80%","Añadir una tarea","Abrir Wi-Fi","Abrir Bluetooth","Abrir calendario","Abrir calculadora","Abrir ahorro de batería"};
            new AlertDialog.Builder(this).setTitle("Selecciona una acción local").setItems(choices,(d,i)->{
                if(i==3){EditText task=field("","Escribe la tarea",false);task.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);new AlertDialog.Builder(this).setTitle("Añadir una tarea").setView(task).setNegativeButton("Cancelar",null).setPositiveButton("Añadir",(dd,ww)->{try{steps.add(new RoutinePolicy.Step("task",task.getText().toString().trim()));renderRoutineEditor(list,steps);}catch(RuntimeException e){notice(e.getMessage());}}).show();return;}
                RoutinePolicy.Step step=i<3?new RoutinePolicy.Step("volume",new String[]{"20","50","80"}[i]):new RoutinePolicy.Step("open",new String[]{"wifi","bluetooth","calendar","calculator","battery"}[i-4]);
                steps.add(step);renderRoutineEditor(list,steps);
            }).setNegativeButton("Cancelar",null).show();
        },false),0,8);
        ScrollView scroll=new ScrollView(this);scroll.addView(panel);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(existing==null?"Crear rutina":"Editar rutina").setView(scroll).setNegativeButton("Cancelar",null).setPositiveButton("Guardar",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{try{routines.save(existing==null?null:existing.id(),name.getText().toString(),steps);dialog.dismiss();show(7);}catch(RuntimeException e){notice(e.getMessage());}}));dialog.show();
    }
    private void renderRoutineEditor(LinearLayout list,ArrayList<RoutinePolicy.Step> steps){
        list.removeAllViews();
        for(int i=0;i<steps.size();i++){final int pos=i;LinearLayout r=row();r.addView(text((i+1)+". "+RoutinePolicy.label(steps.get(i)),14,INK,false),new LinearLayout.LayoutParams(0,-2,1));Button del=button("Quitar",()->{steps.remove(pos);renderRoutineEditor(list,steps);},false);r.addView(del,new LinearLayout.LayoutParams(dp(84),-2));add(list,r,3,3);}
    }
    private void confirmRoutineStep(RoutinePolicy.Run run,int index,RoutinePolicy.Step step){
        new AlertDialog.Builder(this).setTitle("Confirmar paso "+(index+1)).setMessage(RoutinePolicy.label(step)).setNegativeButton("Cancelar",null).setPositiveButton("Ejecutar",(d,w)->{
            if(screen!=7||routineRun!=run||!run.begin(index))return;
            boolean ok=false;
            try{
                switch(step.type()){
                    case "volume"->{android.media.AudioManager am=(android.media.AudioManager)getSystemService(AUDIO_SERVICE);int max=am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC);int level=Math.round(max*Integer.parseInt(step.value())/100f);am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC,level,0);ok=am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)==level;runResult=ok?"Volumen aplicado: "+level+" de "+max+" niveles Android.":"Android no aplicó el volumen solicitado.";}
                    case "task"->{tasks.add(step.value());ok=true;runResult="Tarea guardada en Mi día.";}
                    case "open"->{Intent target=switch(step.value()){case "wifi"->new Intent(Settings.ACTION_WIFI_SETTINGS);case "bluetooth"->new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);case "battery"->new Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS);case "calendar"->Intent.makeMainSelectorActivity(Intent.ACTION_MAIN,Intent.CATEGORY_APP_CALENDAR);case "calculator"->Intent.makeMainSelectorActivity(Intent.ACTION_MAIN,Intent.CATEGORY_APP_CALCULATOR);default->throw new IllegalArgumentException();};startActivity(target);ok=true;runResult="Se abrió el destino de Android. Nexora no cambia sus ajustes.";}
                    default->throw new IllegalArgumentException();
                }
            }catch(RuntimeException e){runResult="Android no pudo completar este paso. No se reintentará automáticamente.";}
            run.finish(ok);show(7);
        }).show();
    }
    private void taskPage(){
        ScrollView sc=pageScroll();LinearLayout content=column();sc.addView(content);body.addView(sc,new LinearLayout.LayoutParams(-1,-1));
        ArrayList<TaskStore.Task> list=tasks.read();int done=0;for(TaskStore.Task t:list)if(t.done)done++;
        LinearLayout dayHeader=row();TextView dayTitle=text("Mi día",28,INK,true);dayHeader.addView(dayTitle,new LinearLayout.LayoutParams(0,-2,1));
        dayHeader.addView(button("Consultar mi agenda",()->show(9),false),new LinearLayout.LayoutParams(-2,-2));add(content,dayHeader,1,4);
        add(content,text("Un espacio para lo que realmente importa.",14,MUTED,false),0,12);
        LinearLayout summary=card();summary.setBackground(outline(palette.tint(),18,palette.tintBorder()));LinearLayout overview=row();LinearLayout metric=column();add(metric,text("TU PROGRESO",10,TEAL,true),0,3);add(metric,text(done+" de "+list.size()+" tareas",23,INK,true),0,0);overview.addView(metric,new LinearLayout.LayoutParams(0,-2,1));
        TextView count=text(list.size()-done+" pendientes",12,MUTED,true);count.setGravity(Gravity.CENTER);count.setPadding(dp(8),dp(6),dp(8),dp(6));count.setBackground(round(palette.tint(),14));overview.addView(count,new LinearLayout.LayoutParams(-2,-2));add(summary,overview,0,6);
        ProgressBar bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);bar.setMax(Math.max(1,list.size()));bar.setProgress(done);bar.setProgressTintList(ColorStateList.valueOf(TEAL));bar.setProgressBackgroundTintList(ColorStateList.valueOf(palette.tintBorder()));add(summary,bar,2,3);add(summary,text("Guardado en este dispositivo · funciona sin internet",11,MUTED,false),3,0);add(content,summary,0,8);
        Button assistant=button("Asistente proactivo",()->show(8),false),create=button("＋  Nueva tarea",this::newTask,true);
        if(windowWidth()>=350&&fontScale()<=1.2f){LinearLayout pair=row();pair.setGravity(Gravity.TOP);LinearLayout.LayoutParams left=new LinearLayout.LayoutParams(0,-2,1);left.rightMargin=dp(5);pair.addView(assistant,left);LinearLayout.LayoutParams right=new LinearLayout.LayoutParams(0,-2,1);right.leftMargin=dp(5);pair.addView(create,right);add(content,pair,0,11);}
        else{add(content,assistant,0,5);add(content,create,0,10);}
        if(list.isEmpty())add(content,text("Todavía no hay tareas. Añade lo primero que quieres hacer hoy.",15,MUTED,false),6,10);
        for(TaskStore.Task t:list){LinearLayout c=card();CheckBox check=new CheckBox(this);check.setText(t.title);check.setTextSize(16);check.setTypeface(typeface(500));check.setMinimumHeight(dp(48));check.setButtonTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{TEAL,MUTED}));check.setTextColor(t.done?MUTED:INK);check.setChecked(t.done);check.setOnCheckedChangeListener((b,v)->{if(v){if(tasks.complete(t.id))reminders.completeFromUi(t.id);}else tasks.toggle(t.id);show(2);});add(c,check,0,4);LinearLayout r=row();Button calendar=button("Agendar",()->confirm(new LocalCommand("event",t.title)),false);Button del=button("Eliminar",()->new AlertDialog.Builder(this).setTitle("Eliminar tarea").setMessage(t.title).setNegativeButton("Cancelar",null).setPositiveButton("Eliminar",(d,w)->{reminders.cancel(t.id);proactive.forget(t.id);tasks.remove(t.id);show(2);}).show(),false);r.addView(calendar,new LinearLayout.LayoutParams(0,-2,1));r.addView(del,new LinearLayout.LayoutParams(0,-2,1));add(c,r,0,0);String reminderLabel=reminders.label(t.id);if(!reminderLabel.isEmpty())add(c,text(reminderLabel,13,MUTED,false),5,2);if(!t.done){add(c,button(reminders.at(t.id)>0?"Cambiar recordatorio":"Programar recordatorio",()->reminderDialog(t),false),4,0);if(reminders.at(t.id)>0)add(c,button("Cancelar recordatorio",()->{reminders.cancelReminder(t.id);proactive.defer(t.id);show(2);},false),2,0);add(c,button("Configurar seguimiento",()->followUpDialog(t),false),3,0);}if(!reminders.historyLabel(t.id).isEmpty())add(c,button("Ver actividad de avisos",()->new AlertDialog.Builder(this).setTitle("Actividad local de avisos").setMessage(reminders.historyLabel(t.id)+"\n\nEmitido a Android no significa que se haya leído. Se guardan los últimos ocho eventos.").setPositiveButton("Cerrar",null).show(),false),3,0);add(content,c,0,8);}
    }
    private void calendarPage(){
        ScrollView sc=pageScroll();LinearLayout content=column();sc.addView(content);body.addView(sc,new LinearLayout.LayoutParams(-1,-1));
        add(content,text("Tu agenda",28,INK,true),2,4);add(content,text((calendarToday?"Resto de hoy":"Próximos siete días")+" · solo en este dispositivo",14,MUTED,false),0,10);
        if(!DeviceCalendar.allowed(this)){clearCalendar();
            LinearLayout c=card();add(c,text("Conecta tu calendario",19,INK,true),0,5);
            add(c,text("Android concede acceso de lectura. Nexora mostrará únicamente el calendario visible que elijas. No guarda los eventos ni comparte sus detalles con tu modelo de IA.",14,MUTED,false),0,8);
            add(c,button("Permitir lectura del calendario",()->requestPermissions(new String[]{android.Manifest.permission.READ_CALENDAR},126),true),0,5);
            add(content,c,0,8);
        }else{
            add(content,text(calendarLoading?"Consultando Android…":calendarStatus.isEmpty()?"Selecciona un calendario para consultar sus eventos.":calendarStatus,14,MUTED,false),0,8);
            Button range=button(calendarToday?"Ver próximos siete días":"Ver solo hoy",()->{calendarToday=!calendarToday;if(selectedCalendar!=null)loadAgenda(selectedCalendar);else show(9);},false);range.setEnabled(!calendarLoading);add(content,range,0,4);
            Button load=button("Consultar calendarios",this::loadDeviceCalendars,false);load.setEnabled(!calendarLoading);add(content,load,0,5);
            if(!deviceCalendars.isEmpty()&&selectedCalendar==null){
                for(DeviceCalendar.Calendar cal:deviceCalendars){LinearLayout c=card();add(c,text(cal.name(),16,INK,true),0,4);if(!cal.account().isEmpty())add(c,text(cal.account(),12,MUTED,false),0,5);
                    add(c,button("Ver agenda de "+cal.name(),()->loadAgenda(cal),true),0,0);add(content,c,0,7);}
            }
            if(selectedCalendar!=null){
                add(content,text(selectedCalendar.name(),19,INK,true),8,4);
                add(content,button("Cambiar calendario",this::loadDeviceCalendars,false),0,4);
                Button refresh=button("Actualizar eventos",()->loadAgenda(selectedCalendar),false);refresh.setEnabled(!calendarLoading);add(content,refresh,0,6);
                if(localAgenda!=null){
                    if(localAgenda.events().isEmpty())add(content,text("No hay eventos próximos en este calendario para el período elegido.",14,MUTED,false),5,5);
                    for(DeviceCalendar.Event e:localAgenda.events()){
                        LinearLayout c=card();add(c,text(e.title(),16,INK,true),0,4);
                        String timing=e.allDay()?java.time.Instant.ofEpochMilli(e.start()).atZone(java.time.ZoneOffset.UTC).toLocalDate()+" · Todo el día hasta "+java.time.Instant.ofEpochMilli(Math.max(e.start(),e.end()-1)).atZone(java.time.ZoneOffset.UTC).toLocalDate():java.text.DateFormat.getDateTimeInstance().format(new Date(e.start()))+" – "+java.text.DateFormat.getDateTimeInstance().format(new Date(e.end()));
                        add(c,text(timing,13,MUTED,false),0,5);
                        add(c,button("Abrir en calendario",()->{if(!DeviceCalendar.allowed(this)){clearCalendar();show(9);return;}try{startActivity(DeviceCalendar.viewEvent(e));}catch(RuntimeException ex){notice("No hay un calendario compatible para abrir este evento.");}},false),0,0);add(content,c,0,6);
                    }
                    if(localAgenda.truncated())add(content,text("Mostrando los primeros 100 eventos. Abre tu calendario para consultar el resto.",13,MUTED,false),0,5);
                }
            }
            add(content,button("Revocar acceso en Android",()->{clearCalendar();startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));},false),7,0);
        }
        add(content,button("Volver a Mi día",()->show(2),false),7,0);
    }
    private void loadDeviceCalendars(){
        if(screen!=9||calendarLoading||!DeviceCalendar.allowed(this))return;clearCalendar();calendarLoading=true;int gen=++calendarEpoch;show(9);
        worker.submit(()->{
            List<DeviceCalendar.Calendar> result;String error="";
            try{result=DeviceCalendar.calendars(this);}catch(RuntimeException e){result=Collections.emptyList();error="Android no permitió consultar los calendarios.";}
            List<DeviceCalendar.Calendar> found=result;String failure=error;
            runOnUiThread(()->{if(screen!=9||gen!=calendarEpoch||isDestroyed())return;calendarLoading=false;if(!DeviceCalendar.allowed(this)){clearCalendar();show(9);return;}
                deviceCalendars=found;calendarStatus=!failure.isEmpty()?failure:found.isEmpty()?"No hay calendarios visibles configurados en Android.":"Elige qué calendario quieres consultar.";show(9);});
        });
    }
    private void loadAgenda(DeviceCalendar.Calendar cal){
        if(screen!=9||calendarLoading||cal==null||!DeviceCalendar.allowed(this))return;
        selectedCalendar=cal;localAgenda=null;calendarLoading=true;calendarStatus="";int gen=++calendarEpoch;final boolean today=calendarToday;show(9);
        worker.submit(()->{
            DeviceCalendar.Agenda result;String error="";
            try{result=DeviceCalendar.upcoming(this,cal,java.time.ZonedDateTime.now(),today);}catch(RuntimeException e){result=null;error="No se pudo consultar el calendario. Comprueba su acceso y selección.";}
            DeviceCalendar.Agenda found=result;String failure=error;
            runOnUiThread(()->{if(screen!=9||gen!=calendarEpoch||isDestroyed())return;calendarLoading=false;if(!DeviceCalendar.allowed(this)){clearCalendar();show(9);return;}
                localAgenda=found;calendarStatus=failure;show(9);});
        });
    }
    private void proactivePage(){
        ScrollView sc=pageScroll();LinearLayout content=column();sc.addView(content);body.addView(sc,new LinearLayout.LayoutParams(-1,-1));
        add(content,text("Asistente proactivo",27,INK,true),2,4);
        add(content,text("Te ayuda a recordar y a descubrir posibles pendientes sin gastar IA ni decidir por ti.",14,MUTED,false),0,10);
        LinearLayout controls=card();add(controls,text("SEGUIMIENTOS",11,TEAL,true),0,5);
        add(controls,text(reminders.paused()?"Repeticiones en pausa":"Repeticiones habilitadas",19,INK,true),0,4);
        add(controls,text("Solo repite tareas que tú configures, hasta el límite elegido. La pausa y el silencio afectan repeticiones, no avisos únicos que solicites expresamente.",13,MUTED,false),0,6);
        add(controls,button(reminders.paused()?"Reanudar seguimientos":"Pausar seguimientos",()->{if(reminders.setPaused(!reminders.paused()))show(8);else notice("No se guardó la preferencia.");},true),0,6);
        add(controls,text(reminders.quietEnabled()?"Silencio: "+minuteLabel(reminders.quietStart())+" – "+minuteLabel(reminders.quietEnd()):"Silencio desactivado",13,MUTED,true),0,4);
        add(controls,button("Configurar horario de silencio",this::quietDialog,false),0,0);add(content,controls,0,12);
        add(content,text("PENDIENTES QUE MERECEN TU ATENCIÓN",11,TEAL,true),0,6);
        List<TaskStore.Task> pending=tasks.read();long now=System.currentTimeMillis();int shown=0;
        // Show overdue tasks first; never notify people or create a task in response to the proposed hint.
        pending.sort((a,b)->Boolean.compare(reminders.at(b.id)>0&&reminders.at(b.id)<=now,reminders.at(a.id)>0&&reminders.at(a.id)<=now));
        for(TaskStore.Task t:pending){
            String reason=ProactivePolicy.localReason(!t.done,reminders.at(t.id),reminders.last(t.id),reminders.state(t.id),now,proactive.dismissedUntil(t.id));
            if(reason.isEmpty()||shown>=3)continue;shown++;
            LinearLayout c=card();add(c,text(t.title,17,INK,true),0,4);add(c,text(reason,13,MUTED,false),0,6);
            add(c,button("Programar aviso",()->reminderDialog(t),true),0,5);
            add(c,button("Posponer sugerencia 24h",()->{if(proactive.defer(t.id))show(8);else notice("No se pudo guardar.");},false),0,0);add(content,c,0,8);
        }
        if(shown==0)add(content,text("No hay sugerencias de tareas pendientes ahora.",14,MUTED,false),1,10);
        LinearLayout detection=card();add(detection,text("POSIBLES TAREAS EN MENSAJES",11,TEAL,true),0,5);
        Switch detect=new Switch(this);detect.setText("Detectar posibles tareas");detect.setTextColor(INK);detect.setChecked(proactive.detection());add(detection,detect,0,5);
        detect.setOnCheckedChangeListener((v,enabled)->{
            if(!enabled){proactive.setDetection(false);show(8);return;}
            new AlertDialog.Builder(this).setTitle("Detección local y voluntaria").setMessage("Nexora revisa únicamente textos de notificaciones activas de las apps que permitiste. Las propuestas se muestran en este panel; los avisos de nuevas sugerencias se activan por separado. Busca solicitudes explícitas como «recuerda enviar el informe». No usa IA, no transmite ni guarda mensajes, no crea tareas ni envía respuestas por sí sola.").setNegativeButton("Cancelar",(d,w)->show(8)).setPositiveButton("Activar detección",(d,w)->{if(proactive.setDetection(true))show(8);else notice("No se guardó la preferencia.");}).setOnCancelListener(d->show(8)).show();
        });
        add(detection,text("Las propuestas nacen de frases explícitas y son orientativas. Tú decides qué guardar. Las descartadas se ocultan durante esta sesión.",13,MUTED,false),0,6);
        Switch alerts=new Switch(this);alerts.setText("Avisarme de nuevas sugerencias");alerts.setTextColor(INK);alerts.setEnabled(proactive.detection());alerts.setChecked(proactive.alerts());add(detection,alerts,0,5);
        alerts.setOnCheckedChangeListener((v,enabled)->{
            if(!enabled){proactive.setAlerts(false);show(8);return;}
            new AlertDialog.Builder(this).setTitle("Avisos proactivos voluntarios").setMessage("Si llega una notificación nueva de una app permitida con una solicitud explícita, Nexora puede avisarte de forma genérica. Máximo uno cada dos horas y tres por 24 horas. Respeta pausa y silencio. No muestra remitente ni texto, no crea tareas, no envía mensajes ni usa IA.").setNegativeButton("Cancelar",(d,w)->show(8)).setPositiveButton("Activar avisos",(d,w)->enableSuggestionAlerts()).setOnCancelListener(d->show(8)).show();
        });
        add(detection,text(proactive.alerts()?"Avisos genéricos activados · si Android los permite; máx. 3 por 24 h":"Avisos de sugerencias desactivados",12,MUTED,false),0,4);
        if(proactive.detection()&&(!notificationAccess()||!automations.inboxEnabled())){
            add(detection,text("No hay acceso a notificaciones autorizado.",13,MUTED,false),0,4);add(detection,button("Administrar permisos",()->show(5),false),0,0);
        }
        add(content,detection,8,8);
        int count=0;Set<String> proposed=new HashSet<>();
        if(proactive.detection()&&notificationAccess()&&automations.inboxEnabled()&&NotificationInboxService.connected()){
            NotificationInboxService.refreshActive();
            for(NotificationInboxService.Entry entry:NotificationInboxService.snapshot()){
                if(count>=3)break;
                ProactivePolicy.Hint hint=ProactivePolicy.detect(entry.text,entry.time,now,automations.allowedPackage(entry.pkg));
                if(hint==null||proactive.noticeDismissed(entry.pkg,entry.text)||!proposed.add(ProactivePolicy.normalize(hint.task()))||duplicateTask(hint.task())||!NotificationInboxService.isCurrentHint(entry))continue;
                count++;LinearLayout c=card();add(c,text("PROPUESTA · "+NotificationInboxService.appLabel(entry.pkg),11,ACCENT,true),0,5);
                add(c,text(hint.task(),17,INK,true),0,5);add(c,text(hint.reason()+" No es una orden ni una acción automática.",13,MUTED,false),0,6);
                add(c,button("Aceptar propuesta",()->acceptHint(entry,hint),true),0,5);
                add(c,button("Descartar propuesta",()->{proactive.dismissNotice(entry.pkg,entry.text);show(8);},false),0,0);add(content,c,0,8);
            }
            if(count==0)add(content,text("No se detectaron solicitudes explícitas nuevas en los avisos permitidos.",13,MUTED,false),0,8);
        }
        add(content,button("Volver a Mi día",()->show(2),false),6,10);
    }
    private void enableSuggestionAlerts(){
        if(!proactive.detection()){notice("Activa primero la detección.");show(8);return;}
        if(!notificationAccess()||!automations.inboxEnabled()){notice("Autoriza las aplicaciones desde la bandeja para recibir nuevas sugerencias.");show(8);return;}
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){pendingAlertOptIn=true;requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},123);return;}
        if(proactive.setAlerts(true))show(8);else notice("No se guardó la preferencia.");
    }
    private boolean duplicateTask(String name){String key=ProactivePolicy.normalize(name);for(TaskStore.Task t:tasks.read())if(!t.done&&ProactivePolicy.normalize(t.title).equals(key))return true;return false;}
    private void acceptHint(NotificationInboxService.Entry entry,ProactivePolicy.Hint hint){
        if(!proactive.detection()||!notificationAccess()||!automations.allowedPackage(entry.pkg)||!NotificationInboxService.isCurrentHint(entry)){notice("El aviso cambió o ya no está autorizado.");show(8);return;}
        EditText title=field(hint.task(),"Nombre de la tarea",false);title.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);title.setSingleLine(false);title.setMaxLines(4);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Crear tarea local").setMessage("Solo se guardará el texto que apruebes en Mi día. No habrá envío, fecha automática ni acción externa.").setView(title).setNegativeButton("Cancelar",null).setPositiveButton("Guardar tarea",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(!proactive.detection()||!notificationAccess()||!automations.allowedPackage(entry.pkg)||!NotificationInboxService.isCurrentHint(entry)){dialog.dismiss();notice("El aviso cambió o ya no está autorizado.");show(8);return;}
            String finalTitle=title.getText().toString();if(duplicateTask(finalTitle)){title.setError("Ya tienes una tarea pendiente con este texto.");return;}
            try{tasks.add(finalTitle);proactive.dismissNotice(entry.pkg,entry.text);dialog.dismiss();notice("Tarea guardada en Mi día");show(8);}
            catch(RuntimeException ex){title.setError(ex.getMessage());}
        }));dialog.show();
    }
    private String minuteLabel(int minute){return String.format(Locale.ROOT,"%02d:%02d",minute/60,minute%60);}
    private void quietDialog(){
        LinearLayout panel=column();panel.setPadding(dp(20),dp(8),dp(20),dp(10));int[] times={reminders.quietStart(),reminders.quietEnd()};
        Switch enabled=new Switch(this);enabled.setText("Silencio para repeticiones");enabled.setTextColor(INK);enabled.setChecked(reminders.quietEnabled());add(panel,enabled,0,8);
        Button start=button("Desde "+minuteLabel(times[0]),()->{},false),end=button("Hasta "+minuteLabel(times[1]),()->{},false);
        start.setOnClickListener(v->new TimePickerDialog(this,(view,h,m)->{times[0]=h*60+m;start.setText("Desde "+minuteLabel(times[0]));},times[0]/60,times[0]%60,true).show());
        end.setOnClickListener(v->new TimePickerDialog(this,(view,h,m)->{times[1]=h*60+m;end.setText("Hasta "+minuteLabel(times[1]));},times[1]/60,times[1]%60,true).show());
        add(panel,start,0,5);add(panel,end,0,5);add(panel,text("En horario de silencio se pospone la siguiente repetición, sin acumular avisos. Hora local del teléfono.",13,MUTED,false),0,4);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Horario de silencio").setView(panel).setNegativeButton("Cancelar",null).setPositiveButton("Guardar horario",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{if(reminders.setQuiet(enabled.isChecked(),times[0],times[1])){dialog.dismiss();show(8);}else notice("Selecciona horas distintas o desactiva el silencio.");}));dialog.show();
    }
    private void newTask(){EditText e=field("","Ej. Revisar pendientes",false);e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);new AlertDialog.Builder(this).setTitle("Nueva tarea").setView(e).setNegativeButton("Cancelar",null).setPositiveButton("Guardar",(d,w)->{try{tasks.add(e.getText().toString());show(2);}catch(Exception ex){notice(ex.getMessage());}}).show();}
    private void followUpDialog(TaskStore.Task t){
        String[] choices=ReminderManager.fastQa()?new String[]{"Cada 15 min · 2 repeticiones","Cada 15 min · 3 repeticiones","Cada 60 min · 2 repeticiones","Cada 60 min · 3 repeticiones","Cada 1 min · 2 repeticiones (QA)","Cada 1 min · 3 repeticiones (QA)"}:
                new String[]{"Cada 15 min · 2 repeticiones","Cada 15 min · 3 repeticiones","Cada 60 min · 2 repeticiones","Cada 60 min · 3 repeticiones"};
        new AlertDialog.Builder(this).setTitle("Seguimiento personal").setItems(choices,(d,i)->reminderDialog(t,new int[]{15,15,60,60,1,1}[i],new int[]{2,3,2,3,2,3}[i])).setNegativeButton("Cancelar",null).show();
    }
    private void reminderDialog(TaskStore.Task t){reminderDialog(t,0,0);}
    private void reminderDialog(TaskStore.Task t,int followInterval,int followRepeats){
        new AlertDialog.Builder(this).setTitle("Programar recordatorio").setItems(new String[]{"En 1 minuto","En 15 minutos","En 1 hora","Elegir fecha y hora"},(d,i)->{
            if(i<3){long[] mins={1,15,60};confirmReminder(t,System.currentTimeMillis()+mins[i]*60000L,followInterval,followRepeats);return;}
            Calendar now=Calendar.getInstance();
            DatePickerDialog date=new DatePickerDialog(this,(view,y,m,day)->{
                TimePickerDialog time=new TimePickerDialog(this,(v,h,min)->{Calendar when=Calendar.getInstance();when.clear();when.set(y,m,day,h,min);confirmReminder(t,when.getTimeInMillis(),followInterval,followRepeats);},now.get(Calendar.HOUR_OF_DAY),now.get(Calendar.MINUTE),android.text.format.DateFormat.is24HourFormat(this));time.show();
            },now.get(Calendar.YEAR),now.get(Calendar.MONTH),now.get(Calendar.DAY_OF_MONTH));
            date.getDatePicker().setMinDate(System.currentTimeMillis()-1000);date.show();
        }).setNegativeButton("Cancelar",null).show();
    }
    private void confirmReminder(TaskStore.Task t,long when,int followInterval,int followRepeats){
        if(!ReminderPolicy.validSchedule(when,System.currentTimeMillis())){notice("Selecciona una hora futura, dentro del próximo año.");return;}
        new AlertDialog.Builder(this).setTitle("Confirmar aviso personal").setMessage(t.title+"\n"+java.text.DateFormat.getDateTimeInstance().format(new Date(when))+(followInterval>0?"\n\nSi sigue pendiente, hasta "+followRepeats+" repeticiones cada "+followInterval+" min después del primer aviso. Se respeta el silencio y la pausa global.":"\n\nUn solo aviso, sin repeticiones automáticas.")+"\nAndroid puede retrasar los avisos. No se enviará ningún mensaje a otras personas.").setNegativeButton("Cancelar",null).setPositiveButton("Programar",(d,w)->scheduleReminder(t.id,when,followInterval,followRepeats)).show();
    }
    private void scheduleReminder(String id,long when,int followInterval,int followRepeats){
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){
            pendingReminderId=id;pendingReminderAt=when;pendingFollowInterval=followInterval;pendingFollowRepeats=followRepeats;requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},122);return;
        }
        if(!reminders.allowed()){
            new AlertDialog.Builder(this).setTitle("Notificaciones desactivadas").setMessage("Activa las notificaciones de Nexora en Android y vuelve a programar el aviso.").setNegativeButton("Cancelar",null).setPositiveButton("Ajustes",(d,w)->startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()))).show();return;
        }
        if(reminders.schedule(id,when,followInterval,followRepeats)){proactive.forget(id);notice(followInterval>0?"Seguimiento programado":"Recordatorio programado");show(2);}else notice("No se programó el aviso. Comprueba la hora y vuelve a intentarlo.");
    }
    private String commandLabel(LocalCommand c){return switch(c.type()){case "dial"->"Abrir marcador";case "timer"->"Preparar temporizador";case "alarm"->"Preparar alarma";case "draft_sms","draft_email","draft_whatsapp"->"Preparar borrador (no enviar)";case "event"->"Preparar evento";case "torch_on"->"Encender linterna";case "torch_off"->"Apagar linterna";case "volume_up"->"Subir volumen multimedia";case "volume_down"->"Bajar volumen multimedia";case "inbox"->"Abrir bandeja local";case "share"->"Abrir hoja de compartir";case "calculator"->"Abrir calculadora";case "wifi"->"Abrir Wi-Fi";case "settings"->"Abrir ajustes";case "dnd"->"Abrir ajustes de No molestar";case "battery"->"Abrir ahorro de batería";case "camera"->"Abrir cámara";case "contacts"->"Abrir contactos";case "email"->"Abrir correo";case "calendar"->"Abrir calendario";case "whatsapp"->"Abrir WhatsApp";case "bluetooth"->"Abrir Bluetooth";case "web"->"Buscar en el navegador";case "maps"->"Abrir mapas";default->"Abrir acción de Android";};}
    private void confirm(LocalCommand c){
        new AlertDialog.Builder(this).setTitle(commandLabel(c)).setMessage(c.arg().isEmpty()?"Continuar en la aplicación de Android correspondiente.":c.arg()).setNegativeButton("Cancelar",null).setPositiveButton("Continuar",(d,w)->execute(c,false)).show();
    }
    private void actionOutcome(boolean inChat,boolean success,String message){if(inChat)finishTurn(success?"result":"error",message);else notice(message);}
    private void execute(LocalCommand c,boolean inChat){
        if(c.type().equals("inbox")){if(inChat)finishTurn("result","Bandeja abierta. Solo aparecen aplicaciones autorizadas.");show(5);return;}
        if(c.type().equals("torch_on")||c.type().equals("torch_off")){torch(c.type().equals("torch_on"),inChat);return;}
        if(c.type().equals("volume_up")||c.type().equals("volume_down")){
            try{android.media.AudioManager manager=(android.media.AudioManager)getSystemService(AUDIO_SERVICE);manager.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC,c.type().equals("volume_up")?android.media.AudioManager.ADJUST_RAISE:android.media.AudioManager.ADJUST_LOWER,android.media.AudioManager.FLAG_SHOW_UI);actionOutcome(inChat,true,"Volumen multimedia: "+manager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)+"/"+manager.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC));}catch(RuntimeException e){actionOutcome(inChat,false,"Android no permitió ajustar el volumen.");}return;
        }
        try{
            Intent i=switch(c.type()){
                case "settings"->new Intent(Settings.ACTION_SETTINGS);case "dnd"->new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS);case "battery"->new Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS);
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
            };startActivity(i);if(inChat)finishTurn("result","Acción entregada a Android. Confirma cualquier paso adicional en la aplicación correspondiente.");
        }catch(ActivityNotFoundException e){actionOutcome(inChat,false,"No hay una aplicación compatible instalada.");}catch(Exception e){actionOutcome(inChat,false,"Android no permitió abrir esta acción.");}
    }
    private EditText field(String value,String hint,boolean password){EditText x=new EditText(this);x.setTextColor(INK);x.setHintTextColor(MUTED);x.setTextSize(15);x.setHint(hint);x.setSingleLine(true);x.setPadding(dp(12),dp(10),dp(12),dp(10));x.setMinimumHeight(dp(48));x.setBackground(outline(BG,16,palette.border()));x.setInputType(password?InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD:InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);x.setText(value);return x;}
    private boolean digitalAssistantHeld(){
        try{
            if(Build.VERSION.SDK_INT>=29){android.app.role.RoleManager roles=getSystemService(android.app.role.RoleManager.class);return roles!=null&&roles.isRoleAvailable(android.app.role.RoleManager.ROLE_ASSISTANT)&&roles.isRoleHeld(android.app.role.RoleManager.ROLE_ASSISTANT);}
        }catch(RuntimeException ignored){}
        return false;
    }
    private void configureDigitalAssistant(){
        new AlertDialog.Builder(this).setTitle("Asistente digital de Android")
            .setMessage("Android puede abrir Nexora con el gesto o botón del asistente si lo eliges como predeterminado. El gesto depende de tu fabricante. Nexora no escucha permanentemente ni sustituye tu asistente sin que Android lo confirme.")
            .setNegativeButton("Cancelar",null).setPositiveButton("Elegir asistente",(d,w)->{
                if(Build.VERSION.SDK_INT>=29&&!digitalAssistantHeld()){
                    try{android.app.role.RoleManager roles=getSystemService(android.app.role.RoleManager.class);
                        if(roles!=null&&roles.isRoleAvailable(android.app.role.RoleManager.ROLE_ASSISTANT)){startActivityForResult(roles.createRequestRoleIntent(android.app.role.RoleManager.ROLE_ASSISTANT),127);return;}}
                    catch(RuntimeException ignored){}
                }
                try{startActivity(new Intent(Settings.ACTION_VOICE_INPUT_SETTINGS));}catch(RuntimeException e){notice("Busca Asistente digital en Ajustes de Android.");}
            }).show();
    }
    private boolean notificationAccess(){try{android.app.NotificationManager n=(android.app.NotificationManager)getSystemService(NOTIFICATION_SERVICE);ComponentName component=new ComponentName(this,NotificationInboxService.class);if(Build.VERSION.SDK_INT>=27)return n.isNotificationListenerAccessGranted(component);String enabled=Settings.Secure.getString(getContentResolver(),"enabled_notification_listeners");if(enabled==null)return false;for(String id:enabled.split(":"))if(component.equals(ComponentName.unflattenFromString(id)))return true;return false;}catch(RuntimeException e){return false;}}
    private void requestInbox(){
        new AlertDialog.Builder(this).setTitle("Acceso voluntario a notificaciones").setMessage("Android concede acceso a las notificaciones del teléfono. Nexora no leerá ninguna aplicación hasta que selecciones cuáles quieres permitir. Puedes elegir entre WhatsApp, WhatsApp Business, Gmail, Mensajes, Telegram y Signal. Los avisos se muestran en memoria y no se guardan. El texto de un mensaje individual se comparte únicamente al aprobar un borrador con IA o una regla contextual temporal de esa conversación. Las respuestas solo ocurren cuando tú las apruebas o activas una regla temporal para una conversación compatible. Puedes revocar el acceso en cualquier momento.").setNegativeButton("Cancelar",null).setPositiveButton("Ir a permisos",(d,w)->{automations.setInboxEnabled(true);try{startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));}catch(Exception e){automations.setInboxEnabled(false);notice("Abre Acceso a notificaciones en Ajustes.");}}).show();
    }
    private void confirmProviderProbe(){
        if(busy||!draftAuthorized())return;
        new AlertDialog.Builder(this).setTitle("Verificar conexión de IA")
            .setMessage("Enviaremos una única solicitud pequeña, sin conversaciones, contactos ni otros datos personales, al modelo autorizado. Puede consumir una parte de la cuota de tu cuenta. No hay reintentos ni compras automáticas.")
            .setNegativeButton("Cancelar",null).setPositiveButton("Probar conexión",(d,w)->startProviderProbe()).show();
    }
    private void startProviderProbe(){
        if(busy||!draftAuthorized())return;
        final String scope=currentScope(),model=draftModel(),origin=draftOrigin();final boolean official=directMode;
        final ConversationRequest op=new ConversationRequest();providerProbe=op;busy=true;
        probeScope=scope;probeStatus="";probeCheckedAt=0;
        AlertDialog waiting=new AlertDialog.Builder(this).setTitle("Comprobando proveedor").setMessage("Probando el modelo disponible en tu cuenta…")
            .setNegativeButton("Cancelar",(d,w)->cancelProviderProbe(op)).create();
        waiting.setOnCancelListener(d->cancelProviderProbe(op));waiting.show();
        worker.submit(()->{
            try{
                JSONArray input=new JSONArray().put(new JSONObject().put("role","user").put("content","Responde exactamente NEXORA_OK, sin texto adicional ni herramientas."));
                GatewayClient.ChatResult result;
                boolean ok;
                if(official){
                    result=ChatGptClient.chat(direct,model,input,op,null);ok="NEXORA_OK".equals(result.text.trim());
                }else{
                    // The restricted planning route enforces a text-only catalog. Never probe a general tool-enabled agent.
                    JSONArray probe=DelegationPlan.request("Propón una tarea con título exacto NEXORA_OK, sin recordatorio. No la crees.",java.time.ZonedDateTime.now());
                    result=GatewayClient.plan(origin,config.token(),model,probe,op);
                    DelegationPlan proposal=DelegationPlan.parse(result.text,java.time.ZonedDateTime.now());
                    ok=proposal.items.size()==1&&proposal.items.get(0).title().equals("NEXORA_OK")&&proposal.items.get(0).due()==0;
                }
                op.check();final boolean verified=ok;
                runOnUiThread(()->{if(providerProbe!=op||isDestroyed())return;
                    providerProbe=null;busy=false;waiting.dismiss();
                    if(!scope.equals(currentScope())||!model.equals(draftModel())||!origin.equals(draftOrigin())){probeStatus="La cuenta cambió; prueba descartada.";probeCheckedAt=0;sessionVerified=false;show(screen);return;}
                    probeCheckedAt=System.currentTimeMillis();sessionVerified=verified;
                    probeStatus=verified?"Respuesta real comprobada · "+result.selected:"El proveedor respondió, pero no confirmó la prueba esperada. No se realizó otra consulta.";
                    show(screen);
                });
            }catch(Exception e){runOnUiThread(()->{if(providerProbe!=op||isDestroyed())return;providerProbe=null;busy=false;waiting.dismiss();sessionVerified=false;probeCheckedAt=System.currentTimeMillis();probeStatus="No se confirmó la conexión. "+safeFailure(e);show(screen);});}
        });
    }
    private void cancelProviderProbe(ConversationRequest op){
        if(providerProbe!=op)return;providerProbe=null;op.cancel();busy=false;sessionVerified=false;probeStatus="Prueba cancelada. No se reintentará.";probeCheckedAt=0;show(screen);
    }
    private void connections(){
        ScrollView scroll=pageScroll();LinearLayout content=column();scroll.addView(content);body.addView(scroll,new LinearLayout.LayoutParams(-1,-1));
        add(content,text("Conexiones",29,INK,true),2,4);add(content,text("Todas tus capacidades y su estado real, en un solo lugar.",14,MUTED,false),0,12);
        LinearLayout ai=card();add(ai,text("✦  NEXORA INTELLIGENCE",12,ACCENT,true),0,5);add(ai,text(directMode?direct.label():managedBound()?managedLabel():"Conecta tu cuenta",20,INK,true),0,7);
        add(ai,text(directMode?direct.plan()?"Las solicitudes elegibles usan tu plan de ChatGPT.":"Identidad verificada. El uso del plan no está autorizado.":managedSelected()?"Tu motor está administrado por Nexora. No necesitas configurar OpenClaw.":BuildConfig.NEXORA_PRIVATE_PILOT?"Conecta tus dispositivos a tu red privada. El motor está en tu PC.":"Inicia sesión en el navegador oficial de ChatGPT.",13,MUTED,false),0,8);
        if(configuredManaged()&&managedBound()){
            add(ai,text(managedStateLabel(),13,MUTED,false),0,5);
            add(ai,button(managedSelected()?"Administrar cuenta":managedAction(),managedSelected()?()->show(4):this::managedActionClicked,true),0,0);
        }else add(ai,button(directMode||managedSelected()?"Administrar cuenta":loginButton(),directMode||managedSelected()?()->show(4):this::accountPicker,true),0,0);
        if(draftAuthorized()){
            String last=probeScope.equals(currentScope())&&!probeStatus.isEmpty()?probeStatus+(probeCheckedAt>0?" · "+java.text.DateFormat.getDateTimeInstance().format(new Date(probeCheckedAt)):""):"El acceso al plan no equivale a una respuesta comprobada. Haz una prueba de conexión cuando quieras.";
            add(ai,text(last,13,MUTED,false),8,5);
            Button verify=button("Verificar IA real",this::confirmProviderProbe,false);verify.setEnabled(!busy);add(ai,verify,0,0);
        }
        add(content,ai,0,12);
        LinearLayout modelCard=card();add(modelCard,text("MODELO DE INTELIGENCIA",11,ACCENT,true),0,5);add(modelCard,text(config.automatic()?"Modo automático":"Modo manual",18,INK,true),0,5);add(modelCard,text("Decide qué agente usas y cómo se elige.",13,MUTED,false),0,7);add(modelCard,button("Modelos y modo automático",this::openModels,false),0,0);add(content,modelCard,0,12);
        boolean access=notificationAccess()&&automations.inboxEnabled();boolean serviceReady=access&&NotificationInboxService.connected();
        boolean waReady=serviceReady&&(automations.allowedPackage("com.whatsapp")||automations.allowedPackage("com.whatsapp.w4b"));
        boolean othersReady=serviceReady&&(automations.allowedPackage("com.google.android.gm")||automations.allowedPackage("com.google.android.apps.messaging")||automations.allowedPackage("org.telegram.messenger")||automations.allowedPackage("org.thoughtcrime.securesms"));
        add(content,text("MENSAJERÍA",11,TEAL,true),2,6);
        connectionCard(content,"WA","WhatsApp / Business",waReady?"Avisos permitidos":access?serviceReady?"No autorizado":"Esperando Android":"Acceso pendiente","Respuesta manual y regla automática si Android publica una acción compatible.",()->show(5),waReady);
        connectionCard(content,"✉","Gmail, Mensajes, Telegram y Signal",othersReady?"Avisos permitidos":access?serviceReady?"No autorizado":"Esperando Android":"Acceso pendiente","Lee solo las notificaciones que Android muestra; no el historial ni el buzón completo.",()->show(5),othersReady);
        add(content,text("DISPOSITIVO",11,TEAL,true),6,6);
        connectionCard(content,"▦","Agenda del dispositivo",DeviceCalendar.allowed(this)?"Permiso de lectura concedido":"Acceso pendiente","Consulta local de calendarios visibles y eventos. Nexora no sincroniza ni envía los datos de tu agenda a IA.",()->show(9),DeviceCalendar.allowed(this));
        connectionCard(content,"⚙","Android", "Acciones locales","Control de volumen y linterna, ajustes y calendario. Algunos permisos dependen de tu dispositivo.",()->show(1),true);
        connectionCard(content,"◉","Asistente digital",digitalAssistantHeld()?"Nexora es el asistente elegido":"Configurable en Android","Invoca Nexora con el gesto o botón del asistente del sistema cuando Android lo admite. No escucha de forma permanente.",this::configureDigitalAssistant,digitalAssistantHeld());
        LinearLayout controls=card();add(controls,text("Tus datos, tus permisos",18,INK,true),0,6);
        add(controls,button(access?"Administrar acceso":"Conectar notificaciones",access?()->{try{startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));}catch(Exception e){notice("Abre Ajustes.");}}:this::requestInbox,true),0,6);
        if(access)add(controls,button("Elegir aplicaciones",this::appPrivacyDialog,false),0,6);
        if(automations.inboxEnabled())add(controls,button("Desactivar bandeja y detener reglas",()->{automations.setInboxEnabled(false);NotificationInboxService.clear();proactive.setAlerts(false);show(3);},false),0,6);
        add(controls,button("Mi perfil y preferencias",()->show(4),false),0,0);add(content,controls,6,12);
    }
    private void openModels(){show(6);if(directMode?direct.plan():managedSelected())refreshModels();}
    private void refreshModels(){
        if((directMode?!direct.plan():!managedSelected())||catalogLoading||busy)return;
        catalogLoading=true;catalogStatus="Consultando catálogo…";show(6);
        final String origin=config.origin();final int gen=requestGeneration;final boolean official=directMode;
        worker.submit(()->{
            try{if(official){JSONArray incoming=ChatGptClient.models(direct);runOnUiThread(()->{if(isDestroyed()||gen!=requestGeneration||!directMode){catalogLoading=false;return;}catalogLoading=false;modelCatalog=incoming;catalogStatus=incoming.length()==0?"No hay modelos autorizados.":"Modelos disponibles para tu cuenta ChatGPT.";if(screen==6)show(6);});return;}JSONObject data=GatewayClient.models(origin,config.token());
                JSONArray incoming=data.getJSONArray("models");String defaultId=data.getString("default");
                if(!data.optBoolean("automatic")||incoming.length()<1||incoming.length()>12)throw new IllegalStateException("Catálogo inválido");
                HashSet<String> ids=new HashSet<>();for(int i=0;i<incoming.length();i++){JSONObject item=incoming.getJSONObject(i);String id=item.getString("id");Endpoint.model(id);if(!id.matches("openclaw(?:/[A-Za-z0-9_.-]{1,64})?")||!ids.add(id)||item.getString("label").length()>80)throw new IllegalStateException("Catálogo inválido");}
                if(!ids.contains(defaultId))throw new IllegalStateException("Catálogo inválido");
                runOnUiThread(()->{if(isDestroyed()||gen!=requestGeneration||!origin.equals(config.origin())){catalogLoading=false;return;}catalogLoading=false;modelCatalog=incoming;if(!ids.contains(config.manualModel()))config.manualModel(defaultId);catalogStatus="Catálogo configurado para esta instancia. Acceso del proveedor sujeto a verificación.";if(screen==6)show(6);});
            }catch(Exception ex){runOnUiThread(()->{if(isDestroyed()||gen!=requestGeneration||!origin.equals(config.origin())){catalogLoading=false;return;}catalogLoading=false;modelCatalog=new JSONArray();catalogStatus="No se pudo cargar el catálogo. Comprueba tu conexión.";if(screen==6)show(6);});}
        });
    }
    private void modelPanel(){
        ScrollView sc=pageScroll();LinearLayout content=column();sc.addView(content);body.addView(sc,new LinearLayout.LayoutParams(-1,-1));
        add(content,text("Inteligencia a tu medida",27,INK,true),2,4);add(content,text("Elige cómo Nexora utiliza los modelos de tu propia cuenta.",14,MUTED,false),0,12);
        LinearLayout c=card();add(c,text("✦  MODO DE SELECCIÓN",11,ACCENT,true),0,5);
        Switch automatic=new Switch(this);automatic.setText("Modo automático");automatic.setTextColor(INK);automatic.setTextSize(17);automatic.setChecked(config.automatic());automatic.setOnCheckedChangeListener((b,v)->{config.automatic(v);show(6);});add(c,automatic,4,8);
        add(c,text(config.automatic()?(directMode?"Nexora usará el primer modelo que el proveedor publique en el catálogo de tu cuenta.":"Nexora elegirá entre los agentes aprobados, priorizando rapidez en tareas simples y capacidad en solicitudes complejas."):"Tú eliges el agente que se utilizará en todas tus solicitudes hasta que lo cambies.",14,MUTED,false),0,8);
        if(!lastRoute.isEmpty())add(c,text("Último agente: "+lastRoute,13,TEAL,true),4,0);add(content,c,0,12);
        LinearLayout m=card();add(m,text("Seleccionar agente",19,INK,true),0,5);
        add(m,text(config.automatic()?"Selección manual bloqueada por modo automático.":(directMode?direct.plan():managedSelected())?"Selecciona un agente del catálogo disponible.":"Vincula tu cuenta para habilitar la selección.",13,MUTED,false),0,8);
        boolean enabled=(directMode?direct.plan():managedSelected())&&!config.automatic()&&!catalogLoading&&modelCatalog.length()>0;
        for(int i=0;i<modelCatalog.length();i++){
            JSONObject item=modelCatalog.optJSONObject(i);if(item==null)continue;String id=item.optString("id"),label=item.optString("label"),tier=item.optString("tier");
            RadioButton choice=new RadioButton(this);choice.setText(label+(directMode?"":tier.equals("fast")?" · Rápido":tier.equals("advanced")?" · Avanzado":" · Equilibrado"));choice.setTextColor(enabled?INK:MUTED);choice.setChecked(!config.automatic()&&id.equals(directMode?directManualModel():config.manualModel()));choice.setEnabled(enabled);choice.setOnClickListener(v->{if(!config.automatic()){if(directMode){try{direct.selectModel(id);}catch(Exception ex){notice("No se pudo guardar la selección.");}}else config.manualModel(id);show(6);}});add(m,choice,4,4);
        }
        if(modelCatalog.length()==0){Button unavailable=button("Agente predeterminado · no disponible",()->{},false);unavailable.setEnabled(false);unavailable.setAlpha(.55f);add(m,unavailable,4,4);}
        add(m,text(!(directMode?direct.plan():managedSelected())?"Vincula tu cuenta para consultar los modelos configurados.":catalogStatus.isEmpty()?"Consulta los modelos configurados para tu cuenta.":catalogStatus,12,MUTED,false),5,5);
        if(directMode?direct.plan():managedSelected()){Button refresh=button(catalogLoading?"Consultando…":"Actualizar modelos",this::refreshModels,false);refresh.setEnabled(!catalogLoading);add(m,refresh,4,0);}
        else add(m,button(loginButton(),this::accountPicker,true),4,0);
        add(content,m,0,12);
        LinearLayout note=card();add(note,text("Uso y límites",18,INK,true),0,4);add(note,text("Tu proveedor determina qué modelos y cuotas tienes. Nexora no compra créditos ni cambia a un proveedor de pago automáticamente.",13,MUTED,false),0,0);add(content,note,0,10);
        add(content,button("Volver a conexiones",()->show(3),false),0,8);
    }
    private void connectionCard(LinearLayout parent,String icon,String title,String status,String detail,Runnable action,boolean active){
        LinearLayout c=card();LinearLayout header=row();TextView badge=text(icon,15,active?TEAL:ACCENT,true);badge.setGravity(Gravity.CENTER);badge.setBackground(round(palette.tint(),22));header.addView(badge,new LinearLayout.LayoutParams(dp(46),dp(46)));LinearLayout t=column();t.setPadding(dp(10),0,0,0);add(t,text(title,16,INK,true),0,3);add(t,text("● "+status,12,active?TEAL:MUTED,true),0,0);header.addView(t,new LinearLayout.LayoutParams(0,-2,1));add(c,header,0,7);add(c,text(detail,13,MUTED,false),0,7);add(c,button("Administrar",action,false),0,0);add(parent,c,0,8);
    }
    private void inbox(){
        ScrollView sc=pageScroll();LinearLayout content=column();sc.addView(content);body.addView(sc,new LinearLayout.LayoutParams(-1,-1));
        add(content,text("Mensajería inteligente",27,INK,true),2,4);add(content,text("Define cómo responder y conserva el control de tus mensajes.",14,MUTED,false),0,12);
        boolean access=notificationAccess()&&automations.inboxEnabled();
        if(automations.contextual()&&!NotificationInboxService.contextualLive())automations.stop();
        if(drafting){LinearLayout pending=card();add(pending,text("✦  Generando borrador IA",18,INK,true),0,4);add(pending,text("Se solicitó el texto autorizado. No se enviará ninguna respuesta a WhatsApp automáticamente.",13,MUTED,false),0,5);add(pending,button("Descartar resultado",()->{draftEpoch++;notice("Se descartará el resultado. La solicitud ya autorizada puede terminar en el servidor.");},false),0,0);add(content,pending,0,8);}
        LinearLayout rule=card();add(rule,text("RESPUESTA AUTOMÁTICA",12,TEAL,true),0,5);add(rule,text(automations.active()?(automations.contextual()?"IA contextual activa":automations.meeting()?"Modo reunión activo":"En funcionamiento"):"En pausa",21,INK,true),0,6);
        if(automations.active()){
            add(rule,text(automations.target()+"  •  hasta "+android.text.format.DateFormat.format("HH:mm",automations.expires()),15,TEAL,true),0,5);
            add(rule,text(automations.contextual()?NotificationInboxService.contextualStatus():automations.template(),14,INK,false),0,6);add(rule,button("Detener ahora",()->{automations.stop();show(5);},true),0,6);
        }else add(rule,text("Selecciona una conversación compatible de la bandeja. Activa una respuesta fija o una IA contextual limitada a saludos y disponibilidad. Nexora se identifica como asistente. No atiende llamadas de voz.",14,MUTED,false),0,6);
        add(rule,text("Acciones entregadas a Android: "+automations.sentCount()+"\n"+automations.lastResult(),12,MUTED,false),4,0);add(content,rule,0,10);
        if(!access){add(content,button("Permitir acceso a notificaciones",this::requestInbox,true),4,8);add(content,text("Sin acceso, Nexora no recibe ni responde mensajes.",13,MUTED,false),0,10);return;}
        LinearLayout privacy=card();add(privacy,text("Aplicaciones permitidas",18,INK,true),0,4);
        add(privacy,text(automations.selectedApps().size()+" de "+ReplyPolicy.READABLE.size()+" aplicaciones autorizadas. Las demás se descartan antes de leer sus avisos.",13,MUTED,false),0,5);
        add(privacy,button("Elegir aplicaciones",this::appPrivacyDialog,true),0,0);add(content,privacy,0,8);
        if(!NotificationInboxService.connected()){add(content,text("Android aún no ha conectado el servicio. Comprueba que Nexora esté autorizada.",14,MUTED,false),0,6);}
        add(content,button("Actualizar bandeja",()->{NotificationInboxService.refreshActive();show(5);},false),2,8);
        List<NotificationInboxService.Entry> entries=NotificationInboxService.snapshot();add(content,text("AVISOS ACTIVOS  •  "+entries.size(),12,TEAL,true),4,8);
        if(entries.isEmpty())add(content,text("Cuando llegue una notificación compatible aparecerá aquí. No se lee el historial de tus conversaciones.",14,MUTED,false),3,10);
        add(content,text("Borradores con IA: solo mensajes individuales recientes, con aprobación para compartir el texto y revisión antes de responder. "+(directMode?(direct.plan()?"Usa tu plan de ChatGPT con aprobación individual.":"Autoriza el uso del plan ChatGPT para generar un borrador."):managedSelected()?"Usa tu agente configurado.":"Vincula tu cuenta de IA para generar un borrador."),13,MUTED,false),2,8);
        for(NotificationInboxService.Entry e:entries){LinearLayout card=card();add(card,text(NotificationInboxService.appLabel(e.pkg)+"   •   "+android.text.format.DateFormat.format("HH:mm",e.time),11,TEAL,true),0,5);add(card,text(e.title,17,INK,true),0,5);add(card,text(e.text,14,MUTED,false),0,8);
            if(e.canReply)add(card,button("Responder con revisión",()->manualReply(e),false),3,5);
            if(ReplyDraftPolicy.eligible(e.draftSnapshot(),System.currentTimeMillis())){
                Button generate=button("✦  Generar borrador con IA",()->draftDialog(e),true);generate.setEnabled(!busy);add(card,generate,2,5);
            }else if(e.canReply)add(card,text("Borrador IA no disponible: requiere un mensaje individual reciente y texto completo.",12,MUTED,false),0,4);
            if(e.canAutomate){add(card,button("Modo reunión",()->ruleDialog(e,true),true),2,5);add(card,button("✦  IA contextual temporal",()->contextRuleDialog(e),false),2,5);add(card,button("Crear regla para esta conversación",()->ruleDialog(e,false),false),2,0);}
            else if(ReplyPolicy.supportedApp(e.pkg))add(card,text("Automático no disponible: Android no identifica de forma inequívoca una conversación individual y su acción de respuesta.",12,MUTED,false),2,0);
            add(content,card,0,9);
        }
        add(content,button("Desactivar y borrar bandeja local",()->{automations.setInboxEnabled(false);NotificationInboxService.clear();proactive.setAlerts(false);show(5);},false),4,10);
    }
    private void appPrivacyDialog(){
        if(!notificationAccess()||!automations.inboxEnabled()){requestInbox();return;}
        String[] pkgs=ReplyPolicy.READABLE.toArray(new String[0]);String[] labels=new String[pkgs.length];boolean[] enabled=new boolean[pkgs.length];
        for(int i=0;i<pkgs.length;i++){labels[i]=NotificationInboxService.appLabel(pkgs[i]);enabled[i]=automations.allowedPackage(pkgs[i]);}
        new AlertDialog.Builder(this).setTitle("Elegir aplicaciones").setMultiChoiceItems(labels,enabled,(d,i,v)->enabled[i]=v)
            .setNegativeButton("Cancelar",null).setPositiveButton("Guardar selección",(d,w)->{try{
                if(!notificationAccess()||!automations.inboxEnabled()){notice("Se perdió el acceso a notificaciones.");return;}
                Set<String> selected=new HashSet<>();for(int i=0;i<pkgs.length;i++)if(enabled[i])selected.add(pkgs[i]);draftEpoch++;automations.setPackages(selected);ProactiveAlertManager.cancel(this);
                NotificationInboxService.clear();NotificationInboxService.refreshActive();show(screen);
            }catch(RuntimeException ex){notice(ex.getMessage());}}).show();
    }
    private boolean draftAuthorized(){return directMode?direct.plan():managedSelected();}
    private String draftStamp(){return directMode?direct.sessionStamp():"managed:"+config.sessionStamp();}
    private String draftOrigin(){return directMode?ChatGptProtocol.RESOURCE:config.origin();}
    private String draftModel(){return directMode?directRequestedModel():config.requestedModel();}
    private boolean draftCurrent(NotificationInboxService.Entry e,int epoch,String stamp,String origin,ReplyDraftPolicy.Request request){
        return epoch==draftEpoch&&draftAuthorized()&&directMode==request.official()&&ReplyDraftPolicy.sameSession(stamp,draftStamp())&&origin.equals(draftOrigin())&&request.model().equals(draftModel())&&notificationAccess()&&automations.allowedPackage(e.pkg)&&!automations.active()&&NotificationInboxService.isCurrentDraft(e);
    }
    private String draftGate(NotificationInboxService.Entry e,int epoch,String stamp){
        if(screen!=5||draftEpoch!=epoch||isFinishing()||isDestroyed())return "Se canceló la revisión. Abre nuevamente el mensaje.";
        if(!draftAuthorized())return "Vincula tu cuenta o autoriza el uso del plan de IA primero.";
        if(!ReplyDraftPolicy.sameSession(stamp,draftStamp()))return "La sesión cambió. Se descartó el borrador.";
        if(!notificationAccess()||!automations.allowedPackage(e.pkg)||!NotificationInboxService.connected())return "El acceso a esta aplicación fue revocado.";
        if(automations.active())return "Detén tu regla automática antes de generar o enviar un borrador IA.";
        if(!NotificationInboxService.isCurrentDraft(e))return "El mensaje cambió, desapareció o ya no es reciente. Actualiza la bandeja.";
        return null;
    }
    private void draftDialog(NotificationInboxService.Entry e){
        if(busy){notice("Espera a que termine la solicitud actual.");return;}
        if(!draftAuthorized()){
            new AlertDialog.Builder(this).setTitle("Vincula tu cuenta de IA").setMessage("Los borradores personalizados requieren un servicio Nexora autorizado o el uso del plan ChatGPT. Puedes responder manualmente sin vincular una cuenta.").setNegativeButton("Cancelar",null).setPositiveButton("Ir a conexiones",(d,w)->show(3)).show();return;
        }
        final int epoch=++draftEpoch;final String stamp=draftStamp();String blocked=draftGate(e,epoch,stamp);if(blocked!=null){notice(blocked);return;}
        LinearLayout panel=column();panel.setPadding(dp(20),dp(8),dp(20),dp(10));
        add(panel,text(NotificationInboxService.appLabel(e.pkg)+" · "+e.title,16,INK,true),0,5);
        add(panel,text("Mensaje seleccionado",12,TEAL,true),0,3);add(panel,text(e.text,15,INK,false),0,9);
        add(panel,text("Tono opcional (máx. 200)",13,MUTED,true),0,4);EditText style=field("","Ej. Cordial y breve",false);style.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);style.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(ReplyDraftPolicy.STYLE_MAX)});add(panel,style,0,8);
        add(panel,text("Contexto opcional (máx. 1000)",13,MUTED,true),0,4);EditText context=field("","Ej. Estaré disponible por la tarde",false);context.setSingleLine(false);context.setMaxLines(4);context.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES|InputType.TYPE_TEXT_FLAG_MULTI_LINE);context.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(ReplyDraftPolicy.CONTEXT_MAX)});add(panel,context,0,7);
        add(panel,text("No se compartirá el nombre del contacto, su identificador ni su historial. El contexto que escribas también se compartirá.",12,MUTED,false),0,4);
        ScrollView scroll=new ScrollView(this);scroll.addView(panel);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Preparar borrador con IA").setView(scroll).setNegativeButton("Cancelar",null).setPositiveButton("Revisar datos",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String reason=draftGate(e,epoch,stamp);if(reason!=null){notice(reason);dialog.dismiss();return;}
            try{
                ReplyDraftPolicy.Request request=new ReplyDraftPolicy.Request(draftModel(),e.text,style.getText().toString(),context.getText().toString(),directMode);
                final String origin=draftOrigin();dialog.dismiss();confirmDraftShare(e,epoch,stamp,origin,request);
            }catch(IllegalArgumentException ex){notice(ex.getMessage());}
        }));dialog.show();
    }
    private void confirmDraftShare(NotificationInboxService.Entry e,int epoch,String stamp,String origin,ReplyDraftPolicy.Request request){
        LinearLayout panel=column();panel.setPadding(dp(20),dp(8),dp(20),dp(10));
        add(panel,text("Compartir únicamente estos datos con tu proveedor de IA mediante Nexora:",14,INK,true),0,8);
        add(panel,text("AGENTE SOLICITADO",11,TEAL,true),0,3);add(panel,text(request.model().equals("auto")?"Modo automático":request.model(),13,INK,false),0,8);
        add(panel,text("TEXTO DEL MENSAJE",11,TEAL,true),0,3);add(panel,text(request.message(),15,INK,false),0,8);
        add(panel,text("TONO",11,TEAL,true),0,3);add(panel,text(request.style().isEmpty()?"(Sin tono adicional)":request.style(),14,INK,false),0,8);
        add(panel,text("CONTEXTO",11,TEAL,true),0,3);add(panel,text(request.context().isEmpty()?"(Sin contexto adicional)":request.context(),14,INK,false),0,8);
        add(panel,text("Servicio: "+origin+"\nPuede usar la cuota de tu proveedor. Nunca envía el mensaje por ti sin tu confirmación posterior.",12,MUTED,false),0,4);
        ScrollView scroll=new ScrollView(this);scroll.addView(panel);
        new AlertDialog.Builder(this).setTitle("Autorizar generación IA").setView(scroll).setNegativeButton("Cancelar",null).setPositiveButton("Compartir y generar",(d,w)->generateDraft(e,epoch,stamp,origin,request)).show();
    }
    private void generateDraft(NotificationInboxService.Entry e,int epoch,String stamp,String origin,ReplyDraftPolicy.Request request){
        String blocked=draftGate(e,epoch,stamp);if(blocked!=null){notice(blocked);return;}
        if(busy||!draftCurrent(e,epoch,stamp,origin,request)){notice("La sesión o selección cambió. Revisa de nuevo.");return;}
        busy=true;drafting=true;show(5);
        worker.submit(()->{
            ReplyDraftPolicy.Result result=null;String failure=null;
            try{
                if(!draftCurrent(e,epoch,stamp,origin,request))throw new java.io.IOException("La revisión dejó de estar vigente.");
                if(request.official())result=ChatGptClient.draft(direct,request,()->draftCurrent(e,epoch,stamp,origin,request));
                else {
                    String token=config.token();
                    if(!draftCurrent(e,epoch,stamp,origin,request))throw new java.io.IOException("La revisión dejó de estar vigente.");
                    ReplyDraftPolicy.Result received=GatewayClient.replyDraft(origin,token,request);
                    if(!draftCurrent(e,epoch,stamp,origin,request))throw new java.io.IOException("La revisión dejó de estar vigente.");
                    if(!GatewayClient.health(origin,token).optBoolean("ready"))throw new java.io.IOException("La sesión ya no pudo verificarse.");
                    if(!draftCurrent(e,epoch,stamp,origin,request))throw new java.io.IOException("La revisión dejó de estar vigente.");
                    result=received;
                }
            }catch(Exception ex){failure=draftError(ex);}
            final ReplyDraftPolicy.Result completed=result;final String error=failure;
            runOnUiThread(()->{
                if(isDestroyed())return;busy=false;drafting=false;
                if(screen!=5||epoch!=draftEpoch){show(screen);return;}
                show(5);String reason=draftGate(e,epoch,stamp);
                if(reason!=null){notice(reason);return;}
                if(!draftCurrent(e,epoch,stamp,origin,request)){notice("La sesión o selección cambió. Se descartó el borrador.");return;}
                if(completed==null){new AlertDialog.Builder(this).setTitle("No se generó un borrador").setMessage(error+"\nNo se envió ninguna respuesta a WhatsApp.").setPositiveButton("Entendido",null).show();return;}
                if(completed.needsReview()){new AlertDialog.Builder(this).setTitle("Revisión necesaria").setMessage("El agente no ofreció una respuesta segura. No se inventó ningún texto ni se envió nada. Puedes responder manualmente.").setPositiveButton("Entendido",null).show();return;}
                replyEditor(e,completed.draft(),completed.selected(),epoch,stamp);
            });
        });
    }
    private String draftError(Exception ex){
        if(ex instanceof java.net.SocketTimeoutException)return "El servicio tardó demasiado. No se reintentó automáticamente.";
        String message=ex.getMessage();
        if(ex instanceof java.io.IOException&&message!=null&&(message.equals("La revisión dejó de estar vigente.")||message.equals("La sesión ya no pudo verificarse.")||message.equals("Tu servicio o agente aún no autoriza borradores con IA.")||message.equals("Acceso vencido o invitación no válida.")||message.equals("Demasiados intentos. Espera un momento.")||message.equals("El servicio devolvió un borrador no válido.")||message.equals("Respuesta demasiado grande.")||message.equals(ChatGptProtocol.usageError())||message.matches("No se pudo completar la conexión \\(\\d{3}\\)\\.")))return message;
        return "No se pudo generar un borrador seguro. Comprueba tu conexión y permisos.";
    }
    private void manualReply(NotificationInboxService.Entry e){replyEditor(e,"","",-1,"");}
    private void replyEditor(NotificationInboxService.Entry e,String initial,String selected,int epoch,String stamp){
        boolean ai=epoch>=0;if(ai){String blocked=draftGate(e,epoch,stamp);if(blocked!=null){notice(blocked);return;}}
        EditText answer=field(initial,"Escribe la respuesta",false);answer.setSingleLine(false);answer.setMaxLines(5);answer.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        AlertDialog editor=new AlertDialog.Builder(this).setTitle(ai?"Revisar borrador IA":"Responder a "+e.title)
            .setMessage(NotificationInboxService.appLabel(e.pkg)+" · "+e.title+(ai?"\nAgente: "+selected+"\nEdita el texto sugerido (máximo 500 caracteres para enviar). Todavía no se ha enviado nada.":" · el destinatario es la conversación identificada en esta notificación."))
            .setView(answer).setNegativeButton("Cancelar",null).setPositiveButton("Revisar",null).create();
        editor.setOnShowListener(d->editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(ai){String blocked=draftGate(e,epoch,stamp);if(blocked!=null){notice(blocked);editor.dismiss();return;}}
            final String msg;try{msg=ReplyDraftPolicy.approvedText(answer.getText().toString());}catch(IllegalArgumentException ex){answer.setError(ex.getMessage());return;}
            new AlertDialog.Builder(this).setTitle("Confirmar envío a "+e.title).setMessage(NotificationInboxService.appLabel(e.pkg)+" · "+android.text.format.DateFormat.format("HH:mm",e.time)+"\n\n"+msg)
                .setNegativeButton("Seguir editando",null).setPositiveButton("Enviar",(dd,ww)->{
                    if(ai){String blocked=draftGate(e,epoch,stamp);if(blocked!=null){notice(blocked);editor.dismiss();return;}}
                    boolean ok=ai?NotificationInboxService.draftReply(e,msg):NotificationInboxService.manualReply(e,msg);
                    if(ai)draftEpoch++;editor.dismiss();
                    notice(ok?"Respuesta entregada a Android. Confirma envío en WhatsApp.":"La notificación cambió o Android rechazó la respuesta.");show(5);
                }).show();
        }));editor.show();
    }
    private void contextRuleDialog(NotificationInboxService.Entry e){
        if(busy){notice("Espera a que termine tu solicitud actual.");return;}
        if(!directMode||!direct.plan()){new AlertDialog.Builder(this).setTitle("Conecta ChatGPT").setMessage("Por ahora la IA contextual automática requiere tu cuenta ChatGPT con inferencia autorizada. OpenClaw sigue disponible para borradores revisados.").setNegativeButton("Cancelar",null).setPositiveButton("Ir a cuenta",(d,w)->accountPicker()).show();return;}
        if(!NotificationInboxService.isCurrentRule(e)){notice("No se pudo validar esta conversación. Actualiza la bandeja.");return;}
        final String stamp=direct.sessionStamp(),model=directRequestedModel();
        if(model.isEmpty()){notice("Elige un modelo autorizado en Conexiones.");return;}
        LinearLayout panel=column();panel.setPadding(dp(20),dp(8),dp(20),dp(8));
        add(panel,text("Conversación: "+e.title,16,INK,true),0,6);
        add(panel,text("Escribe el estado EXACTO que Nexora puede comunicar en tercera persona. La IA variará únicamente el saludo o acuse de recibo; no inventará información, aceptará compromisos ni responderá a otros temas.",13,MUTED,false),0,8);
        EditText status=field("","Ej. Oliver está en una reunión y revisará tu mensaje.",false);status.setSingleLine(false);status.setMaxLines(4);status.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES|InputType.TYPE_TEXT_FLAG_MULTI_LINE);status.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(160)});add(panel,status,0,8);
        Spinner duration=new Spinner(this);duration.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"15 minutos","1 hora"}));add(panel,duration,0,8);
        add(panel,text("Permiso temporal: solo futuros saludos y preguntas sencillas de disponibilidad de esta conversación individual. Compartiré su texto con tu cuenta IA (no nombres, IDs ni historial). Puede consumir cuota. Máximo una respuesta cada 15 min y tres por hora. Los demás mensajes requieren revisión. Se detiene al revocar, cambiar sesión, expirar o detener el servicio.",13,MUTED,false),0,8);
        CheckBox alerts=new CheckBox(this);alerts.setText("Avisarme cuando un mensaje requiere revisión (sin mostrar el contenido).");alerts.setTextColor(INK);alerts.setChecked(false);add(panel,alerts,3,0);
        ScrollView review=pageScroll();review.addView(panel);AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Autorizar IA contextual temporal").setView(review).setNegativeButton("Cancelar",null).setPositiveButton("Activar regla IA",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(!directMode||!direct.plan()||!stamp.equals(direct.sessionStamp())||!model.equals(directRequestedModel())||!notificationAccess()||!NotificationInboxService.isCurrentRule(e)){dialog.dismiss();notice("La autorización o conversación cambió.");return;}
            try{
                if(!NotificationInboxService.armContextual(e,status.getText().toString(),model,stamp,duration.getSelectedItemPosition()==0?15:60,alerts.isChecked())){notice("No se pudo activar la regla. No se enviará nada.");return;}
                dialog.dismiss();show(5);
            }catch(RuntimeException ex){status.setError(ex.getMessage()==null?"Revisa el estado.":ex.getMessage());}
        }));dialog.show();
    }
    private void ruleDialog(NotificationInboxService.Entry e,boolean meeting){
        if(!e.canAutomate||!notificationAccess()||!NotificationInboxService.isCurrentRule(e)){notice("Esta conversación cambió o no admite la regla automática.");show(5);return;}
        LinearLayout panel=column();panel.setPadding(dp(20),dp(6),dp(20),dp(8));
        if(meeting)add(panel,text("Inicio fijo: "+ReplyPolicy.MEETING_PREFIX,14,TEAL,true),0,6);
        EditText message=field(meeting?"Está en una reunión y te responderá cuando esté disponible.":"Hola, ahora mismo no puedo responder. Te escribo luego.","Respuesta automática",false);message.setSingleLine(false);message.setMaxLines(4);message.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);add(panel,message,0,8);
        Spinner duration=new Spinner(this);duration.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"15 minutos","1 hora","4 horas"}));add(panel,text("Duración",12,MUTED,true),0,3);add(panel,duration,0,5);
        AlertDialog editor=new AlertDialog.Builder(this).setTitle((meeting?"Modo reunión para ":"Regla para ")+e.title)
            .setMessage("Solo esta conversación individual, mensajes nuevos y máximo una respuesta cada 15 minutos (3 por hora). Nunca grupos ni mensajes antiguos."+(meeting?" Nexora se identificará como tu asistente; solo texto, no llamadas.":""))
            .setView(panel).setNegativeButton("Cancelar",null).setPositiveButton("Revisar",null).create();
        editor.setOnShowListener(d->editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            final String msg;int minutes=new int[]{15,60,240}[duration.getSelectedItemPosition()];
            try{msg=meeting?ReplyPolicy.meetingTemplate(message.getText().toString()):ReplyDraftPolicy.approvedText(message.getText().toString());}
            catch(IllegalArgumentException ex){message.setError(ex.getMessage());return;}
            if(!notificationAccess()||!NotificationInboxService.isCurrentRule(e)){editor.dismiss();notice("La conversación cambió o perdió permiso.");show(5);return;}
            new AlertDialog.Builder(this).setTitle(meeting?"Activar modo reunión":"Activar regla automática")
                .setMessage("Destinatario: "+e.title+" ("+NotificationInboxService.appLabel(e.pkg)+")\nDuración: "+minutes+" minutos\nRespuesta exacta:\n"+msg+"\n\nLa regla sustituye cualquier regla temporal activa y puede detenerse en el panel.")
                .setNegativeButton("Seguir editando",null).setPositiveButton("Activar",(dd,ww)->{
                    if(!notificationAccess()||!NotificationInboxService.isCurrentRule(e)){editor.dismiss();notice("La conversación cambió o perdió permiso.");show(5);return;}
                    try{automations.enable(e.pkg,e.shortcut,e.sender,e.title,msg,minutes,meeting);editor.dismiss();show(5);notice(meeting?"Modo reunión activo para esta conversación.":"Regla activada para mensajes nuevos.");}
                    catch(Exception ex){notice("No se pudo activar la regla.");}
                }).show();
        }));editor.show();
    }
    private void torch(boolean enable,boolean inChat){
        if(checkSelfPermission(android.Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){pendingTorch=enable;pendingTorchChat=inChat;if(inChat)notice("Android solicita permiso de cámara para la linterna.");requestPermissions(new String[]{android.Manifest.permission.CAMERA},121);return;}
        try{android.hardware.camera2.CameraManager cm=(android.hardware.camera2.CameraManager)getSystemService(CAMERA_SERVICE);for(String id:cm.getCameraIdList()){android.hardware.camera2.CameraCharacteristics c=cm.getCameraCharacteristics(id);if(Boolean.TRUE.equals(c.get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE))){cm.setTorchMode(id,enable);actionOutcome(inChat,true,enable?"Linterna encendida":"Linterna apagada");return;}}actionOutcome(inChat,false,"Este dispositivo no tiene flash disponible.");}catch(Exception e){actionOutcome(inChat,false,"No se pudo controlar la linterna.");}
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){super.onRequestPermissionsResult(request,permissions,results);if(request==121){if(results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED)torch(pendingTorch,pendingTorchChat);else if(pendingTorchChat)finishTurn("error","Permiso de cámara denegado; no se cambió la linterna.");pendingTorchChat=false;}if(request==122){String id=pendingReminderId;long when=pendingReminderAt;int interval=pendingFollowInterval,repeats=pendingFollowRepeats;pendingReminderId=null;pendingReminderAt=0;pendingFollowInterval=0;pendingFollowRepeats=0;if(id!=null&&results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED)scheduleReminder(id,when,interval,repeats);else notice("No se programó el aviso: permiso de notificaciones no concedido.");}if(request==124){if(screen==0&&pendingChatReminder!=null&&awaitingChatPermission){if(results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED)createChatReminder();else{pendingChatReminder=null;awaitingChatPermission=false;finishTurn("error","Permiso de notificaciones denegado. No se creó el recordatorio.");}}}if(request==126){if(screen==9){if(results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED)loadDeviceCalendars();else{clearCalendar();calendarStatus="No se concedió lectura del calendario.";show(9);}}}if(request==125){if(screen==0&&pendingDelegation!=null&&awaitingChatPermission){awaitingChatPermission=false;if(results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED)applyDelegation();else{pendingDelegation=null;finishTurn("error","Permiso denegado. No se creó ninguna tarea del plan.");}}}if(request==123&&pendingAlertOptIn){pendingAlertOptIn=false;if(results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED)enableSuggestionAlerts();else{notice("Avisos de sugerencias desactivados.");show(8);}}}
    private void settings(){
        ScrollView sc=pageScroll();LinearLayout content=column();sc.addView(content);body.addView(sc,new LinearLayout.LayoutParams(-1,-1));
        add(content,text("Tu espacio",28,INK,true),2,4);add(content,text("Personaliza cómo te acompaña Nexora.",14,MUTED,false),0,12);
        LinearLayout account=card();add(account,text("Cuenta y asistente",18,INK,true),0,5);
        add(account,text(directMode?direct.label():managedBound()?managedLabel():"Sin cuenta vinculada",15,directMode||managedSelected()?TEAL:MUTED,true),0,7);
        if(directMode)add(account,text(direct.plan()?"Las solicitudes elegibles usan tu plan de ChatGPT.":"Identidad verificada; uso del plan no autorizado.",13,MUTED,false),0,6);
        if(configuredManaged()&&managedBound()){
            add(account,text(managedStateLabel(),13,MUTED,false),0,6);
            add(account,button(managedAction(),this::managedActionClicked,true),4,6);
            if(managedState!=ManagedSession.State.READY&&managedState!=ManagedSession.State.EXPIRED)add(account,button("Volver a conectar",this::startManagedLogin,false),0,6);
            add(account,button("Cerrar sesión Nexora",this::disconnect,false),0,6);
        }else add(account,button(directMode?"Cambiar cuenta o renovar":loginButton(),this::accountPicker,true),4,6);
        if(directMode){add(account,button("Uso de mi plan",()->openOfficial("https://chatgpt.com/settings/usage"),false),0,6);add(account,button("Cerrar sesión ChatGPT",this::logoutDirect,false),0,6);}
        if(!configuredManaged())add(account,button("Conexión avanzada · OpenClaw",this::advancedConnection,false),0,0);
        add(content,account,0,10);add(content,button("Modelos y modo automático",this::openModels,false),0,10);
        LinearLayout appearance=card();add(appearance,text("Aspecto",18,INK,true),0,4);
        add(appearance,text("Tema: "+themeMode.label+" · "+(darkAppearance?"Oscuro activo":"Claro activo"),13,MUTED,false),0,6);
        LinearLayout modes=row();for(ThemeMode mode:ThemeMode.values()){
            boolean active=mode==themeMode;Button option=button(mode.label,()->selectTheme(mode),active);option.setSelected(active);
            option.setContentDescription("Tema "+mode.label);option.setTextSize(13);option.setPadding(dp(6),dp(9),dp(6),dp(9));
            LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(0,-2,1);size.rightMargin=mode==ThemeMode.DARK?0:dp(4);modes.addView(option,size);
        }
        add(appearance,modes,0,6);add(appearance,text("Sistema sigue tu configuración de Android. Puedes cambiarlo sin afectar tu cuenta.",12,MUTED,false),0,0);add(content,appearance,0,10);
        LinearLayout c=card();add(c,text("Personalización",18,INK,true),0,6);EditText name=field(config.name(),"Nombre del asistente",false);name.setInputType(InputType.TYPE_CLASS_TEXT);add(c,text("¿Cómo quieres llamarme?",13,MUTED,false),0,5);add(c,name,0,8);
        Switch voice=new Switch(this);voice.setText("Leer respuestas en voz alta");voice.setTextColor(INK);voice.setChecked(config.speak());add(c,voice,0,8);add(c,button("Guardar preferencias",()->{config.saveProfile(name.getText().toString(),voice.isChecked());notice("Preferencias guardadas.");show(4);},true),4,0);add(content,c,0,10);
        LinearLayout privacy=card();add(privacy,text("Permisos y privacidad",18,INK,true),0,6);add(privacy,text("Las tareas se guardan en el teléfono. Solo las aplicaciones que habilites pueden aportar notificaciones. Un mensaje se comparte sólo si apruebas un borrador IA o activas una regla contextual temporal para esa conversación. Las reglas tienen límite, caducidad y pausa. No escuchamos en segundo plano.",14,MUTED,false),0,8);
        Switch saved=new Switch(this);saved.setText("Guardar conversación cifrada");saved.setTextColor(INK);saved.setChecked(vault.enabled());saved.setOnCheckedChangeListener((b,v)->{
            vault.enabled(v);if(v)persistConversation();else{history.clear();pendingCommand=null;pendingChatReminder=null;reminderClarification=null;awaitingChatPermission=false;clearDelegation();notice("Historial local borrado.");}
        });saved.setEnabled(!busy);add(privacy,saved,0,6);
        add(privacy,text("El historial se guarda por cuenta y no se comparte entre proveedores. En conversación IA, hasta 10 turnos completados y dentro de los límites de longitud se envían como contexto; las acciones locales, mensajes fallidos y borradores de WhatsApp no.",13,MUTED,false),0,7);
        add(privacy,button("Borrar todos los historiales",()->{if(busy)return;new AlertDialog.Builder(this).setTitle("Borrar todo el historial").setMessage("Elimina todas las conversaciones de este teléfono, sin borrar las tareas ni cuentas.").setNegativeButton("Cancelar",null).setPositiveButton("Borrar",(d,w)->{vault.clearAll();history.clear();pendingCommand=null;pendingChatReminder=null;reminderClarification=null;awaitingChatPermission=false;clearDelegation();notice("Historiales borrados.");}).show();},false),0,5);
        add(privacy,button("Asistente digital de Android",()->{try{startActivity(new Intent(Settings.ACTION_VOICE_INPUT_SETTINGS));}catch(Exception e){notice("Busca Asistente digital en Ajustes.");}},false),3,0);add(content,privacy,0,10);
        add(content,text("Nexora Assistant  •  " + (BuildConfig.DEBUG?"0.16 Preview":"0.16") + (configuredManaged()?"\nConecta tu cuenta para utilizar el servicio administrado de Nexora.":"\nChatGPT usa la autorización oficial; OpenClaw es una conexión avanzada independiente.") + " La invocación por nombre y el control arbitrario de pantallas todavía no están habilitados.",12,MUTED,false),5,13);
    }
        private String directManualModel(){try{JSONObject a=direct.active();return a==null?"":a.optString("manual");}catch(Exception e){return "";}}
    private String directRequestedModel(){return config.automatic()?"auto":directManualModel();}
    private String safeFailure(Exception e){String m=e.getMessage();return m!=null&&(e.getClass()==java.io.IOException.class||e instanceof ManagedSession.AccessException)?m:"Comprueba la conexión oficial.";
    }
    private void openOfficial(String url){try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}catch(Exception e){notice("No hay navegador disponible.");}}
    private void accountPicker(){
        if(busy||catalogLoading){notice("Espera a que termine la solicitud actual.");return;}
        if(configuredManaged()){startManagedLogin();return;}
        try{
            ArrayList<JSONObject> accounts=direct.list();if(accounts.isEmpty()){startLogin(null);return;}
            ArrayList<String> labels=new ArrayList<>();for(JSONObject a:accounts)labels.add(a.optString("email","Cuenta ChatGPT")+" · "+ChatGptAccounts.suffix(a.getString("client")));
            labels.add("Añadir otra cuenta de ChatGPT");
            new AlertDialog.Builder(this).setTitle("Continúa con tu cuenta").setItems(labels.toArray(new String[0]),(d,w)->startLogin(w==accounts.size()?null:accounts.get(w))).setNegativeButton("Cancelar",null).show();
        }catch(Exception e){notice("No se pudo abrir el almacén seguro de cuentas.");}
    }
    private void startManagedLogin(){
        if(busy||checkingManaged||!configuredManaged())return;
        final String origin=BuildConfig.NEXORA_MANAGED_ORIGIN;final int gen=++requestGeneration;
        final ConversationRequest control=new ConversationRequest();managedLogin=control;busy=true;
        AlertDialog waiting=new AlertDialog.Builder(this).setTitle("Conectando tu cuenta Nexora")
            .setMessage(BuildConfig.NEXORA_PRIVATE_PILOT?"Confirma la conexión privada en el navegador. Tu PC tiene que estar encendida y ambos dispositivos en tu red privada. No necesitas configurar OpenClaw ni una invitación.":"Continúa en ChatGPT cuando se abra el navegador. Regresa aquí cuando hayas autorizado tu identidad. No necesitas configurar el motor ni introducir una invitación.")
            .setNegativeButton("Cancelar",(d,w)->cancelManagedLogin(control)).create();
        waiting.setOnCancelListener(d->cancelManagedLogin(control));waiting.show();
        worker.submit(()->{
            String issued=null;
            try{
                ManagedAccountLogin.Start tx=ManagedAccountLogin.begin(origin,control);control.check();
                runOnUiThread(()->{if(managedLogin!=control||isDestroyed())return;
                    try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(tx.browserUrl())));}catch(RuntimeException e){cancelManagedLogin(control);notice("No se encontró un navegador compatible.");}});
                long deadline=android.os.SystemClock.elapsedRealtime()+tx.expires()*1000L;
                ManagedAccountLogin.Result result=null;
                while(android.os.SystemClock.elapsedRealtime()<deadline){
                    control.check();result=ManagedAccountLogin.complete(origin,tx,control);
                    if(!result.status().equals("pending"))break;
                    Thread.sleep(3000);
                }
                control.check();
                if(result==null||result.status().equals("pending")||result.status().equals("invalid"))throw new java.io.IOException("El inicio expiró. Vuelve a intentarlo.");
                if(result.status().equals("pending_activation"))throw new java.io.IOException("Tu identidad fue confirmada. Falta activar tu servicio administrado; no necesitas una invitación.");
                if(!result.status().equals("ready"))throw new java.io.IOException("No se autorizó el acceso.");
                issued=result.token();final String token=issued;
                final ManagedSession.Verified verified=GatewayClient.sessionStatus(origin,token);
                String previousToken="";try{if(managedBound())previousToken=config.token();}catch(Exception ignored){}final String previous=previousToken;
                JSONObject catalog=GatewayClient.models(origin,token);JSONArray models=catalog.getJSONArray("models");String selected=Endpoint.model(catalog.getString("default"));
                boolean available=false;for(int i=0;i<models.length();i++)if(selected.equals(models.getJSONObject(i).optString("id")))available=true;
                if(!available||models.length()>12)throw new java.io.IOException("El servicio todavía no tiene un agente autorizado.");
                control.check();
                runOnUiThread(()->{
                    if(managedLogin!=control||gen!=requestGeneration||isDestroyed()){new Thread(()->{try{GatewayClient.revoke(origin,token);}catch(Exception ignored){}},"nexora-revoke-abandoned").start();return;}
                    managedLogin=null;busy=false;waiting.dismiss();
                    try{config.save(origin,selected,config.name(),token,config.speak(),verified.accountId());config.markManaged();getPreferences(MODE_PRIVATE).edit().putBoolean("prefer_managed",true).apply();directMode=false;managedState=ManagedSession.State.READY;verifiedManagedAccount=verified.accountId();managedUntil=android.os.SystemClock.elapsedRealtime()+verified.remainingSeconds()*1000L;resetAiView();applyManagedState(ManagedSession.State.READY,verified);if(!previous.isEmpty()&&!previous.equals(token))worker.submit(()->{try{GatewayClient.revoke(origin,previous);}catch(Exception ignored){}});notice("Cuenta Nexora conectada. Comprueba la IA en Conexiones.");show(3);}
                    catch(Exception e){worker.submit(()->{try{GatewayClient.revoke(origin,token);}catch(Exception ignored){}});notice("No se pudo guardar la sesión segura.");show(4);}
                });
            }catch(Exception e){
                if(issued!=null)try{GatewayClient.revoke(origin,issued);}catch(Exception ignored){}
                runOnUiThread(()->{if(managedLogin!=control||gen!=requestGeneration||isDestroyed())return;managedLogin=null;busy=false;waiting.dismiss();notice(safeFailure(e));show(screen);});
            }
        });
    }
    private void cancelManagedLogin(ConversationRequest control){
        if(managedLogin!=control)return;managedLogin=null;control.cancel();requestGeneration++;busy=false;notice("Inicio cancelado.");show(screen);
    }
    private void resetAiView(){if(automations.contextual())automations.stop();
        draftEpoch++;pendingCommand=null;pendingChatReminder=null;reminderClarification=null;awaitingChatPermission=false;clearDelegation();if(input!=null)input.setText("");chatDraft="";loadConversation();sessionVerified=false;modelCatalog=new JSONArray();catalogStatus="";lastRoute="";catalogLoading=false;if(tts!=null)tts.stop();
    }
    private void startLogin(JSONObject account){
        if(busy||catalogLoading)return;busy=true;final int gen=++requestGeneration;
        AlertDialog waiting=new AlertDialog.Builder(this).setTitle("Continúa en ChatGPT").setMessage("Autoriza Nexora en el navegador oficial y vuelve aquí. Nunca escribas tu contraseña en Nexora. Puedes cancelar o esperar hasta diez minutos.").setNegativeButton("Cancelar",(d,w)->cancelLogin()).setOnCancelListener(d->cancelLogin()).create();waiting.show();
        worker.submit(()->{
            try(ChatGptLogin flow=new ChatGptLogin(account==null?ChatGptProtocol.DYNAMIC:account.getString("client"),direct.host())){
                login=flow;if(gen!=requestGeneration){flow.close();return;}
                final String url=flow.attempt.authorization();
                runOnUiThread(()->{if(isDestroyed()||gen!=requestGeneration){flow.close();return;}try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}catch(Exception e){flow.close();notice("No hay navegador disponible.");}});
                JSONObject validated=flow.finish(account);
                if(gen!=requestGeneration){ChatGptClient.revoke(validated);return;}
                runOnUiThread(()->{if(isDestroyed()||gen!=requestGeneration){try{worker.submit(()->ChatGptClient.revoke(validated));}catch(RejectedExecutionException ignored){}return;}waiting.dismiss();login=null;busy=false;
                    try{boolean first=direct.account(validated.getString("client"))==null;direct.activate(validated);getPreferences(MODE_PRIVATE).edit().putBoolean("prefer_managed",false).apply();directMode=true;resetAiView();show(4);
                        if(direct.plan()&&first){new AlertDialog.Builder(this).setTitle("Tu cuenta está conectada").setMessage("Las solicitudes elegibles usan tu plan de ChatGPT. Abre Modelos para conocer lo que autoriza tu cuenta. Nexora no compra créditos automáticamente.").setPositiveButton("Ver modelos",(d,w)->openModels()).setNegativeButton("Ahora no",null).show();}
                        else if(!direct.plan())notice("Identidad verificada. El uso de tu plan no se autorizó.");else openModels();}
                    catch(Exception e){notice("No se pudo guardar la sesión segura.");}
                });
            }catch(Exception e){runOnUiThread(()->{if(isDestroyed()||gen!=requestGeneration)return;login=null;busy=false;waiting.dismiss();notice("No se completó la conexión. "+safeFailure(e));show(screen);});}
        });
    }
    private void cancelLogin(){requestGeneration++;ChatGptLogin pending=login;login=null;if(pending!=null)pending.close();busy=false;notice("Autorización cancelada.");show(screen);}
    private void logoutDirect(){
        if(busy||catalogLoading){notice("Espera a que termine la solicitud actual.");return;}
        new AlertDialog.Builder(this).setTitle("Cerrar sesión de ChatGPT").setMessage("Se borrarán los tokens de esta cuenta del dispositivo. Tus tareas y otros registros de cuenta se conservan.").setNegativeButton("Cancelar",null).setPositiveButton("Cerrar sesión",(d,w)->{
            busy=true;int gen=++requestGeneration;worker.submit(()->{boolean revoked=false,cleared=false;try{JSONObject a=direct.active();if(a!=null){revoked=ChatGptClient.revoke(a);direct.signOut(a.getString("client"));cleared=true;}}catch(Exception ignored){}
                final boolean remote=revoked,local=cleared;runOnUiThread(()->{if(gen!=requestGeneration||isDestroyed())return;busy=false;if(!local){notice("No se pudo borrar la sesión. Desconecta Nexora desde ChatGPT.");return;}vault.clear(chatScope);directMode=false;getPreferences(MODE_PRIVATE).edit().putBoolean("prefer_managed",false).apply();resetAiView();show(4);if(!remote)new AlertDialog.Builder(this).setTitle("Sesión borrada de Nexora").setMessage("No se confirmó la revocación remota. Puedes desconectar la aplicación en Ajustes de ChatGPT.").setPositiveButton("Abrir ajustes",(x,y)->openOfficial("https://chatgpt.com/settings/usage")).setNegativeButton("Cerrar",null).show();});
            });
        }).show();
    }
    private void advancedConnection(){
        if(busy||catalogLoading){notice("Espera a que termine la solicitud actual.");return;}
        ArrayList<String> options=new ArrayList<>();if(config.paired()){options.add("Usar OpenClaw guardado");options.add("Verificar conexión OpenClaw");options.add("Desconectar OpenClaw");}options.add("Vincular servicio con invitación");
        new AlertDialog.Builder(this).setTitle("OpenClaw · modo avanzado").setItems(options.toArray(new String[0]),(d,w)->{String choice=options.get(w);if(choice.startsWith("Usar")){directMode=false;getPreferences(MODE_PRIVATE).edit().putBoolean("prefer_managed",true).apply();resetAiView();show(4);}else if(choice.startsWith("Verificar"))checkSession();else if(choice.startsWith("Desconectar"))disconnect();else pairDialog();}).setNegativeButton("Cancelar",null).show();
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
            runOnUiThread(()->{if(isDestroyed()||generation!=requestGeneration)return;try{config.save(invite.origin,model,config.name(),token,config.speak());config.markManaged();getPreferences(MODE_PRIVATE).edit().putBoolean("prefer_managed",true).apply();directMode=false;busy=false;resetAiView();notice("Vinculación guardada.");openModels();}catch(Exception e){busy=false;notice("No se pudo guardar la sesión de forma segura.");}});
        }catch(Exception e){runOnUiThread(()->{if(isDestroyed()||generation!=requestGeneration)return;busy=false;notice(e instanceof java.io.IOException?e.getMessage():"No se pudo vincular la cuenta.");});}});
    }
    private void checkSession(){if(configuredManaged()){verifyManagedSession();return;}if(busy||!config.paired())return;busy=true;final int generation=++requestGeneration;worker.submit(()->{try{JSONObject data=GatewayClient.health(config.origin(),config.token());if(!data.optBoolean("ready"))throw new java.io.IOException();
        runOnUiThread(()->{if(isDestroyed()||generation!=requestGeneration)return;busy=false;sessionVerified=!directMode;notice("Sesión Nexora verificada. El proveedor se comprueba al conversar.");show(4);});
        }catch(Exception e){runOnUiThread(()->{if(isDestroyed()||generation!=requestGeneration)return;busy=false;sessionVerified=false;notice("No se pudo verificar. Comprueba tu conexión.");show(4);});}});
    }
    private void disconnect(){new AlertDialog.Builder(this).setTitle("Cerrar sesión").setMessage("Se eliminarán la sesión y conversación de este teléfono. Tus tareas locales se conservan.").setNegativeButton("Cancelar",null).setPositiveButton("Cerrar sesión",(d,w)->{
        if(busy){notice("Espera a que termine la solicitud actual.");return;}
        if(!config.managed()){clearSession();return;}
        busy=true;final int generation=++requestGeneration;worker.submit(()->{try{GatewayClient.revoke(config.origin(),config.token());runOnUiThread(()->{if(!isDestroyed()&&generation==requestGeneration)clearSession();});}
        catch(Exception e){runOnUiThread(()->{if(isDestroyed()||generation!=requestGeneration)return;busy=false;new AlertDialog.Builder(this).setTitle("No se pudo revocar en el servidor").setMessage("Puedes borrar la sesión local, pero el acceso del servidor puede seguir vigente hasta que expire.").setNegativeButton("Cancelar",null).setPositiveButton("Borrar localmente",(x,y)->clearSession()).show();});}});
    }).show();}
    private void clearSession(){if(automations.contextual())automations.stop();try{if(configuredManaged()&&!config.savedAccountId().isEmpty())vault.clear(ManagedSession.scope(config.origin(),config.savedAccountId()));vault.clear(ConversationVault.scope("openclaw",config.origin()+"|"+config.sessionStamp()));}catch(Exception ignored){}managedTimer.removeCallbacksAndMessages(null);managedState=ManagedSession.State.CHECKING;verifiedManagedAccount="";managedUntil=0;getPreferences(MODE_PRIVATE).edit().putBoolean("prefer_managed",false).apply();directMode=!configuredManaged()&&direct.signedIn();requestGeneration++;draftEpoch++;busy=false;sessionVerified=false;config.disconnect();modelCatalog=new JSONArray();catalogStatus="";lastRoute="";catalogLoading=false;pendingCommand=null;pendingChatReminder=null;reminderClarification=null;awaitingChatPermission=false;clearDelegation();loadConversation();if(tts!=null)tts.stop();show(4);}
    private void notice(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    @Override protected void onDestroy(){managedTimer.removeCallbacksAndMessages(null);requestGeneration++;if(chatRequest!=null){chatRequest.cancel();chatRequest=null;}if(providerProbe!=null){providerProbe.cancel();providerProbe=null;}if(managedLogin!=null){managedLogin.cancel();managedLogin=null;}if(login!=null)login.close();worker.shutdownNow();if(tts!=null)tts.shutdown();super.onDestroy();}
}
