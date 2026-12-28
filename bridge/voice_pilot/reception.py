"""Optional single-owner telephone reception pilot.

This module is not part of the mobile bridge. Only the operator can arm
a limited busy session. Twilio is optional and never contacted by this server.
"""
from dataclasses import dataclass
from collections import OrderedDict
import hmac
import json
import re
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlsplit
from xml.etree.ElementTree import Element, SubElement, tostring

CALL_SID = re.compile(r"CA[0-9a-fA-F]{32}\Z")
ACCOUNT_SID = re.compile(r"AC[0-9a-fA-F]{32}\Z")
PHONE = re.compile(r"\+[1-9][0-9]{7,14}\Z")
OWNER = re.compile(r"[\w .'-]{1,50}\Z")
MAX_CALLS = 30
MAX_NOTES = 20
MAX_AGE = 24 * 3600

@dataclass
class Call:
    expires: float
    stage: str = "consent"

class Reception:
    def __init__(self, name, origin, account_sid, number, clock=time.time):
        parsed = urlsplit(origin)
        if (parsed.scheme != "https" or not parsed.hostname or parsed.username
            or parsed.password or parsed.path not in ("","/") or parsed.query or parsed.fragment):
            raise ValueError("A fixed HTTPS origin is required")
        if not OWNER.fullmatch(name) or not ACCOUNT_SID.fullmatch(account_sid) or not PHONE.fullmatch(number):
            raise ValueError("Invalid dedicated pilot configuration")
        self.name, self.origin = name, origin.rstrip("/")
        self.account_sid, self.number = account_sid, number
        self.clock, self.lock = clock, threading.RLock()
        self.until = 0
        self.calls = OrderedDict()
        self.notes = OrderedDict()
        self.seen = OrderedDict()

    def prune(self, now):
        self.calls = OrderedDict((sid,c) for sid,c in self.calls.items() if c.expires>now)
        self.notes = OrderedDict((sid,n) for sid,n in self.notes.items() if n["at"]+MAX_AGE>now)
        self.seen = OrderedDict((sid,at) for sid,at in self.seen.items() if at+MAX_AGE>now)

    def arm(self, minutes):
        if type(minutes) is not int or minutes not in (15,30,60,120):
            raise ValueError("Choose a bounded meeting duration")
        with self.lock:
            now = self.clock()
            self.prune(now)
            self.until = now + minutes * 60
            self.calls.clear()
            return {"active_until":self.until}

    def stop(self):
        with self.lock:
            self.until=0
            self.calls.clear()
            return {"active_until":0}

    def list_notes(self):
        with self.lock:
            now=self.clock()
            self.prune(now)
            return {"active_until": self.until if self.until>now else 0,
                    "notes":list(self.notes.values())}

    def clear_notes(self):
        with self.lock:
            self.notes.clear()
            return {"cleared":True}

    def handle(self,path,params):
        with self.lock:
            now = self.clock()
            self.prune(now)
            sid = params.get("CallSid","")
            if (params.get("AccountSid") != self.account_sid or params.get("To") != self.number
                or not CALL_SID.fullmatch(sid)):
                return 403,None
            response = Element("Response")
            def say(parent,text):
                SubElement(parent,"Say",language="es-US").text=text
            def finish(text):
                say(response,text)
                SubElement(response,"Hangup")
                return 200,tostring(response,encoding="utf-8",xml_declaration=True)
            if now>=self.until:
                return finish("En este momento el asistente está desactivado. Gracias.")
            call=self.calls.get(sid)
            if path=="/voice/incoming":
                if sid in self.seen or len(self.seen)>=MAX_CALLS or len(self.calls)>=MAX_CALLS:
                    return finish("No puedo atender esta llamada ahora. Gracias.")
                self.seen[sid] = now
                self.calls[sid] = Call(min(self.until, now+180))
                say(response,f"Hola. Soy Nexora, el asistente virtual de {self.name}. En este momento está ocupado. Si desea dejarle un mensaje, su voz será transcrita por el servicio de telefonía y el texto será compartido con {self.name}. No indique datos sensibles.")
                gather=SubElement(response,"Gather",input="dtmf",action=self.origin+"/voice/consent",method="POST",numDigits="1",timeout="7",actionOnEmptyResult="true")
                say(gather,"Presione uno para aceptar o dos para terminar.")
                return 200,tostring(response,encoding="utf-8",xml_declaration=True)
            if call is None:
                return finish("La sesión de recepción ya terminó.")
            if path=="/voice/consent" and call.stage=="consent":
                if params.get("Digits")!="1":
                    call.stage="ended"
                    return finish("Entendido. Gracias por llamar.")
                call.stage="message"
                gather=SubElement(response,"Gather",input="speech",action=self.origin+"/voice/note",method="POST",timeout="7",speechTimeout="auto",language="es-US",actionOnEmptyResult="true")
                say(gather,"Cuénteme brevemente su nombre, el motivo de la llamada y si necesita un retorno urgente. No indique contraseñas, códigos ni información financiera.")
                return 200,tostring(response,encoding="utf-8",xml_declaration=True)
            if path=="/voice/note" and call.stage=="message":
                call.stage="ended"
                note=" ".join(params.get("SpeechResult","").split())
                if not note:
                    return finish("No recibí un mensaje. Gracias por llamar.")
                # No model, no tool execution, no call transcription before consent,
                # no caller phone retention and no persistent transcript.
                if len(note)>1000:
                    return finish("El mensaje es demasiado largo. No se guardó.")
                if len(self.notes)>=MAX_NOTES:
                    return finish("El buzón está lleno. No se guardó el mensaje.")
                self.notes[sid]={"at":now,"text":note,"source":"mensaje de voz transcrito, no verificado"}
                return finish("Gracias. Su mensaje quedó anotado para revisión. No puedo prometer una hora de respuesta.")
            return finish("La solicitud ya fue procesada. Gracias.")

