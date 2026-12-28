"""Actual separate CI browser intercept; no real OpenAI login or inference."""
import os,time,re
import smoke_android as ui
P=ui.P
FIXTURE="com.ojunny.nexora.loginfixture"
def main():
    assert os.environ.get("CI")=="true" and os.environ.get("GITHUB_ACTIONS")=="true"
    assert ui.adb("shell","getprop","ro.kernel.qemu").decode().strip()=="1"
    # Role holder is replaced only in the disposable emulator. Browser fixture has no remote network code.
    ui.adb("shell","cmd","role","add-role-holder","android.app.role.BROWSER",FIXTURE)
    resolved=ui.adb("shell","cmd","package","resolve-activity","--brief","-a","android.intent.action.VIEW","-d","https://auth.openai.com/api/accounts/authorize").decode()
    assert FIXTURE in resolved,"Fixture browser not selected; refusing to open login"
    ui.launch();ui.choose("Conexiones");ui.contains("Continuar con ChatGPT");ui.shot("login-01-primary")
    ui.choose("Continuar con ChatGPT");ui.contains("Nexora QA · sin cuenta real")
    ui.shot("login-02-fixture")
    nodes=list(ui.dump().iter("node"))
    denial=next((n for n in nodes if n.get("text","").casefold()=="denegar autorización qa".casefold()),None)
    assert denial is not None and denial.get("enabled")=="true","Browser QA denial control missing or disabled"
    xy=list(map(int,re.findall(r"\d+",denial.attrib["bounds"])))
    assert len(xy)==4 and xy[1]>=160 and xy[3]>xy[1], "Browser QA denial control under system bars"
    ui.choose("Denegar autorización QA")
    for _ in range(10):
        try:
            if ui.adb("shell","run-as",FIXTURE,"cat","files/denied.txt").decode().strip()=="1":break
        except Exception:pass
        time.sleep(.5)
    else:
        ui.shot("login-failure-after-denial");(ui.OUT/"login-failure-hierarchy.xml").write_bytes(ui.ET.tostring(ui.dump(),encoding="utf-8"))
        raise AssertionError("No matching synthetic denial reached callback")
    ui.contains("Conecta tu cuenta");ui.shot("login-03-denied-no-account")
    ui.choose("Continuar con ChatGPT");ui.contains("Nexora QA · sin cuenta real");ui.choose("Volver sin autorizar");ui.contains("Continúa en ChatGPT");ui.choose("Cancelar")
    ui.contains("Conecta tu cuenta");ui.shot("login-04-cancelled-no-account")
    # The persisted record only stores an opaque encrypted document with host ID; no real tokens.
    saved=ui.adb("shell","run-as",P,"cat","shared_prefs/chatgpt_accounts.xml").decode()
    assert 'name="data"' in saved and "urn:uuid:" not in saved and "access_token" not in saved and "refresh_token" not in saved
    ui.choose("Abrir perfil");ui.contains("Sin cuenta vinculada");ui.contains_scroll("Conexión avanzada · OpenClaw");ui.shot("login-05-settings")
    ui.adb("uninstall",FIXTURE)
    print("PASS: exact APK official primary button, system browser handoff to synthetic CI browser, loopback denial, cancel, encrypted host and separate advanced OpenClaw; no real login or provider calls.")
if __name__=="__main__":main()
