"""Exact APK conversation local actions, privacy, restart and retry. Synthetic AVD only."""
import os,time,re,json,xml.etree.ElementTree as ET
from datetime import datetime,timedelta
from zoneinfo import ZoneInfo
import smoke_android as ui
P=ui.P
def say(text):
    ui.choose("Escribe un mensaje")
    ui.adb("shell","input","text",text.replace(" ","%s"))
    ui.choose("Enviar mensaje");ui.hide_ime()
def clear_current():
    ui.choose("＋  Nueva conversación");ui.choose("Borrar y continuar");ui.contains("Hola, soy")
def choose_permission(action):
    target="permission_"+action+"_button"
    for _ in range(8):
        for n in ui.dump().iter("node"):
            if n.get("resource-id","").endswith("/"+target):
                x1,y1,x2,y2=map(int,re.findall(r"\d+",n.get("bounds","")))
                ui.adb("shell","input","tap",str((x1+x2)//2),str((y1+y2)//2));time.sleep(.6);return
        time.sleep(.5)
    ui.shot("failure-notification-permission")
    raise AssertionError("Android permission button not found: "+target)
def notification_permission(granted):
    info=ui.adb("shell","dumpsys","package",P).decode(errors="replace")
    expected="true" if granted else "false"
    assert re.search(r"android\.permission\.POST_NOTIFICATIONS:\s+granted="+expected+r"\b",info),"Unexpected Android POST_NOTIFICATIONS state"
def prefs(file):
    root=ET.fromstring(ui.adb("shell","run-as",P,"cat","shared_prefs/"+file+".xml"))
    return {n.get("name"):n.get("value") if "value" in n.attrib else n.text for n in root}
def tasks():
    return json.loads(prefs("personal_tasks").get("tasks","[]"))
def reminder_id(title):
    matches=[t for t in tasks() if t["title"]==title and not t["done"]]
    assert len(matches)==1,"Expected one exact open task "+title
    return matches[0]["id"]
def reminder_due(id):
    reminder=prefs("task_reminders")
    assert reminder["state_"+id]=="scheduled"
    assert reminder["kind_"+id]=="first"
    due=int(reminder["due_"+id]);assert due>int(time.time()*1000)
    return due
def assert_alarm_registered():
    # The isolated app has only one reminder; verify Android AlarmManager has the real broadcast.
    info=ui.adb("shell","dumpsys","alarm").decode(errors="replace")
    action="com.ojunny.nexora.TASK_REMINDER"
    # Android may report the tag and PendingIntent package on adjacent lines.
    for match in re.finditer(re.escape(action),info):
        if P in info[max(0,match.start()-700):match.end()+700]:return
    raise AssertionError("No Nexora reminder AlarmManager registration")
def speech_fixture(action):
    """Synthetic Android ActivityResult. Never launch a real recognizer on the AVD."""
    assert os.environ.get("CI")=="true" and os.environ.get("GITHUB_ACTIONS")=="true"
    assert ui.adb("shell","getprop","ro.kernel.qemu").decode().strip()=="1"
    package="com.ojunny.nexora.loginfixture"
    intent=["-a","android.speech.action.RECOGNIZE_SPEECH","-c","android.intent.category.DEFAULT"]
    def resolution():
        return ui.adb("shell","cmd","package","resolve-activity","--brief",*intent).decode()
    def is_fixture(out):
        return any(line.strip().startswith(package+"/") for line in out.splitlines())
    def is_chooser(out):
        return any(line.strip().startswith("android/") and "ResolverActivity" in line for line in out.splitlines())
    query=ui.adb("shell","cmd","package","query-activities","--brief","--components",*intent).decode()
    found=re.findall(r"(?m)^\s*([A-Za-z0-9_.]+/[A-Za-z0-9_.$]+)\s*$",query)
    assert any(component.startswith(package+"/") for component in found),query
    disabled=[]
    try:
        resolved=resolution()
        # A system chooser is safe: select the synthetic activity explicitly without opening
        # another app. If the emulator has a real preferred recognizer, temporarily disable
        # only the enumerated recognizer packages (not their protected components).
        if not is_fixture(resolved) and not is_chooser(resolved):
            for other in sorted({component.split("/",1)[0] for component in found if not component.startswith(package+"/")}):
                info=ui.adb("shell","dumpsys","package",other).decode(errors="replace")
                match=re.search(r"(?m)^\s*User 0:[^\n]*\benabled=(\d+)\b",info)
                assert match and match.group(1) in ("0","1"),"Unknown prior package state; refusing to modify "+other
                prior=match.group(1)
                ui.adb("shell","pm","disable-user","--user","0",other)
                disabled.append((other,prior))
            resolved=resolution()
        assert is_fixture(resolved) or is_chooser(resolved),"Refusing to open any real speech recognizer"
        ui.choose("Dictar comando por voz")
        selected_row=False;confirmed_once=False;last=None
        for _ in range(10):
            last=ui.dump();nodes=list(last.iter("node"))
            # The exact fixture activity is definitive even if shell's generic resolver did
            # not know the previous per-caller preferred activity.
            if any(n.get("package")==package and "Dictado sintético QA" in n.get("text","") for n in nodes):
                break
            android=[n for n in nodes if n.get("package")=="android"]
            # Android's second chooser invocation may prefer the fixture and show its
            # *application* label (not activity label) in this title. Never click Always.
            fixture_title=any(n.get("resource-id")=="android:id/title" and n.get("text") in (
                "Complete action using Nexora QA Browser","Complete action using Nexora QA Dictado") for n in android)
            once=next((n for n in android if n.get("resource-id")=="android:id/button_once" and n.get("text")=="Just once"),None)
            row=next((n for n in android if n.get("text") in ("Nexora QA Dictado","Nexora QA Browser") and n.get("bounds")!="[0,0][0,0]"),None)
            # Generic chooser keeps its generic title after the exact fixture row is tapped;
            # verify the row remains present and Just once is enabled. No other row was tapped.
            if is_chooser(resolved) and (fixture_title or (selected_row and row is not None)) and once is not None and once.get("enabled")=="true" and not confirmed_once:
                x1,y1,x2,y2=map(int,re.findall(r"\d+",once.get("bounds","")));ui.adb("shell","input","tap",str((x1+x2)//2),str((y1+y2)//2));confirmed_once=True
            elif is_chooser(resolved) and row is not None and not selected_row and not confirmed_once:
                x1,y1,x2,y2=map(int,re.findall(r"\d+",row.get("bounds","")));ui.adb("shell","input","tap",str((x1+x2)//2),str((y1+y2)//2));selected_row=True
            time.sleep(.6)
        else:
            ui.shot("failure-speech-fixture")
            if last is not None:(ui.OUT/"failure-speech-hierarchy.xml").write_bytes(ui.ET.tostring(last,encoding="utf-8"))
            raise AssertionError("Expected exact synthetic speech fixture or verified Android chooser; no recognizer selected")
        ui.contains("Dictado sintético QA")
        ui.choose(action);time.sleep(.5)
    finally:
        for other,prior in reversed(disabled):
            ui.adb("shell","pm","default-state" if prior=="0" else "enable","--user","0",other)
def clarification_smoke():
    ui.choose("Inicio");clear_current()
    say("mira, estoy en una reunion, contestame un mensaje")
    ui.contains("Mensajería inteligente");ui.contains_scroll("En pausa");ui.shot("clarify-01-meeting-local-no-auto")
    ui.choose("Inicio");say("no estoy en una reunion")
    ui.contains_scroll("No activé ni envié nada.");ui.shot("clarify-02-meeting-negative")
    # Synthetic recognition result exercises the real ActivityResult and explicit composer submission.
    speech_fixture("Resultado reunión QA")
    ui.contains("Mira, estoy en una reunión, contéstame un mensaje");ui.shot("clarify-03-dictated-review")
    ui.choose("Enviar mensaje");ui.hide_ime();ui.contains("Mensajería inteligente");ui.contains_scroll("En pausa")
    ui.choose("Inicio");clear_current()
    before=len(tasks())
    say("recuerdame manana QA clarification cancelled")
    ui.contains_scroll("FALTA UN DATO");ui.contains_scroll("A qué hora");ui.shot("clarify-04-missing-hour")
    say("a las 8");ui.contains_scroll("Aclara la hora");assert len(tasks())==before
    say("cancelar");ui.contains_scroll("Acción cancelada");assert len(tasks())==before
    # Process death is a safe cancellation, not an armed reminder.
    say("recuerdame manana QA interrupted")
    ui.contains_scroll("FALTA UN DATO")
    ui.adb("shell","am","force-stop",P);ui.launch();ui.choose("Inicio")
    ui.contains_scroll("La solicitud anterior se interrumpió");assert len(tasks())==before
    assert not any("Confirmar acción" in n.get("text","") for n in ui.dump().iter("node"))
    ui.shot("clarify-05-safe-restart")
    # One unambiguous date/time via the same reviewed dictated response path.
    say("recuerdame manana QA clarified reminder");ui.contains_scroll("FALTA UN DATO")
    speech_fixture("Resultado hora QA")
    ui.contains("ocho de la mañana");ui.choose("Enviar mensaje");ui.hide_ime()
    ui.contains_scroll("Confirmación requerida");ui.contains_scroll("QA clarified reminder");assert len(tasks())==before
    ui.shot("clarify-06-review-exact")
    zone=ui.adb("shell","getprop","persist.sys.timezone").decode().strip() or "UTC"
    device_now=datetime.fromtimestamp(int(ui.adb("shell","date","+%s").decode().strip()),ZoneInfo(zone))
    expected=datetime.combine(device_now.date()+timedelta(days=1),datetime.min.time(),tzinfo=ZoneInfo(zone)).replace(hour=8)
    ui.choose("Confirmar acción",scroll=True);ui.contains_scroll("Recordatorio programado para")
    rid=reminder_id("QA clarified reminder");assert reminder_due(rid)==int(expected.timestamp()*1000)
    ui.shot("clarify-07-real-scheduled")
    ui.adb("shell","am","force-stop",P);ui.launch();ui.choose("Mi día")
    ui.contains_scroll("QA clarified reminder");assert reminder_id("QA clarified reminder")==rid and reminder_due(rid)==int(expected.timestamp()*1000)
    assert_alarm_registered();ui.shot("clarify-08-restored")
    clear_current_after_return()
def clear_current_after_return():
    ui.choose("Inicio");clear_current()
def main():
    assert os.environ.get("CI")=="true" and os.environ.get("GITHUB_ACTIONS")=="true"
    assert ui.adb("shell","getprop","ro.kernel.qemu").decode().strip()=="1"
    ui.adb("shell","wm","size","780x1688");ui.adb("shell","wm","density","320")
    ui.launch();ui.choose("Inicio");clear_current()
    ui.contains("Modo local");ui.contains("Continuar con ChatGPT");ui.contains("Escribe un mensaje");ui.shot("conversation-01-home")
    say("agrega tarea QA private transcript");ui.contains_scroll("Tarea añadida a Mi día");ui.shot("conversation-02-task-result")
    saved=ui.adb("shell","run-as",P,"cat","shared_prefs/conversation_vault.xml").decode()
    assert "record_" in saved and "QA private transcript" not in saved and "Tarea añadida" not in saved
    ui.adb("shell","am","force-stop",P);ui.launch();ui.choose("Inicio")
    ui.contains_scroll("QA private transcript");ui.contains_scroll("Tarea añadida a Mi día");ui.shot("conversation-03-restored")
    say("abre calculadora");ui.contains_scroll("Confirmación requerida");ui.shot("conversation-04-review");ui.choose("Cancelar acción",scroll=True)
    ui.contains_scroll("Acción cancelada");ui.shot("conversation-05-cancelled")
    assert not any("Reintentar mensaje" in n.get("text","") for n in ui.dump().iter("node")),"Local actions must not retry as AI"
    say("abre wifi");ui.contains_scroll("Confirmación requerida");ui.choose("Confirmar acción",scroll=True)
    # Real Android settings must become foreground; then return to the conversation.
    for _ in range(5):
        activities=ui.adb("shell","dumpsys","activity","activities").decode(errors="replace")
        if any("com.android.settings" in line for line in activities.splitlines() if "mResumedActivity" in line or "topResumedActivity" in line):break
        time.sleep(1)
    else:raise AssertionError("Local Android action did not open settings")
    ui.adb("shell","input","keyevent","4");time.sleep(1);ui.contains_scroll("Acción entregada a Android");ui.shot("conversation-06-android-action")
    # This job has a fresh AVD; explicitly test Android's real denial and authorization.
    notification_permission(False)
    say("recuerdame en 15 minutos QA denied reminder");ui.contains_scroll("Confirmación requerida");ui.choose("Confirmar acción",scroll=True)
    choose_permission("deny");notification_permission(False)
    ui.contains_scroll("Permiso de notificaciones denegado. No se creó el recordatorio.")
    assert not any(t["title"]=="QA denied reminder" for t in tasks()),"Denied permission created a task"
    ui.shot("conversation-07a-reminder-denied")
    say("recuerdame en 15 minutos QA reminder");ui.contains_scroll("Confirmación requerida");ui.contains_scroll("QA reminder");ui.choose("Confirmar acción",scroll=True)
    choose_permission("allow");notification_permission(True)
    ui.contains_scroll("Recordatorio programado para");ui.shot("conversation-07-reminder")
    id=reminder_id("QA reminder");due=reminder_due(id);assert_alarm_registered()
    ui.choose("Mi día");ui.contains_scroll("QA reminder");ui.contains_scroll("Aviso previsto");ui.shot("conversation-08-task-reminder")
    ui.adb("shell","am","force-stop",P);ui.launch();notification_permission(True)
    ui.choose("Mi día");ui.contains_scroll("QA reminder");ui.contains_scroll("Aviso previsto")
    assert reminder_id("QA reminder")==id and reminder_due(id)==due,"Restored reminder changed identity or deadline"
    assert_alarm_registered();ui.shot("conversation-08b-reminder-restored")
    clarification_smoke()
    ui.choose("Inicio");say("pregunta de prueba sin cuenta");ui.contains_scroll("Necesitas conectar ChatGPT");ui.contains_scroll("Conectar para conversar");ui.shot("conversation-09-error-no-account")
    ui.choose("Abrir perfil");ui.contains_scroll("Guardar conversación cifrada");ui.choose("Guardar conversación cifrada",scroll=True)
    ui.choose("Inicio");ui.contains("Hola, soy");ui.contains("Historial no guardado");ui.shot("conversation-10-no-history")
    saved=ui.adb("shell","run-as",P,"cat","shared_prefs/conversation_vault.xml").decode()
    assert "record_" not in saved
    say("agrega tarea QA ephemeral");ui.contains_scroll("Tarea añadida a Mi día")
    ui.adb("shell","am","force-stop",P);ui.launch();ui.choose("Inicio");ui.contains("Hola, soy");ui.contains("Historial no guardado")
    ui.choose("Mi día");ui.contains_scroll("QA ephemeral") # task remains while private chat is forgotten
    print("PASS: exact APK conversation assistant, encrypted local history persisted, explicit cancel, actual Android settings handoff, real permission denied then granted, chat reminder persisted and restored to Android AlarmManager, no-account AI error, history opt-out and task independence")
if __name__=="__main__":main()
