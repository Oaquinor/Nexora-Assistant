"""Personal Nexora-to-OpenClaw adapter. No provider credentials go to Android."""
import hmac
import json
import os
import re
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
from collections import deque
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from session_store import SessionStore
from model_catalog import Catalog
from reply_drafts import MAX_REPLY_REQUEST, normalize_draft_request, gateway_draft_request, parse_draft_response

MAX_REQUEST = 256 * 1024
MAX_RESPONSE = 512 * 1024
MAX_MESSAGES = 24
MODEL_PATTERN = re.compile(r"openclaw(?:/[A-Za-z0-9_.-]{1,64})?\Z")

class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None

class Config:
    def __init__(self, gateway, gateway_token, mobile_token, model="openclaw/default", sessions=None, catalog=None, reply_agents=None, plan_agents=None):
        u = urllib.parse.urlsplit(gateway)
        if u.scheme not in ("http", "https") or not u.hostname or u.username or u.password or u.query or u.fragment or u.path not in ("", "/"):
            raise ValueError("Invalid OpenClaw gateway origin")
        if u.scheme == "http" and u.hostname not in ("localhost", "127.0.0.1", "::1"):
            raise ValueError("Plain HTTP only for loopback OpenClaw gateway")
        if not gateway_token or (not sessions and len(mobile_token) < 32) or (mobile_token and (len(mobile_token)<32 or hmac.compare_digest(gateway_token, mobile_token))):
            raise ValueError("Set separate gateway and strong mobile tokens")
        if not MODEL_PATTERN.fullmatch(model):
            raise ValueError("Use an approved OpenClaw agent id")
        self.gateway = gateway.rstrip("/")
        self.gateway_token = gateway_token
        self.mobile_token = mobile_token
        self.model = model
        self.sessions = sessions
        self.catalog = Catalog(model,catalog)
        # Off by default. Only agents explicitly verified text-only in a
        # dedicated isolated gateway may receive selected notification text.
        self.reply_catalog = None
        if reply_agents is not None:
            if (not isinstance(reply_agents,list) or not 1 <= len(reply_agents) <= 12
                or any(not isinstance(a,str) or a not in self.catalog.entries for a in reply_agents)
                or len(set(reply_agents)) != len(reply_agents)):
                raise ValueError("Configure only approved text-only reply agents")
            default = model if model in reply_agents else reply_agents[0]
            self.reply_catalog = Catalog(default,[self.catalog.entries[a] for a in reply_agents])
        self.plan_catalog = None
        if plan_agents is not None:
            if (not isinstance(plan_agents,list) or not 1 <= len(plan_agents) <= 12
                or any(not isinstance(a,str) or a not in self.catalog.entries for a in plan_agents)
                or len(set(plan_agents)) != len(plan_agents)):
                    raise ValueError("Configure only approved text-only planning agents")
            default = model if model in plan_agents else plan_agents[0]
            self.plan_catalog = Catalog(default,[self.catalog.entries[a] for a in plan_agents])


def normalize(payload, model):
    if not isinstance(payload, dict) or payload.get("stream", False) is not False:
        raise ValueError("Only non-streaming chat supported")
    if set(payload) - {"model", "messages", "stream"}:
        raise ValueError("Unsupported request fields")
    if payload.get("model") != model:
        raise ValueError("Requested agent is not authorized by this bridge")
    messages = payload.get("messages")
    if not isinstance(messages, list) or not 1 <= len(messages) <= MAX_MESSAGES:
        raise ValueError("Invalid message count")
    clean = []
    for message in messages:
        if not isinstance(message, dict) or set(message) != {"role", "content"}:
            raise ValueError("Only role/content messages allowed")
        role, content = message["role"], message["content"]
        if role not in ("user", "assistant") or not isinstance(content, str) or not 1 <= len(content) <= 8000:
            raise ValueError("Invalid message")
        clean.append({"role": role, "content": content})
    if clean[-1]["role"] != "user":
        raise ValueError("The last message must be a user request")
    return {"model": model, "messages": clean, "stream": False}

class RateLimit:
    def __init__(self, limit=15, window=60):
        self.limit, self.window = limit, window
        self.lock, self.timestamps = threading.Lock(), deque()
    def take(self):
        with self.lock:
            now = time.monotonic()
            while self.timestamps and now - self.timestamps[0] >= self.window:
                self.timestamps.popleft()
            if len(self.timestamps) >= self.limit:
                return False
            self.timestamps.append(now)
            return True

