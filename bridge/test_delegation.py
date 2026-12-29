"""Local HTTP fixture tests: not a real provider or real OpenClaw account."""
import json, threading, unittest, urllib.request, urllib.error
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from nexora_bridge import Config, create_server
from test_reply_drafts import MOBILE, GATEWAY, CATALOG, REPLY_AGENTS

class Fixture(BaseHTTPRequestHandler):
    seen=[]
    override=None
    def log_message(self,*_):pass
    def do_POST(self):
        body=json.loads(self.rfile.read(int(self.headers["Content-Length"])))
        self.seen.append(body)
        assert self.path=="/v1/chat/completions"
        assert self.headers["Authorization"]=="Bearer "+GATEWAY
        assert body["tool_choice"]=="none"
        assert body["stream"] is False
        assert set(body)=={"model","messages","stream","tool_choice","max_completion_tokens"}
        assert [m["role"] for m in body["messages"]]==["system","user"]
        result=self.override or {"choices":[{"finish_reason":"stop","message":{"content":json.dumps({"kind":"tasks","items":[{"title":"Revisar agenda","at":None}]})}}]}
        raw=json.dumps(result).encode()
        self.send_response(200);self.send_header("Content-Length",str(len(raw)));self.end_headers();self.wfile.write(raw)

class DelegationTest(unittest.TestCase):
    def setUp(self):
        Fixture.seen.clear();Fixture.override=None
        self.gw=ThreadingHTTPServer(("127.0.0.1",0),Fixture)
        threading.Thread(target=self.gw.serve_forever,daemon=True).start()
        self.start(REPLY_AGENTS)
    def start(self,agents):
        cfg=Config("http://127.0.0.1:"+str(self.gw.server_port),GATEWAY,MOBILE,catalog=CATALOG,plan_agents=agents)
        self.bridge=create_server(cfg,("127.0.0.1",0))
        threading.Thread(target=self.bridge.serve_forever,daemon=True).start()
    def tearDown(self):
        for server in (self.bridge,self.gw):server.shutdown();server.server_close()
    def request(self,payload=None,token=MOBILE,model="auto"):
        data={"protocol":"NEXORA_PLAN_V1","local_time":"2026-12-29T10:00:00-04:00","time_zone":"America/Santo_Domingo","request":"Organiza mi agenda"}
        if payload is None:payload={"model":model,"messages":[{"role":"user","content":"x"*2000+"\n"+json.dumps(data)}],"stream":False}
        req=urllib.request.Request("http://127.0.0.1:"+str(self.bridge.server_port)+"/v1/plans/propose",data=json.dumps(payload).encode(),headers={"Authorization":"Bearer "+token})
        try:
            with urllib.request.urlopen(req,timeout=5) as r:return r.status,json.load(r)
        except urllib.error.HTTPError as e:return e.code,json.load(e)
    def test_routes_actual_short_request_to_fast_text_only(self):
        status,response=self.request()
        self.assertEqual(200,status)
        self.assertEqual("openclaw/reply-fast",response["selected"]["id"])
        self.assertEqual("tasks",json.loads(response["choices"][0]["message"]["content"])["kind"])
        self.assertEqual(1,len(Fixture.seen))
    def test_rejects_unauthorized_and_multiple_contexts(self):
        self.assertEqual(401,self.request(token="wrong")[0])
        self.assertEqual(403,self.request(model="openclaw/default")[0])
        self.assertEqual(400,self.request({"model":"auto","messages":[{"role":"user","content":"a"},{"role":"user","content":"b"}],"stream":False})[0])
        self.assertEqual([],Fixture.seen)
    def test_denies_disabled_by_default(self):
        self.bridge.shutdown();self.bridge.server_close();self.start(None)
        self.assertEqual(403,self.request()[0])
        self.assertEqual([],Fixture.seen)
    def test_rejects_tool_calls_and_truncated_response(self):
        for reason,extra in (("tool_calls",{"tool_calls":[{"id":"bad"}]}),("length",{})):
            Fixture.override={"choices":[{"finish_reason":reason,"message":{"content":'{"kind":"question","question":"Hora?"}',**extra}}]}
            self.assertEqual(502,self.request()[0])
    def test_rejects_malformed_output(self):
        Fixture.override={"choices":[{"finish_reason":"stop","message":{"content":"not JSON"}}]}
        self.assertEqual(502,self.request()[0])
