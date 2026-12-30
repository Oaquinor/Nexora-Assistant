"""Smoke test on an authorized synthetic AVD. No real notifications, accounts or messages."""
import os,re,subprocess,time,xml.etree.ElementTree as ET
from pathlib import Path
P="com.ojunny.nexora.preview16"
OUT=Path(os.environ.get("NEXORA_SMOKE_OUT","smoke-results"));OUT.mkdir(exist_ok=True)
def adb(*args):
    return subprocess.check_output(["adb",*args], timeout=45)
def dump():
    for _ in range(4):
        try:
            # uiautomator can exit zero on a null root; never reuse stale XML.
            adb("shell","rm","-f","/sdcard/nexora.xml")
            result=adb("shell","uiautomator","dump","/sdcard/nexora.xml")
            if b"ERROR:" in result:time.sleep(1);continue
            root=ET.fromstring(adb("shell","cat","/sdcard/nexora.xml"))
            if not list(root.iter("node")):time.sleep(1);continue
            return root
        except (subprocess.SubprocessError,ET.ParseError):time.sleep(1)
    raise RuntimeError("No UI hierarchy")
def choose(label,scroll=False):
    for attempt in range(5 if scroll else 3):
        root=dump()
        for n in root.iter("node"):
            if any(n.get(key, "").replace("’", "\x27").casefold()==label.replace("’", "\x27").casefold() for key in ("text", "content-desc")):
                m=list(map(int,re.findall(r"\d+",n.attrib["bounds"])))
                if len(m)==4 and m[2]>m[0] and m[3]>m[1]:
                    adb("shell","input","tap",str((m[0]+m[2])//2),str((m[1]+m[3])//2));time.sleep(.5);return
        if scroll:adb("shell","input","swipe","400","1150","400","480","400")
        time.sleep(.6)
    shot("failure-control")
    (OUT/"failure-hierarchy.xml").write_bytes(ET.tostring(root,encoding="utf-8"))
    raise AssertionError("Control unavailable: "+label)
def contains(value):
    root=dump()
    assert any(value in n.get("text","") or value in n.get("content-desc","") for n in root.iter("node")),value
def contains_scroll(value):
    for _ in range(6):
        root=dump()
        if any(value in n.get("text","") or value in n.get("content-desc","") for n in root.iter("node")):return
        adb("shell","input","swipe","400","1150","400","480","400");time.sleep(.4)
    shot("failure-scroll");raise AssertionError("Text unavailable: "+value)
def shot(name):
    (OUT/(name+".png")).write_bytes(adb("exec-out","screencap","-p"))
def launch():
    adb("shell","am","start","-W","-n",P+"/com.ojunny.nexora.MainActivity");time.sleep(1)
def ime_visible():
    # ADB's read-only introspection may transiently exit 255 on the hosted emulator.
    # Retry only this observation, never the input action itself.
    last=None
    for attempt in range(4):
        try:
            raw=adb("shell","dumpsys","input_method").decode(errors="replace")
            flags=re.findall(r"\bmInputShown=(true|false)\b",raw)
            if flags:return "true" in flags
            last=RuntimeError("IME visibility marker unavailable")
        except subprocess.SubprocessError as e:last=e
        time.sleep(.6*(attempt+1))
    raise AssertionError("Unable to verify Android IME state after read-only retries") from last
def hide_ime():
    if not ime_visible():return
    adb("shell","input","keyevent","4") # one deliberate Back, never repeated
    for _ in range(4):
        time.sleep(.5)
        if not ime_visible():return
    shot("failure-ime-visible")
    raise AssertionError("Android IME remained visible after Back")
def routine_task(title):
    choose("Agregar paso");choose("Añadir una tarea")
    adb("shell","input","text",title.replace(" ","%s"));contains(title);hide_ime();choose("Añadir")
def routine_smoke():
    choose("Flujos");choose("Mis rutinas",scroll=True);contains("Mis rutinas")
    choose("＋ Crear rutina");adb("shell","input","text","QA%srutina");contains("QA rutina");hide_ime()
    choose("Agregar paso");choose("Volumen multimedia al 50%")
    routine_task("QA paso ejecutado");routine_task("QA paso detenido")
    choose("Guardar");contains("QA rutina");shot("10-rutina-creada")
    adb("shell","am","force-stop",P);launch();choose("Flujos");choose("Mis rutinas",scroll=True)
    contains("QA rutina")
    # User-facing launcher shortcut must exist; invocation can only navigate.
    assert "routines" in adb("shell","dumpsys","shortcut").decode(errors="replace")
    choose("Revisar e iniciar",scroll=True);choose("Iniciar revisión")
    contains("0 de 3 pasos completados");shot("11-rutina-revision")
    choose("Ejecutar paso 1");choose("Ejecutar");contains("Volumen aplicado:");contains("1 de 3 pasos completados")
    choose("Ejecutar paso 2");choose("Ejecutar");contains("2 de 3 pasos completados");shot("12-rutina-progreso")
    choose("Detener rutina");contains("Rutina detenida.");shot("13-rutina-detenida")
    choose("Mi día");contains("QA paso ejecutado")
    root=dump();assert not any("QA paso detenido" in n.get("text","") for n in root.iter("node"))
    assert sum(n.get("text","")=="QA paso ejecutado" for n in root.iter("node"))==1
    shot("14-rutina-resultado")
    # Capture shortcut navigation without executing any action.
    adb("shell","am","start","-W","-n",P+"/com.ojunny.nexora.MainActivity","-a","com.ojunny.nexora.OPEN_ROUTINES")
    time.sleep(1);contains("Mis rutinas")
    choose("Revisar e iniciar",scroll=True);choose("Iniciar revisión");contains("0 de 3 pasos completados")
    adb("shell","input","keyevent","3");time.sleep(1);launch()
    # Reopening from the launcher may open a new activity; no run may be resumed.
    choose("Flujos");choose("Mis rutinas",scroll=True)
    assert not any(n.get("text","")=="Ejecutar paso 1" for n in dump().iter("node"))
    shot("15-rutina-sin-reanudacion")
    # Edit persisted sequence; a final external handoff must open the real Android settings UI.
    choose("Editar",scroll=True)
    for _ in range(3):choose("Quitar")
    choose("Agregar paso");choose("Abrir Wi-Fi");choose("Guardar")
    choose("Revisar e iniciar",scroll=True);choose("Iniciar revisión")
    contains("0 de 1 pasos completados");choose("Ejecutar paso 1");choose("Ejecutar")
    for _ in range(5):
        activities=adb("shell","dumpsys","activity","activities").decode(errors="replace")
        if any("com.android.settings" in line for line in activities.splitlines() if "mResumedActivity" in line or "topResumedActivity" in line):break
        time.sleep(1)
    else:raise AssertionError("Android Wi-Fi settings did not become foreground")
    shot("15a-ajustes-android");adb("shell","input","keyevent","4");time.sleep(1)
    contains("Rutina completada");choose("Cerrar ejecución");choose("Eliminar",scroll=True);choose("Eliminar")
    assert not any(n.get("text","")=="QA rutina" for n in dump().iter("node"))
    shot("15b-rutina-eliminada")
def privacy_smoke():
    choose("Flujos");choose("Configurar respuestas");choose("Permitir acceso a notificaciones");choose("Ir a permisos")
    # Disposable AVD only: grant Android notification listener after user's in-app opt-in.
    adb("shell","cmd","notification","allow_listener",P+"/com.ojunny.nexora.NotificationInboxService")
    adb("shell","input","keyevent","4");time.sleep(2)
    contains("0 de 6 aplicaciones autorizadas");choose("Elegir aplicaciones",scroll=True)
    choose("Gmail");choose("Guardar selección");contains("1 de 6 aplicaciones autorizadas");shot("16-privacidad-permitida")
    adb("shell","input","swipe","400","1150","400","420","400");time.sleep(.5)
    contains_scroll("Vincula tu cuenta de IA para generar un borrador.")
    assert not any("Generar borrador con IA" in n.get("text","") for n in dump().iter("node"))
    shot("16a-borradores-sin-cuenta")
    adb("shell","input","swipe","400","420","400","1150","400");time.sleep(.5)
    choose("Elegir aplicaciones",scroll=True);choose("Gmail");choose("Guardar selección");contains("0 de 6 aplicaciones autorizadas");shot("17-privacidad-revocada")
    # A separate, no-network package on this disposable CI emulator produces
    # synthetic MessagingStyle metadata. It is never included in the Nexora APK.
    choose("Elegir aplicaciones",scroll=True);choose("WhatsApp");choose("Guardar selección")
    contains("1 de 6 aplicaciones autorizadas")
    adb("shell","am","start","-W","-n","com.whatsapp/com.ojunny.nexora.qa.FixtureActivity");time.sleep(1)
    # Fixture activity finishes; current notification is genuinely received by Android.
    choose("Actualizar bandeja",scroll=True)
    choose("✦  Generar borrador con IA",scroll=True)
    contains("Vincula tu cuenta de IA");contains("Los borradores personalizados requieren")
    shot("18-qa-individual-sin-cuenta");choose("Cancelar")
    choose("✦  IA contextual temporal",scroll=True);contains("Conecta ChatGPT");contains("IA contextual automática requiere")
    shot("18a-contextual-sin-cuenta");choose("Cancelar")
    assert adb("shell","run-as","com.whatsapp","cat","files/replies.txt").decode().strip()=="0"

    choose("Responder con revisión",scroll=True);adb("shell","input","text","QA%stest%scancelado");contains("QA test cancelado");hide_ime();choose("Revisar")
    contains("Confirmar envío a Contacto QA");shot("19-qa-confirmacion-cancelada")
    choose("Seguir editando");choose("Cancelar")
    assert adb("shell","run-as","com.whatsapp","cat","files/replies.txt").decode().strip()=="0","Synthetic reply dispatched without final approval"
    # Same active synthetic request may become a local task only after separate opt-in and explicit save.
    choose("Mi día");choose("Asistente proactivo");choose("Detectar posibles tareas",scroll=True);choose("Activar detección")
    contains_scroll("Revisar: revisa el informe mañana");shot("19a-propuesta-local")
    choose("Aceptar propuesta",scroll=True);contains("Crear tarea local");choose("Guardar tarea")
    choose("Mi día");contains("Revisar: revisa el informe mañana");shot("19b-propuesta-aceptada")
    choose("Asistente proactivo");choose("Avisarme de nuevas sugerencias",scroll=True);choose("Activar avisos")
    contains_scroll("Avisos genéricos activados")
    # Enabling must not alert for the already active fixture notification.
    assert "Nexora detectó una posible tarea" not in adb("shell","dumpsys","notification","--noredact").decode(errors="replace")
    adb("shell","input","keyevent","3")
    adb("shell","am","start","-W","-n","com.whatsapp/com.ojunny.nexora.qa.FixtureActivity","--ez","second","true")
    for _ in range(10):
        info=adb("shell","dumpsys","notification","--noredact").decode(errors="replace")
        records=[block for block in re.split(r"NotificationRecord\(",info)[1:] if "pkg="+P in block and "Nexora detectó una posible tarea" in block]
        if records:break
        time.sleep(1)
    else:raise AssertionError("No background generic suggestion alert")
    assert "Please send the draft tomorrow" not in records[0] and "Contacto QA" not in records[0], "Alert disclosed message metadata"
    adb("shell","cmd","statusbar","expand-notifications");time.sleep(1);shot("19bb-alerta-proactiva-real")
    choose("Nexora detectó una posible tarea",scroll=True);contains("Asistente proactivo")
    contains_scroll("Revisar: send the draft tomorrow")
    choose("Descartar propuesta",scroll=True);contains_scroll("No se detectaron solicitudes explícitas nuevas")
    shot("19c-propuesta-descartada")
    choose("Mi día");assert not any(n.get("text","")=="Revisar: send the draft tomorrow" for n in dump().iter("node"))
    assert adb("shell","run-as","com.whatsapp","cat","files/replies.txt").decode().strip()=="0"
    # Explicit meeting preset for the synthetic, currently permitted individual conversation.
    choose("Flujos");choose("Configurar respuestas");choose("Modo reunión",scroll=True)
    contains("Modo reunión para Contacto QA");contains("Inicio fijo: Hola, soy Nexora, su asistente.")
    choose("Revisar");contains("Activar modo reunión");contains("Destinatario: Contacto QA")
    contains("Hola, soy Nexora, su asistente.");shot("20a-reunion-revision");choose("Activar")
    contains_scroll("Modo reunión activo");shot("20b-reunion-activa")
    time.sleep(1)
    adb("shell","am","start","-W","-n","com.whatsapp/com.ojunny.nexora.qa.FixtureActivity")
    for _ in range(10):
        if adb("shell","run-as","com.whatsapp","cat","files/replies.txt").decode().strip()=="1":break
        time.sleep(1)
    else:raise AssertionError("Meeting preset did not dispatch one authorized synthetic reply")
    assert adb("shell","run-as","com.whatsapp","cat","files/meeting_prefix_ok.txt").decode().strip()=="1","Meeting reply did not identify assistant"
    choose("Actualizar bandeja",scroll=True)
    for _ in range(3):adb("shell","input","swipe","400","420","400","1200","350")
    choose("Detener ahora",scroll=True);contains_scroll("En pausa")
    adb("shell","am","start","-W","-n","com.whatsapp/com.ojunny.nexora.qa.FixtureActivity","--ez","second","true");time.sleep(1)
    assert adb("shell","run-as","com.whatsapp","cat","files/replies.txt").decode().strip()=="1"
    prefs=adb("shell","run-as",P,"cat","shared_prefs/automation.xml").decode();assert 'name="meeting"' not in prefs
    choose("Elegir aplicaciones",scroll=True);choose("WhatsApp");choose("Guardar selección")
    contains("0 de 6 aplicaciones autorizadas")
    assert adb("shell","run-as","com.whatsapp","cat","files/replies.txt").decode().strip()=="1"
    shot("20-qa-permiso-revocado")
    assert "Success" in adb("uninstall","com.whatsapp").decode(), "Fixture cleanup failed"
    adb("shell","cmd","notification","disallow_listener",P+"/com.ojunny.nexora.NotificationInboxService")
def main():
    assert os.environ.get("CI")=="true" and os.environ.get("GITHUB_ACTIONS")=="true", "Disposable CI emulator only"
    assert adb("shell","getprop","ro.kernel.qemu").decode().strip()=="1", "Not an emulator"
    for setting in ["window_animation_scale","transition_animation_scale","animator_duration_scale"]:
        adb("shell","settings","put","global",setting,"0")
    adb("shell","wm","size","720x1536");adb("shell","wm","density","320")
    launch();contains("NEXORA");shot("01-inicio")
    choose("Conexiones");contains("Conecta tu cuenta");shot("02-conexiones")
    choose("Modelos y modo automático");contains("Inteligencia a tu medida");contains("Selección manual bloqueada");shot("02a-modelos-auto")
    choose("Modo automático");contains("Vincula tu cuenta para habilitar la selección.");shot("02b-modelos-manual")
    assert any(n.get("text","").startswith("Agente predeterminado") and n.get("enabled")=="false" for n in dump().iter("node"))
    choose("Modo automático");contains("Selección manual bloqueada")
    choose("Flujos");contains("Centro de automatización");shot("03-flujos")
    choose("Configurar respuestas");contains("Mensajería inteligente");contains("Permitir acceso a notificaciones");shot("04-reglas-sin-permiso")
    choose("Mi día");contains("Mi día");choose("＋  Nueva tarea")
    contains("Nueva tarea");shot("05a-dialogo")
    adb("shell","input","text","QA%starea")
    contains("QA tarea")
    # Some Android themes uppercase dialog buttons and the IME can obscure them.
    ime=adb("shell","dumpsys","input_method").decode(errors="replace")
    if re.search(r"\bmInputShown=true\b",ime):
        adb("shell","input","keyevent","4");time.sleep(.5)
    shot("05b-dialogo-escrito")
    choose("Guardar");contains("QA tarea");shot("05-tarea")
    choose("Asistente proactivo");contains_scroll("Todavía no tiene un recordatorio.")
    choose("Posponer sugerencia 24h",scroll=True);contains_scroll("No hay sugerencias de tareas pendientes ahora.");shot("05c-sugerencia-pospuesta")
    adb("shell","am","force-stop",P);launch();choose("Mi día");contains("QA tarea")
    choose("Asistente proactivo");contains_scroll("No hay sugerencias de tareas pendientes ahora.")
    choose("Mi día")
    choose("Programar recordatorio",scroll=True);choose("En 15 minutos");choose("Programar")
    # Android 15's normal permission prompt, on this disposable synthetic device only.
    choose("Don't allow");contains("QA tarea");contains_scroll("Programar recordatorio");shot("06-permiso-denegado")
    # Grant permission in the test harness, not by bypassing any user's Android consent.
    adb("shell","pm","grant",P,"android.permission.POST_NOTIFICATIONS")
    choose("Programar recordatorio",scroll=True);choose("En 15 minutos");choose("Programar");contains_scroll("Aviso previsto");shot("07-programado")
    choose("Cancelar recordatorio",scroll=True);contains_scroll("Programar recordatorio")
    assert not any("Aviso previsto" in n.get("text","") for n in dump().iter("node"))
    choose("Programar recordatorio",scroll=True);choose("En 1 minuto");choose("Programar");contains_scroll("Aviso previsto")
    adb("shell","input","keyevent","3")  # Home, not force-stop: Android force-stop cancels alarms.
    # No app activity is foreground, no dispatch is injected; observe Android's own notification.
    for _ in range(24):
        info=adb("shell","dumpsys","notification","--noredact").decode(errors="replace")
        if "Recordatorio de Nexora" in info and P in info and "QA tarea" in info:break
        time.sleep(10)
    else:raise AssertionError("No local reminder observed within awake AVD window")
    adb("shell","cmd","statusbar","expand-notifications");time.sleep(1);shot("08-aviso-android")
    adb("shell","cmd","statusbar","collapse")
    launch();choose("Mi día");contains_scroll("Aviso emitido a Android");shot("09-aviso-emitido")
    choose("Configurar seguimiento",scroll=True);contains("Cada 15 min · 2 repeticiones")
    assert not any("(QA)" in n.get("text","") for n in dump().iter("node")), "Accelerated intervals exposed in distributed APK"
    choose("Cada 15 min · 2 repeticiones");choose("En 15 minutos");choose("Programar")
    contains_scroll("Cada 15 min · 2 de 2 repeticiones disponibles");shot("09a-seguimiento-real-configurado")
    choose("Mi día");choose("Asistente proactivo");choose("Pausar seguimientos");contains("Repeticiones en pausa")
    choose("Configurar horario de silencio");contains("Silencio para repeticiones");choose("Silencio para repeticiones");choose("Guardar horario");contains("Silencio desactivado");choose("Reanudar seguimientos");contains("Repeticiones habilitadas");shot("09b-controles-seguimiento")
    choose("Mi día");choose("Cancelar recordatorio",scroll=True)
    routine_smoke();privacy_smoke()
    choose("Inicio");contains("NEXORA")
    print("PASS: launch, connections, automation, permission gate, task persists after restart; local reminder denied, scheduled, canceled, delivered by Android; local routine persisted, reviewed, volume applied and task saved, stopped without next task, edited, external Android settings opened and deleted; privacy selection granted/revoked; eligible synthetic Android message blocked without linked account; canceled final review dispatched zero replies; proactive suggestion accepted locally and second dismissed, no message dispatch; production follow-up configured with actual 15-min interval, paused and canceled; single-recipient meeting preset reviewed and dispatched one synthetic identified reply, stopped and revoked")
if __name__=="__main__":main()