def create_server(config, address=("127.0.0.1", 8788)):
    opener = urllib.request.build_opener(NoRedirect())
    limiter = RateLimit()
    pairing_limiter = RateLimit(8,60)
    active = threading.BoundedSemaphore(3)
    class Handler(BaseHTTPRequestHandler):
        server_version = "NexoraBridge/0.1"
        def log_message(self, *_):
            # Do not log prompts, tokens, headers or user data.
            pass
        def send_json(self, status, payload):
            body = json.dumps(payload, ensure_ascii=False).encode()
            self.send_response(status)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Cache-Control", "no-store")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)
        def authorized(self):
            supplied = self.headers.get("Authorization", "")
            if not supplied.startswith("Bearer "):
                return False
            token = supplied[7:]
            if not token.isascii():
                return False
            return bool((config.mobile_token and hmac.compare_digest(token, config.mobile_token))
                        or (config.sessions and config.sessions.authorized(token)))
        def do_GET(self):
            if self.path not in ("/health","/v1/models"):
                self.send_json(404, {"error":"not found"})
            elif not self.authorized():
                self.send_json(401, {"error":"unauthorized"})
            elif self.path=="/v1/models":
                self.send_json(200,config.catalog.public())
            else:
                self.send_json(200, {"service":"nexora-bridge", "agent":config.model, "ready":True})
        def read_payload(self, maximum):
            length=int(self.headers.get("Content-Length","0"))
            if not 1 <= length <= maximum:
                raise ValueError("request size")
            return json.loads(self.rfile.read(length))
        def do_POST(self):
            if self.path == "/v1/session/redeem":
                if not config.sessions:
                    return self.send_json(404,{"error":"not found"})
                if not pairing_limiter.take():
                    return self.send_json(429,{"error":"rate limited"})
                try:
                    payload=self.read_payload(1024)
                    if not isinstance(payload,dict) or set(payload)!={"code"}:
                        raise ValueError()
                    token=config.sessions.redeem(payload["code"])
                except (ValueError,UnicodeError):
                    return self.send_json(400,{"error":"invalid invitation"})
                if not token:
                    return self.send_json(401,{"error":"invalid or expired invitation"})
                return self.send_json(200,{"token":token,"agent":config.model})
            if self.path == "/v1/session/revoke":
                if not config.sessions or not self.authorized():
                    return self.send_json(401,{"error":"unauthorized"})
                token=self.headers.get("Authorization","")[7:]
                if not config.sessions.authorized(token):
                    return self.send_json(403,{"error":"not a managed session"})
                config.sessions.revoke(token)
                return self.send_json(200,{"revoked":True})
            if self.path not in ("/v1/chat/completions", "/v1/replies/draft", "/v1/plans/propose"):
                return self.send_json(404, {"error":"not found"})
            if not self.authorized():
                return self.send_json(401, {"error":"unauthorized"})
            draft = self.path == "/v1/replies/draft"
            planning = self.path == "/v1/plans/propose"
            if planning and config.plan_catalog is None:
                return self.send_json(403, {"error":"delegation planning not enabled"})
            if draft and config.reply_catalog is None:
                return self.send_json(403, {"error":"reply drafting not enabled"})
            if not limiter.take():
                return self.send_json(429, {"error":"rate limited"})
            if not active.acquire(blocking=False):
                return self.send_json(429, {"error":"bridge busy"})
            try:
                try:
                    length = int(self.headers.get("Content-Length", "0"))
                    if not 1 <= length <= (MAX_REPLY_REQUEST if draft else MAX_REQUEST):
                        return self.send_json(413, {"error":"request size"})
                    raw=json.loads(self.rfile.read(length))
                    if not isinstance(raw,dict) or not isinstance(raw.get("model"),str):
                        raise ValueError("invalid model")
                    # Validate contents before evaluating routing; never trust client-specified endpoints/tools.
                    if draft:
                        clean = normalize_draft_request(raw)
                        try:
                            selected = config.reply_catalog.route(clean["model"], [
                                {"role": "user", "content": clean["message"] + "\n" + clean["context"]}
                            ])
                        except ValueError:
                            return self.send_json(403, {"error":"agent not enabled for reply drafting"})
                        payload = gateway_draft_request(clean, selected)
                    elif planning:
                        payload=normalize(raw,raw["model"])
                        if len(payload["messages"]) != 1 or payload["messages"][0]["role"] != "user":
                            raise ValueError("planning takes one explicit request")
                        try:
                            request_data=json.loads(payload["messages"][0]["content"].rsplit("\n",1)[-1])
                            if (not isinstance(request_data,dict) or set(request_data)!={"protocol","local_time","time_zone","request"}
                                or request_data["protocol"]!="NEXORA_PLAN_V1"
                                or not isinstance(request_data["request"],str) or not 1<=len(request_data["request"].strip())<=4000):
                                raise ValueError("invalid explicit request")
                            selected=config.plan_catalog.route(raw["model"],[{"role":"user","content":request_data["request"]}])
                        except ValueError:
                            return self.send_json(403, {"error":"agent not enabled for delegation planning"})
                        payload["model"]=selected["id"]
                        payload["tool_choice"]="none"
                        payload["max_completion_tokens"]=1500
                        payload["messages"].insert(0,{"role":"system","content":"Text-only planner. Never execute or call tools. Return the requested bounded JSON proposal for user review, without side effects."})
                    else:
                        payload=normalize(raw,raw["model"])
                        selected=config.catalog.route(raw["model"],payload["messages"])
                        payload["model"]=selected["id"]
                except (ValueError, UnicodeError):
                    return self.send_json(400, {"error":"invalid or unauthorized chat request"})
                req = urllib.request.Request(config.gateway + "/v1/chat/completions",
                    data=json.dumps(payload).encode(), method="POST",
                    headers={"Authorization":"Bearer "+config.gateway_token,
                             "Content-Type":"application/json", "Accept":"application/json"})
                try:
                    with opener.open(req, timeout=85) as res:
                        raw = res.read(MAX_RESPONSE+1)
                        if len(raw)>MAX_RESPONSE:
                            return self.send_json(502, {"error":"upstream response too large"})
                        upstream = json.loads(raw)
                        if draft:
                            result = parse_draft_response(upstream)
                            result["selected"] = selected
                            return self.send_json(200, result)
                        if planning:
                            choices=upstream["choices"]
                            if not isinstance(choices,list) or len(choices)!=1:
                                raise ValueError("invalid plan choices")
                            choice=choices[0]
                            message=choice["message"]
                            if message.get("tool_calls") or message.get("function_call") or choice.get("finish_reason") not in (None,"stop"):
                                raise ValueError("plan attempted tools or incomplete")
                            content=message["content"]
                            if not isinstance(content,str) or len(content)>8192:
                                raise ValueError("invalid plan size")
                            obj=json.loads(content)
                            if not isinstance(obj,dict) or obj.get("kind") not in ("tasks","android","question","calendar_event"):
                                raise ValueError("invalid plan")
                        content = upstream["choices"][0]["message"]["content"]
                        if not isinstance(content, str) or not content.strip():
                            raise ValueError("empty response")
                        return self.send_json(200, {"choices":[{"message":{"role":"assistant","content":content}}],"selected":selected})
                except urllib.error.HTTPError as ex:
                    return self.send_json(429 if ex.code==429 else 502, {"error":"OpenClaw rejected the request"})
                except (OSError, ValueError, KeyError, TypeError, IndexError):
                    return self.send_json(502, {"error":"OpenClaw unavailable or invalid response"})
            finally:
                active.release()
    return ThreadingHTTPServer(address, Handler)

