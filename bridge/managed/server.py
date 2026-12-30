"""Nexora-controlled login and text bridge routing.
Run on loopback behind approved HTTPS. The app never exposes or accepts internal
gateway addresses, provider tokens, or operator invitation codes.
"""
import json, os, re, threading, time
from pathlib import Path
from collections import deque
from urllib.parse import urlsplit
import httpx
from fastapi import FastAPI, Request
from fastapi.responses import JSONResponse, HTMLResponse, RedirectResponse, Response
from starlette.concurrency import run_in_threadpool
from .store import Store, opaque, TTL, subject_key
from .oidc import OpenAiIdentity

COOKIE="__Host-nexora-signin"
MAX=256*1024
MAX_RESPONSE=512*1024
PATHS={"GET":{"/health","/v1/models"},"POST":{"/v1/chat/completions","/v1/plans/propose","/v1/replies/draft"}}
def https_origin(value):
    u=urlsplit(value)
    if u.scheme!="https" or not u.hostname or u.username or u.password or u.query or u.fragment or u.path not in ("","/"):
        raise ValueError("Configure a fixed public HTTPS origin")
    return value.rstrip("/")
class Routes:
    def __init__(self,entries):
        self.entries={}
        ports=set();tokens=set()
        for sub,route in entries.items():
            if not isinstance(sub,str) or not re.fullmatch(r"[a-f0-9]{64}",sub) or not isinstance(route,dict) or set(route)!={"origin","token"}:
                raise ValueError("invalid route")
            u=urlsplit(route["origin"])
            if u.scheme!="http" or u.hostname!="127.0.0.1" or not u.port or u.username or u.password or u.path not in ("","/") or u.query or u.fragment:
                raise ValueError("Each bridge must be on a dedicated loopback port")
            token=route["token"]
            if not isinstance(token,str) or not re.fullmatch(r"[A-Za-z0-9_-]{32,128}",token) or token in tokens or u.port in ports:
                raise ValueError("Distinct internal session and bridge port required for each account")
            tokens.add(token);ports.add(u.port);self.entries[sub]=(route["origin"].rstrip("/"),token)
    def provisioned(self,sub):return sub in self.entries
    def get(self,sub):return self.entries.get(sub)
class Limit:
    def __init__(self,count,seconds):
        self.count,self.seconds=count,seconds;self.values=deque();self.lock=threading.Lock()
    def take(self):
        with self.lock:
            now=time.monotonic()
            while self.values and now-self.values[0]>=self.seconds:self.values.popleft()
            if len(self.values)>=self.count:return False
            self.values.append(now);return True
def response(status,data):return JSONResponse(data,status_code=status,headers={"Cache-Control":"no-store","X-Content-Type-Options":"nosniff","Referrer-Policy":"no-referrer"})
def page(text,status=200):
    # Only fixed messages from this program. No untrusted callback input rendered.
    return HTMLResponse("<!doctype html><html lang='es'><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'><title>Nexora</title><main style='font-family:system-ui;max-width:32rem;margin:3rem auto;padding:1rem'><h1>Nexora</h1><p>"+text+"</p></main></html>",
        status_code=status,headers={"Cache-Control":"no-store","Referrer-Policy":"no-referrer","Content-Security-Policy":"default-src 'none'; style-src 'unsafe-inline'; frame-ancestors 'none'","X-Content-Type-Options":"nosniff"})
async def body(request,limit):
    if request.headers.get("content-type","").split(";")[0].strip().lower()!="application/json":raise ValueError("json required")
    current=bytearray()
    async for chunk in request.stream():
        current.extend(chunk)
        if len(current)>limit:raise ValueError("too large")
    obj=json.loads(current)
    if not isinstance(obj,dict):raise ValueError("object required")
    return obj
def auth(request):
    value=request.headers.get("authorization","")
    if not value.startswith("Bearer "):return None
    token=value[7:]
    return token if opaque(token) else None

