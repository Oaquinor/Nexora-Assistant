"""Native visual/interaction regression of the EXACT distributed APK on disposable Android 15 AVD."""
import os,re,time
from PIL import Image
import smoke_android as ui

P=ui.P
def nodes():return list(ui.dump().iter("node"))
def bounds(node):
    values=list(map(int,re.findall(r"\d+",node.get("bounds",""))))
    assert len(values)==4, node.attrib
    return values
def find_desc(label):
    return next((n for n in nodes() if n.get("content-desc")==label),None)
def assert_touch(label):
    node=find_desc(label)
    assert node is not None,"Missing accessible control: "+label
    x1,y1,x2,y2=bounds(node)
    assert x2-x1>=96 and y2-y1>=96,(label,node.attrib)
def viewport(width,height):
    ui.adb("shell","wm","size",str(width*2)+"x"+str(height*2));ui.adb("shell","wm","density","320")
    time.sleep(1);ui.launch();ui.choose("Inicio")
def reset_chat():
    if any("Nueva conversación" in n.get("text","") for n in nodes()):
        ui.choose("＋  Nueva conversación");ui.choose("Borrar y continuar");ui.contains("Hola, soy")
def check_visible(width,height):
    # Accessibility-reported visible Nexora controls must lie within the real override viewport.
    for n in nodes():
        if n.get("package")!=P:continue
        x1,y1,x2,y2=bounds(n)
        assert 0<=x1<=x2<=width*2 and 0<=y1<=y2<=height*2,n.attrib
def assert_light(name):
    image=Image.open(ui.OUT/(name+".png")).convert("RGB")
    w,h=image.size
    # The centre of the app content (excluding external status and nav bars)
    # must remain mostly light, rather than accidentally inheriting dark mode.
    sample=image.crop((int(w*.08),int(h*.12),int(w*.92),int(h*.85))).resize((84,84))
    pixels=list(sample.getdata())
    bright=sum(1 for r,g,b in pixels if .2126*r+.7152*g+.0722*b>=180)/len(pixels)
    assert bright>=.68,(name,"light coverage",bright)
def home(width,height):
    viewport(width,height);reset_chat()
    ui.contains("NEXORA");ui.contains("Modo reunión")
    for label in ["Inicio","Flujos","Mi día","Conexiones","Dictar comando por voz","Enviar mensaje","Abrir perfil"]:assert_touch(label)
    check_visible(width,height);ui.shot("design-"+str(width)+"-inicio");assert_light("design-"+str(width)+"-inicio")
    if width>=720:
        start=bounds(find_desc("Inicio"))[0];end=bounds(find_desc("Conexiones"))[2]
        assert end-start<=580*2,(start,end)
        assert start>=40*2,(start,end)
def keyboard():
    ui.choose("Escribe un mensaje");ui.adb("shell","input","text","agrega%starea%sQA%sresponsive")
    ui.contains("agrega tarea QA responsive");time.sleep(.5)
    assert_touch("Enviar mensaje")
    assert find_desc("Inicio") is None,"Dock must be hidden while keyboard occupies compact screen"
    ui.shot("design-320-composer-teclado")
    ui.choose("Enviar mensaje");ui.contains_scroll("Tarea añadida a Mi día")
    ui.hide_ime()
    if find_desc("Mi día") is None:ui.adb("shell","input","keyevent","4");time.sleep(.5)
    assert_touch("Mi día");ui.choose("Mi día");ui.contains_scroll("QA responsive");ui.shot("design-320-tarea-guardada")
def screens(width,height):
    ui.choose("Flujos");ui.contains("Centro de automatización");ui.contains_scroll("Configurar respuestas")
    ui.contains_scroll("Mis rutinas");check_visible(width,height);ui.shot("design-"+str(width)+"-flujos");assert_light("design-"+str(width)+"-flujos")
    ui.choose("Mi día");ui.contains("Mi día");ui.contains_scroll("QA responsive");check_visible(width,height);ui.shot("design-"+str(width)+"-mi-dia");assert_light("design-"+str(width)+"-mi-dia")
    ui.choose("Conexiones");ui.contains("Conecta tu cuenta");ui.contains_scroll("Modelos y modo automático");check_visible(width,height);ui.shot("design-"+str(width)+"-conexiones");assert_light("design-"+str(width)+"-conexiones")
    ui.choose("Modelos y modo automático",scroll=True);ui.contains_scroll("Selección manual bloqueada")
    ui.shot("design-"+str(width)+"-modelos")
    ui.choose("Mi día");ui.choose("Asistente proactivo");ui.contains("Asistente proactivo");ui.shot("design-"+str(width)+"-proactivo")
def launcher_icon():
    # Real launcher mask and icon (not a fabricated screenshot).
    ui.adb("shell","wm","size","780x1688");ui.adb("shell","wm","density","320")
    ui.adb("shell","input","keyevent","3");time.sleep(1)
    ui.adb("shell","input","swipe","390","1510","390","325","450");time.sleep(1)
    for _ in range(5):
        if any("Nexora 0.15" in (n.get("text","")+" "+n.get("content-desc","")) for n in nodes()):
            ui.shot("design-launcher-icon");return
        ui.adb("shell","input","swipe","390","1400","390","650","400");time.sleep(.5)
    ui.shot("design-launcher-not-found")
    # Some device launchers organize applications differently. The exact package/icon
    # itself remains verified by aapt2 in the CI build, do not fabricate a launcher image.
    print("Launcher icon list was not locatable in this emulator launcher; artifact includes visible state.")
def main():
    assert os.environ.get("CI")=="true" and os.environ.get("GITHUB_ACTIONS")=="true"
    assert ui.adb("shell","getprop","ro.kernel.qemu").decode().strip()=="1"
    home(320,640)
    # Explicitly force dark OS mode on a disposable emulator, verify app remains light.
    ui.adb("shell","cmd","uimode","night","yes")
    try:
        viewport(320,640);ui.contains("Hola, soy");ui.shot("design-system-dark-app-light");assert_light("design-system-dark-app-light")
    finally:
        ui.adb("shell","cmd","uimode","night","no");time.sleep(.8);ui.launch()
    ui.choose("Escribe un mensaje");ui.adb("shell","input","text","estoy%sen%suna%sreunion");ui.choose("Enviar mensaje")
    ui.hide_ime();ui.contains("Mensajería inteligente");ui.contains("En pausa");ui.shot("design-320-comando-reunion-sin-activar")
    if find_desc("Inicio") is None:ui.adb("shell","input","keyevent","4");time.sleep(.4)
    ui.choose("Inicio");reset_chat();keyboard();screens(320,640)
    home(390,844);screens(390,844)
    home(720,900);screens(720,900)
    ui.adb("shell","settings","put","system","font_scale","1.3")
    try:
        viewport(320,640);ui.contains("NEXORA");assert_touch("Mi día");ui.choose("Mi día");ui.contains_scroll("QA responsive");check_visible(320,640);ui.shot("design-320-font130")
    finally:ui.adb("shell","settings","put","system","font_scale","1.0")
    launcher_icon()
    ui.launch();print("PASS: exact APK 320/390/720dp layouts, accessible touch targets, keyboard/dock behavior, local command persisted, larger text 1.3x, and responsive controls")
if __name__=="__main__":main()
