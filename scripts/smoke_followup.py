"""Accelerated follow-up QA only, separate package and artifact; no real accounts or devices."""
import os,time,re
import smoke_android as ui

ui.P="com.ojunny.nexora.preview10qa"
P=ui.P
TASK="QA seguimiento real"
def active(title):
    info=ui.adb("shell","dumpsys","notification","--noredact").decode(errors="replace")
    # Match an active NotificationRecord from this exact package and task, not notification history.
    section=re.search(r"(?m)^\s*Notification List:",info)
    if section:
        info=info[section.end():]
        info=re.split(r"\n\s*(?:Enqueued Notification List|Snoozed notifications|Ranking Config|Notification History|Archive):",info,maxsplit=1)[0]
    for block in re.split(r"NotificationRecord\(",info)[1:]:
        if "pkg="+P in block and title in block and TASK in block:return True
    return False
def wait_notice(title):
    for _ in range(36):
        if active(title):return
        time.sleep(10)
    ui.shot("followup-failure");raise AssertionError("No actual Android notification: "+title)
def tap_action(label):
    # Do not toggle the shade while it is already open: SystemUI can race the
    # collapse/expand commands. Verify its exact action is present before tapping.
    for _ in range(5):
        root=ui.dump()
        if any(n.get("text","").casefold()==label.casefold() for n in root.iter("node")):
            ui.choose(label)
            ui.adb("shell","cmd","statusbar","collapse");time.sleep(1)
            return
        if any(n.get("text","") in ("Seguimiento de Nexora","Recordatorio de Nexora") for n in root.iter("node")):
            ui.adb("shell","input","swipe","360","420","360","850","400")
        else:
            ui.adb("shell","cmd","statusbar","expand-notifications")
        time.sleep(2)
    ui.shot("followup-action-unavailable");raise AssertionError("Notification action unavailable: "+label)
def main():
    assert os.environ.get("CI")=="true" and os.environ.get("GITHUB_ACTIONS")=="true"
    assert ui.adb("shell","getprop","ro.kernel.qemu").decode().strip()=="1"
    ui.adb("shell","svc","power","stayon","true")
    ui.adb("shell","wm","size","720x1536");ui.adb("shell","wm","density","320")
    for setting in ["window_animation_scale","transition_animation_scale","animator_duration_scale"]:
        ui.adb("shell","settings","put","global",setting,"0")
    ui.adb("shell","pm","grant",P,"android.permission.POST_NOTIFICATIONS")
    ui.launch();ui.choose("Mi día");ui.choose("Asistente proactivo")
    ui.choose("Configurar horario de silencio");ui.choose("Silencio para repeticiones");ui.choose("Guardar horario")
    ui.contains("Silencio desactivado");ui.choose("Mi día")
    ui.choose("＋  Nueva tarea");ui.adb("shell","input","text",TASK.replace(" ","%s"));ui.contains(TASK);ui.hide_ime();ui.choose("Guardar")
    ui.choose("Configurar seguimiento",scroll=True);ui.choose("Cada 1 min · 3 repeticiones (QA)");ui.choose("En 1 minuto");ui.choose("Programar")
    ui.contains_scroll("Cada 1 min · 3 de 3 repeticiones disponibles");ui.shot("followup-01-programado")
    # Persist the sequence through a force stop; reopen restores Android's alarm.
    ui.adb("shell","am","force-stop",P);ui.launch();ui.choose("Mi día");ui.contains_scroll("3 de 3 repeticiones disponibles")
    ui.adb("shell","input","keyevent","3")
    wait_notice("Recordatorio de Nexora")
    wait_notice("Seguimiento de Nexora")
    ui.adb("shell","cmd","statusbar","expand-notifications");time.sleep(1);ui.shot("followup-02-repeticion-real")
    tap_action("Posponer 1 min")
    ui.launch();ui.choose("Mi día");ui.contains_scroll("Pospuesto desde notificación");ui.contains_scroll("2 de 3 repeticiones disponibles");ui.shot("followup-03-pospuesto")
    ui.adb("shell","input","keyevent","3");wait_notice("Recordatorio de Nexora")
    pending=ui.adb("shell","run-as",P,"cat","shared_prefs/task_reminders.xml").decode()
    assert "due_" in pending, "Expected one future automatic repeat before completion"
    tap_action("Hecho")
    ui.launch();ui.choose("Mi día");ui.contains_scroll("1 de 1 tareas");ui.contains_scroll("Completado desde notificación");ui.shot("followup-04-completada")
    prefs=ui.adb("shell","run-as",P,"cat","shared_prefs/task_reminders.xml").decode()
    assert "due_" not in prefs and "action_" not in prefs, "Future alarm or action still persisted"
    assert not active("Recordatorio de Nexora") and not active("Seguimiento de Nexora"), "Completed reminder remains active"
    print("PASS: QA-only accelerated sequence persisted after force-stop; initial alarm and real follow-up reached Android; user snoozed without resetting budget; real snoozed alert completed by notification action; no pending alarm/action remains")
if __name__=="__main__":main()