def create_app(origin,store,identity,routes,upstream=None,private_owner=None):
    origin=https_origin(origin)
    app=FastAPI(title="Nexora managed",docs_url=None,redoc_url=None,openapi_url=None)
    if private_owner is not None:
        # Only Tailscale Serve on the SAME trusted host may supply this header.
        # Uvicorn must run --no-proxy-headers and listen on loopback only.
        # Serve strips client-provided identity headers; Funnel is forbidden.
        host=urlsplit(origin).hostname
        if not host or not host.endswith(".ts.net") or not isinstance(private_owner,str) or not private_owner or len(private_owner)>254:
            raise ValueError("Private pilot requires exact owner login and authenticated tailnet HTTPS")
        private_subject=subject_key("tailscale-serve",origin,private_owner)
        if set(routes.entries)!={private_subject}:raise ValueError("Private pilot must have exactly one owner route")
        @app.middleware("http")
        async def owner_only(request:Request,call_next):
            if (not request.client or request.client.host not in ("127.0.0.1","::1")
                or request.headers.getlist("tailscale-user-login")!=[private_owner]):
                return response(403,{"error":"private_owner_required"})
            return await call_next(request)
    starts=Limit(30,60);polls=Limit(300,60);proxylimit=Limit(60,60);parallel=threading.BoundedSemaphore(4)
    client=upstream or httpx.Client(timeout=httpx.Timeout(90,connect=5),follow_redirects=False,trust_env=False)

    @app.post("/v1/auth/start")
    async def start(request:Request):
        if not starts.take():return response(429,{"error":"try_later"})
        try:
            data=await body(request,1024)
            if set(data)!={"device_challenge"}:raise ValueError()
            tx,ticket=await run_in_threadpool(store.start,data["device_challenge"])
        except (ValueError,TypeError):return response(400,{"error":"invalid_request"})
        return response(200,{"transaction":tx,"browser_url":origin+"/auth/browser?ticket="+ticket,"expires_in":TTL})

    @app.get("/auth/browser")
    async def browser(ticket:str=""):
        if private_owner is not None:
            ok=await run_in_threadpool(store.verify_private_browser,ticket,private_subject)
            return page("Cuenta privada confirmada. Regresa a Nexora." if ok else "Este inicio expiró. Vuelve a Nexora.",200 if ok else 400)
        tx=await run_in_threadpool(store.browser,ticket)
        if tx is None:return page("Este inicio expiró. Vuelve a Nexora para comenzar de nuevo.",400)
        redirect=RedirectResponse(identity.authorization_url(tx["state"],tx["verifier"],tx["nonce"]),status_code=303,headers={"Cache-Control":"no-store","Referrer-Policy":"no-referrer"})
        redirect.set_cookie(COOKIE,tx["cookie"],max_age=TTL,httponly=True,secure=True,samesite="lax",path="/")
        return redirect

    @app.get("/auth/openai/callback")
    async def callback(request:Request,state:str="",code:str="",error:str=""):
        if private_owner is not None:return page("Este piloto usa la red privada.",404)
        tx=await run_in_threadpool(store.claim_callback,state,request.cookies.get(COOKIE,""))
        if tx is None:return page("No se confirmó el inicio. Vuelve a Nexora e inténtalo otra vez.",400)
        subject=None
        if not error:
            try:subject=await run_in_threadpool(identity.verify_code,code,tx["verifier"],tx["nonce"])
            except Exception:subject=None # no tokens, codes or provider errors logged
        ok=await run_in_threadpool(store.finish_callback,tx["id"],subject)
        result=page("Identidad confirmada. Regresa a Nexora para continuar." if ok else "No se completó el inicio. Regresa a Nexora.",200 if ok else 400)
        result.delete_cookie(COOKIE,path="/",secure=True,httponly=True,samesite="lax")
        return result

    @app.post("/v1/auth/complete")
    async def complete(request:Request):
        if not polls.take():return response(429,{"error":"try_later"})
        try:
            data=await body(request,2048)
            if set(data)!={"transaction","device_verifier"}:raise ValueError()
            status,session=await run_in_threadpool(store.complete,data["transaction"],data["device_verifier"],routes.provisioned)
        except (ValueError,TypeError):return response(400,{"error":"invalid_request"})
        if status=="ready":return response(200,{"status":"ready","token":session})
        return response(200 if status in ("pending","pending_activation","denied") else 410,{"status":status})

    @app.get("/v1/session/status")
    async def session_status(request:Request):
        value=auth(request)
        details=await run_in_threadpool(store.session_details,value) if value else None
        if details is None or details["expires_in"]<=0 or not routes.provisioned(details["subject"]):
            return response(401,{"error":"unauthorized"})
        return response(200,{"account_id":details["account_id"],"expires_in":details["expires_in"]})

    @app.post("/v1/session/revoke")
    async def revoke(request:Request):
        value=auth(request)
        if value is None or not await run_in_threadpool(store.revoke,value):return response(401,{"error":"unauthorized"})
        return response(200,{"revoked":True})

    async def proxy(request:Request):
        path=request.url.path
        if path not in PATHS.get(request.method,set()) or request.url.query:return response(404,{"error":"not_found"})
        value=auth(request)
        sub=await run_in_threadpool(store.session,value) if value else None
        route=routes.get(sub) if sub else None
        if route is None:return response(401,{"error":"unauthorized"})
        if not proxylimit.take() or not parallel.acquire(blocking=False):return response(429,{"error":"busy"})
        try:
            payload=None
            if request.method=="POST":
                try:payload=await body(request,MAX)
                except (ValueError,TypeError):return response(400,{"error":"invalid_request"})
            def relay():
                addr,internal=route
                with client.stream(request.method,addr+path,headers={"Authorization":"Bearer "+internal,"Accept":"application/json"},json=payload) as r:
                    raw=bytearray()
                    for chunk in r.iter_bytes():
                        raw.extend(chunk)
                        if len(raw)>MAX_RESPONSE:raise ValueError("upstream too large")
                    # Only JSON, no backend headers, cookies, redirects, or internal host names.
                    if r.status_code not in (200,400,401,403,409,429,502,503):raise ValueError("upstream refused")
                    obj=json.loads(raw)
                    if not isinstance(obj,dict):raise ValueError("upstream shape")
                    if r.status_code>=400:return r.status_code,{"error":"service_unavailable" if r.status_code>=500 else "service_rejected"}
                    return r.status_code,obj
            try:status,obj=await run_in_threadpool(relay)
            except Exception:return response(502,{"error":"service_unavailable"})
            if not await run_in_threadpool(store.session,value)==sub:return response(401,{"error":"revoked"})
            return response(status,obj)
        finally:parallel.release()

    for method,paths in PATHS.items():
        for path in paths:app.add_api_route(path,proxy,methods=[method],include_in_schema=False)
    return app

def private_json(path):
    p=Path(path)
    if p.is_symlink() or not p.is_file() or p.stat().st_mode&0o077:raise ValueError("Operator config must be a private 0600 file")
    return json.loads(p.read_text())
def production_app():
    settings=private_json(os.environ["NEXORA_MANAGED_CONFIG"])
    origin=https_origin(settings["public_origin"])
    if settings.get("mode")=="private_tailnet":
        owner=settings["owner_login"]
        sub=subject_key("tailscale-serve",origin,owner)
        return create_app(origin,Store(settings["db"]),None,Routes({sub:settings["owner_route"]}),private_owner=owner)
    if settings.get("mode","openai_oidc")!="openai_oidc":raise ValueError("Unknown managed identity mode")
    # This factory is disabled until an operator supplies the registered commercial OIDC client.
    identity=OpenAiIdentity(settings["openai_client_id"],origin+"/auth/openai/callback",settings.get("auth_method","none"),settings.get("client_secret"))
    identity.check_discovery()
    return create_app(origin,Store(settings["db"]),identity,Routes(settings["routes"]))