def create_server(reception, provider_token, operator_token, address=("127.0.0.1",0)):
    from twilio.request_validator import RequestValidator
    if (len(provider_token)<16 or len(operator_token)<32 or not operator_token.isascii()
        or hmac.compare_digest(provider_token,operator_token)):
        raise ValueError("Independent provider and operator credentials required")
    validator=RequestValidator(provider_token)
    class Handler(BaseHTTPRequestHandler):
        def setup(self):
            super().setup()
            self.connection.settimeout(10)
        def log_message(self,*_): pass
        def send_body(self,code,body,mime):
            self.send_response(code)
            self.send_header("Content-Type",mime)
            self.send_header("Cache-Control","no-store")
            self.send_header("Content-Length",str(len(body)))
            self.end_headers()
            self.wfile.write(body)
        def send_json(self,code,obj):
            self.send_body(code,json.dumps(obj,ensure_ascii=False).encode(),"application/json; charset=utf-8")
        def is_operator(self):
            token=self.headers.get("Authorization","")
            return token.isascii() and hmac.compare_digest(token,"Bearer "+operator_token)
        def read_body(self):
            size=int(self.headers.get("Content-Length","0"))
            if not 0<=size<=16_384:
                raise ValueError("request size")
            return self.rfile.read(size)
        def do_GET(self):
            if self.path!="/operator/notes":
                return self.send_json(404,{"error":"not found"})
            if not self.is_operator():
                return self.send_json(401,{"error":"unauthorized"})
            self.send_json(200,reception.list_notes())
        def do_POST(self):
            if self.path in ("/operator/arm","/operator/stop","/operator/clear"):
                if not self.is_operator():
                    return self.send_json(401,{"error":"unauthorized"})
                try:
                    data=json.loads(self.read_body() or b"{}")
                    if not isinstance(data,dict):
                        raise ValueError()
                    if self.path=="/operator/arm" and set(data)=={"minutes"}:
                        return self.send_json(200,reception.arm(data["minutes"]))
                    if data:
                        raise ValueError()
                    if self.path=="/operator/stop": return self.send_json(200,reception.stop())
                    if self.path=="/operator/clear": return self.send_json(200,reception.clear_notes())
                    raise ValueError()
                except (ValueError,UnicodeError):
                    return self.send_json(400,{"error":"invalid request"})
            if self.path not in ("/voice/incoming","/voice/consent","/voice/note"):
                return self.send_json(404,{"error":"not found"})
            if self.headers.get_content_type()!="application/x-www-form-urlencoded":
                return self.send_json(415,{"error":"invalid content type"})
            try:
                form=parse_qs(self.read_body().decode("utf-8"),keep_blank_values=True,max_num_fields=100)
                if any(len(v)!=1 for v in form.values()):
                    raise ValueError()
                params={k:v[0] for k,v in form.items()}
                signature=self.headers.get("X-Twilio-Signature","")
                if not validator.validate(reception.origin+self.path,params,signature):
                    return self.send_json(403,{"error":"invalid provider signature"})
                code,xml=reception.handle(self.path,params)
                if xml is None: return self.send_json(code,{"error":"unauthorized call"})
                return self.send_body(code,xml,"application/xml; charset=utf-8")
            except (ValueError,UnicodeError):
                return self.send_json(400,{"error":"invalid request"})
    return ThreadingHTTPServer(address,Handler)
