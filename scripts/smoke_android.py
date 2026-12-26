"""Smoke test on an authorized synthetic AVD. No real notifications, accounts or messages."""
import os,re,subprocess,time,xml.etree.ElementTree as ET
from pathlib import Path
P="com.ojunny.nexora.preview05"
OUT=Path(os.environ.get("NEXORA_SMOKE_OUT","smoke-results"));OUT.mkdir(exist_ok=True)
def adb(*args):
    return subprocess.check_output(["adb",*args], timeout=45)
def dump():
    for _ in range(4):
        try:
            adb("shell","uiautomator","dump","/sdcard/nexora.xml")
            return ET.fromstring(adb("shell","cat","/sdcard/nexora.xml"))
        except (subprocess.SubprocessError,ET.ParseError):time.sleep(1)
    raise RuntimeError("No UI hierarchy")
def choose(label):
    for _ in range(3):
        root=dump()
        for n in root.iter("node"):
            if any(n.get(key, "").replace("’", "\x27").casefold()==label.replace("’", "\x27").casefold() for key in ("text", "content-desc")):
                m=list(map(int,re.findall(r"\d+",n.attrib["bounds"])))
                if len(m)==4 and m[2]>m[0] and m[3]>m[1]:
                    adb("shell","input","tap",str((m[0]+m[2])//2),str((m[1]+m[3])//2));time.sleep(.5);return
        time.sleep(.6)
    shot("failure-control")
    (OUT/"failure-hierarchy.xml").write_bytes(ET.tostring(root,encoding="utf-8"))
    raise AssertionError("Control unavailable: "+label)
def contains(value):
    root=dump()
    assert any(value in n.get("text","") or value in n.get("content-desc","") for n in root.iter("node")),value
def shot(name):
    (OUT/(name+".png")).write_bytes(adb("exec-out","screencap","-p"))
def launch():
    adb("shell","am","start","-W","-n",P+"/com.ojunny.nexora.MainActivity");time.sleep(1)
def main():
    for setting in ["window_animation_scale","transition_animation_scale","animator_duration_scale"]:
        adb("shell","settings","put","global",setting,"0")
    adb("shell","wm","size","720x1536");adb("shell","wm","density","320")
    launch();contains("NEXORA");shot("01-inicio")
    choose("Conexiones");contains("Cuenta de IA sin vincular");shot("02-conexiones")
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
    adb("shell","am","force-stop",P);launch();choose("Mi día");contains("QA tarea")
    choose("Programar recordatorio");choose("En 15 minutos");choose("Programar")
    # Android 15's normal permission prompt, on this disposable synthetic device only.
    choose("Don't allow");contains("QA tarea");contains("Programar recordatorio");shot("06-permiso-denegado")
    # Grant permission in the test harness, not by bypassing any user's Android consent.
    adb("shell","pm","grant",P,"android.permission.POST_NOTIFICATIONS")
    choose("Programar recordatorio");choose("En 15 minutos");choose("Programar");contains("Aviso previsto");shot("07-programado")
    choose("Cancelar recordatorio");contains("Programar recordatorio")
    assert not any("Aviso previsto" in n.get("text","") for n in dump().iter("node"))
    choose("Programar recordatorio");choose("En 1 minuto");choose("Programar");contains("Aviso previsto")
    adb("shell","input","keyevent","3")  # Home, not force-stop: Android force-stop cancels alarms.
    # No app activity is foreground, no dispatch is injected; observe Android's own notification.
    for _ in range(24):
        info=adb("shell","dumpsys","notification","--noredact").decode(errors="replace")
        if "Recordatorio de Nexora" in info and P in info and "QA tarea" in info:break
        time.sleep(10)
    else:raise AssertionError("No local reminder observed within awake AVD window")
    adb("shell","cmd","statusbar","expand-notifications");time.sleep(1);shot("08-aviso-android")
    adb("shell","cmd","statusbar","collapse")
    launch();choose("Mi día");contains("Aviso emitido a Android");shot("09-aviso-emitido")
    choose("Inicio");contains("NEXORA")
    print("PASS: launch, connections, automation, permission gate, task persists after restart; local reminder denied, scheduled, canceled, delivered by Android")
if __name__=="__main__":main()
