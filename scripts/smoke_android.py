"""Smoke test on an authorized synthetic AVD. No real notifications, accounts or messages."""
import os,re,subprocess,time,xml.etree.ElementTree as ET
from pathlib import Path
P="com.ojunny.nexora.preview03"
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
            if n.get("text")==label or n.get("content-desc")==label:
                m=list(map(int,re.findall(r"\d+",n.attrib["bounds"])))
                if len(m)==4 and m[2]>m[0] and m[3]>m[1]:
                    adb("shell","input","tap",str((m[0]+m[2])//2),str((m[1]+m[3])//2));time.sleep(.5);return
        time.sleep(.6)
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
    choose("Flujos");contains("Centro de automatización");shot("03-flujos")
    choose("Configurar respuestas");contains("Mensajería inteligente");contains("Permitir acceso a notificaciones");shot("04-reglas-sin-permiso")
    choose("Mi día");contains("Mi día");choose("＋  Nueva tarea")
    adb("shell","input","text","QA%starea");choose("Guardar");contains("QA tarea");shot("05-tarea")
    adb("shell","am","force-stop",P);launch();choose("Mi día");contains("QA tarea")
    choose("Inicio");contains("NEXORA")
    print("PASS: launch, connections, automation, permission gate, task persists after restart")
if __name__=="__main__":main()