if __name__ == "__main__":
    sessions = None
    if os.environ.get("NEXORA_SESSION_DB"):
        sessions=SessionStore(os.environ["NEXORA_SESSION_DB"],os.environ.get("NEXORA_INVITE_CODE"),
                              int(os.environ.get("NEXORA_INVITE_TTL","600")))
    cfg = Config(os.environ.get("OPENCLAW_ORIGIN", "http://127.0.0.1:18789"), os.environ["OPENCLAW_GATEWAY_TOKEN"],
                 os.environ.get("NEXORA_MOBILE_TOKEN",""), os.environ.get("NEXORA_AGENT", "openclaw/default"), sessions,
                 json.loads(os.environ["NEXORA_MODEL_CATALOG"]) if os.environ.get("NEXORA_MODEL_CATALOG") else None,
                 json.loads(os.environ["NEXORA_REPLY_AGENTS"]) if os.environ.get("NEXORA_REPLY_AGENTS") else None,
                 json.loads(os.environ["NEXORA_PLAN_AGENTS"]) if os.environ.get("NEXORA_PLAN_AGENTS") else None)
    port = int(os.environ.get("NEXORA_PORT", "8788"))
    print(f"Nexora Bridge listening on loopback:{port}; agent {cfg.model}. Put it behind trusted HTTPS.")
    create_server(cfg, ("127.0.0.1", port)).serve_forever()
