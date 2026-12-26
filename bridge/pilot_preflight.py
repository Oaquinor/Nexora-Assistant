"""Run only on the isolated, private pilot host. No setup, login, or token printing.

Default: read-only gateway check. --probe-provider makes one small, explicit,
potentially quota-consuming test request per configured agent (no retry).
Never pass credentials on the command line. No provider credentials are read.
"""
import argparse
import json
import os
from pathlib import Path
import secrets
import shutil
import stat
import sys
import urllib.error
import urllib.parse
import urllib.request
from model_catalog import Catalog
from nexora_bridge import NoRedirect, MAX_RESPONSE

class PreflightError(Exception):
    pass

def validate_origin(origin):
    u=urllib.parse.urlsplit(origin)
    if u.scheme!="http" or u.hostname not in ("127.0.0.1","::1","localhost") or not u.port or u.username or u.password or u.query or u.fragment or u.path not in ("","/"):
        raise PreflightError("Gateway must be an explicit local loopback HTTP origin")
    return origin.rstrip("/")

def check_state_dir(db_path):
    if os.name!="posix":
        raise PreflightError("Use an isolated Linux/WSL VM/service account with private filesystem permissions")
    p=Path(db_path)
    if not p.is_absolute() or p.is_symlink() or p.parent.is_symlink() or p.parent.resolve()!=p.parent:
        raise PreflightError("Use an absolute, nonsymlinked private state path")
    try:
        parent=p.parent.stat()
        if not stat.S_ISDIR(parent.st_mode) or parent.st_uid!=os.getuid() or stat.S_IMODE(parent.st_mode)&0o077:
            raise PreflightError("State directory must be owned by the pilot user and mode 0700")
        if p.exists():
            db=p.stat()
            if not stat.S_ISREG(db.st_mode) or db.st_uid!=os.getuid() or stat.S_IMODE(db.st_mode)&0o077:
                raise PreflightError("Existing SQLite DB is not private")
    except OSError:
        raise PreflightError("Create the private state directory before running") from None

def request_json(opener, origin, path, token=None, payload=None):
    req=urllib.request.Request(origin+path,
        data=json.dumps(payload).encode() if payload is not None else None,
        headers={"Accept":"application/json","Content-Type":"application/json",**({"Authorization":"Bearer "+token} if token else {})})
    try:
        with opener.open(req,timeout=90 if payload is not None else 8) as response:
            body=response.read(MAX_RESPONSE+1)
            if len(body)>MAX_RESPONSE:
                raise PreflightError("Gateway response too large")
            return json.loads(body)
    except urllib.error.HTTPError as ex:
        raise PreflightError("Gateway HTTP "+str(ex.code)+" at "+path) from None
    except (OSError,ValueError):
        raise PreflightError("Gateway unavailable or invalid JSON at "+path) from None

def run(origin, token, catalog, *, probe=False):
    origin=validate_origin(origin)
    if not isinstance(token,str) or len(token)<32 or any(c in token for c in "\r\n"):
        raise PreflightError("Missing or weak private gateway token")
    opener=urllib.request.build_opener(urllib.request.ProxyHandler({}),NoRedirect())
    try:
        request_json(opener,origin,"/v1/models")
    except PreflightError as ex:
        if "HTTP 401" not in str(ex) and "HTTP 403" not in str(ex):
            raise PreflightError("Could not prove the local models endpoint rejects anonymous access") from None
    else:
        raise PreflightError("Anonymous access to gateway models must be rejected")
    body=request_json(opener,origin,"/v1/models",token)
    if not isinstance(body,dict) or not isinstance(body.get("data"),list):
        raise PreflightError("Gateway did not return an agent list")
    actual={entry.get("id") for entry in body["data"] if isinstance(entry,dict) and isinstance(entry.get("id"),str)}
    missing=set(catalog.entries)-actual
    if missing:
        raise PreflightError("One or more configured agents do not exist on the local Gateway")
    result={"gateway_authenticated":True,"agent_targets_confirmed":len(catalog.entries),"provider_probe":"not requested"}
    if probe:
        verified=0
        for agent in catalog.entries:
            marker="NEXORA-"+secrets.token_hex(4).upper()
            res=request_json(opener,origin,"/v1/chat/completions",token,{"model":agent,"messages":[{"role":"user","content":"Text-only connectivity test. Do not use tools. Reply exactly: "+marker}],"stream":False})
            try:
                msg=res["choices"][0]["message"]
                if msg.get("tool_calls") or msg.get("content","").strip()!=marker:
                    raise ValueError()
            except (TypeError,KeyError,IndexError,AttributeError,ValueError):
                raise PreflightError("Provider probe did not produce the expected plain text for an approved agent") from None
            verified+=1
        result["provider_probe"]="passed";result["agents_returning_probe"]=verified
    return result

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--probe-provider",action="store_true",help="Consumes account quota; use only after the owner authorizes a small real test")
    args=parser.parse_args()
    try:
        if shutil.which("openclaw") is None:
            raise PreflightError("OpenClaw CLI is not installed in this isolated environment")
        if os.environ.get("NEXORA_MOBILE_TOKEN"):
            raise PreflightError("Managed pilot must not use a shared mobile token")
        check_state_dir(os.environ.get("NEXORA_SESSION_DB",""))
        entries=json.loads(os.environ["NEXORA_MODEL_CATALOG"]) if os.environ.get("NEXORA_MODEL_CATALOG") else None
        catalog=Catalog(os.environ.get("NEXORA_AGENT","openclaw/default"),entries)
        result=run(os.environ.get("OPENCLAW_ORIGIN","http://127.0.0.1:19789"),os.environ.get("OPENCLAW_GATEWAY_TOKEN",""),catalog,probe=args.probe_provider)
        print(json.dumps(result,ensure_ascii=False))
    except (PreflightError,ValueError) as ex:
        # Avoid printing exception details from arbitrary config/JSON strings.
        print(str(ex) if isinstance(ex,PreflightError) else "Invalid pilot configuration",file=sys.stderr)
        return 1
    return 0
if __name__=="__main__":sys.exit(main())
