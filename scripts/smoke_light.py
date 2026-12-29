"""Fast native visual acceptance of a fresh light preview. Full functional QA runs separately."""
import os,time
import smoke_android as ui
from smoke_design import assert_light,assert_touch,check_visible

def capture(name):
    ui.shot(name);assert_light(name)

def main():
    assert os.environ.get("CI")=="true" and os.environ.get("GITHUB_ACTIONS")=="true"
    assert ui.adb("shell","getprop","ro.kernel.qemu").decode().strip()=="1"
    ui.adb("shell","wm","size","780x1688");ui.adb("shell","wm","density","320")
    ui.adb("shell","cmd","uimode","night","yes")
    ui.launch();ui.contains("Hola, soy");capture("light-390-home")
    for label in ["Inicio","Flujos","Mi día","Conexiones","Dictar comando por voz","Enviar mensaje","Abrir perfil"]:
        assert_touch(label)
    check_visible(390,844)
    ui.choose("Ver ejemplos de comandos");ui.contains("¿Qué quieres que haga?")
    ui.shot("light-390-dialog");ui.choose("Cerrar")
    ui.choose("Flujos");ui.contains("Centro de automatización");capture("light-390-flujos")
    ui.choose("Mi día");ui.contains("TU PROGRESO");capture("light-390-mi-dia")
    ui.choose("Conexiones");ui.contains("Conecta tu cuenta");capture("light-390-conexiones")
    ui.adb("shell","wm","size","640x1280");time.sleep(1)
    ui.choose("Inicio");ui.contains("Hola, soy");capture("light-320-home");check_visible(320,640)
    ui.adb("shell","cmd","uimode","night","no")
    print("PASS: light design on exact APK even on dark OS, home, dialog, flows, day, connections and compact viewport")
if __name__=="__main__":main()
