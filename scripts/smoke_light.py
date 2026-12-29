"""Real adaptive appearance acceptance: system/explicit modes, persistence, and native surfaces."""
import os,time
import smoke_android as ui
from smoke_design import assert_light,assert_dark,assert_touch,check_visible

def capture(name,dark=False):
    ui.shot(name);(assert_dark if dark else assert_light)(name)
def theme(label,status):
    ui.choose("Tema "+label,scroll=True)
    ui.contains_scroll("Tema: "+status)
def osmode(mode):
    ui.adb("shell","cmd","uimode","night",mode);time.sleep(1.3)
def home():
    ui.choose("Inicio");ui.contains("Hola, soy")

def main():
    assert os.environ.get("CI")=="true" and os.environ.get("GITHUB_ACTIONS")=="true"
    assert ui.adb("shell","getprop","ro.kernel.qemu").decode().strip()=="1"
    ui.adb("shell","wm","size","780x1688");ui.adb("shell","wm","density","320")
    osmode("yes");ui.launch();ui.contains("Hola, soy");capture("theme-system-dark-home",True)
    ui.choose("Abrir perfil");theme("Claro","Claro · Claro activo");capture("theme-manual-light-settings")
    # Explicit light stays light with OS dark and after process restart.
    ui.adb("shell","am","force-stop",ui.P);ui.launch();ui.contains("Hola, soy");capture("theme-manual-light-restored")
    ui.choose("Abrir perfil");theme("Sistema","Sistema · Oscuro activo");capture("theme-system-dark-settings",True)
    osmode("no");ui.contains_scroll("Tema: Sistema · Claro activo");capture("theme-system-light-settings")
    theme("Oscuro","Oscuro · Oscuro activo");capture("theme-manual-dark-settings",True)
    ui.adb("shell","am","force-stop",ui.P);ui.launch();ui.contains("Hola, soy");capture("theme-manual-dark-restored",True)
    ui.choose("Ver ejemplos de comandos");ui.contains("¿Qué quieres que haga?");ui.shot("theme-dark-dialog");ui.choose("Cerrar")
    ui.choose("Abrir perfil");theme("Sistema","Sistema · Claro activo");home();capture("theme-light-390-home")
    for label in ["Inicio","Flujos","Mi día","Conexiones","Dictar comando por voz","Enviar mensaje","Abrir perfil"]:assert_touch(label)
    check_visible(390,844)
    ui.choose("Ver ejemplos de comandos");ui.contains("¿Qué quieres que haga?");ui.shot("theme-light-dialog");ui.choose("Cerrar")
    ui.choose("Flujos");ui.contains("Centro de automatización");capture("theme-light-390-flujos")
    ui.choose("Mi día");ui.contains("TU PROGRESO");capture("theme-light-390-mi-dia")
    ui.choose("Conexiones");ui.contains("Conecta tu cuenta");capture("theme-light-390-conexiones")
    ui.adb("shell","wm","size","640x1280");time.sleep(1);home();capture("theme-light-320-home");check_visible(320,640)
    print("PASS: system dark/light, manual overrides, persistence across force-stop, dialogs and responsive light screens on exact APK")
if __name__=="__main__":main()
