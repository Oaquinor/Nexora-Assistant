import json
import threading
import unittest
import urllib.request
import urllib.error
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from nexora_bridge import Config, create_server, normalize

MOBILE = "m"*40
GATEWAY = "synthetic-gateway-token"
class FakeGateway(BaseHTTPRequestHandler):
    seen = []
    def log_message(self,*_): pass
    def do_POST(self):
        body=json.loads(self.rfile.read(int(self.headers["Content-Length"])))
        self.seen.append((self.path,self.headers.get("Authorization"),body))
        data=json.dumps({"choices":[{"message":{"content":"respuesta de prueba"}}]}).encode()
        self.send_response(200)
        self.send_header("Content-Length",str(len(data)))
        self.end_headers()
        self.wfile.write(data)

class BridgeTest(unittest.TestCase):
    def setUp(self):
        self.gw=ThreadingHTTPServer(("127.0.0.1",0),FakeGateway)
        self.bridge=create_server(Config("http://127.0.0.1:"+str(self.gw.server_port),GATEWAY,MOBILE),("127.0.0.1",0))
        for s in (self.gw,self.bridge):threading.Thread(target=s.serve_forever,daemon=True).start()
        FakeGateway.seen.clear()
    def tearDown(self):
        for s in (self.bridge,self.gw):s.shutdown();s.server_close()
    def request(self,payload,token=MOBILE):
        req=urllib.request.Request("http://127.0.0.1:"+str(self.bridge.server_port)+"/v1/chat/completions",json.dumps(payload).encode(),{"Authorization":"Bearer "+token,"Content-Type":"application/json"})
        try:
            with urllib.request.urlopen(req) as r:return r.status,json.load(r)
        except urllib.error.HTTPError as e:return e.code,json.load(e)
    def valid(self):return {"model":"openclaw/default","messages":[{"role":"user","content":"Hola"}],"stream":False}
    def test_real_http_mock(self):
        code,body=self.request(self.valid())
        self.assertEqual(200,code);self.assertEqual("respuesta de prueba",body["choices"][0]["message"]["content"])
        self.assertEqual(("/v1/chat/completions","Bearer "+GATEWAY,self.valid()),FakeGateway.seen[0])
    def test_invalid_token(self):
        self.assertEqual(401,self.request(self.valid(),"wrong")[0]);self.assertFalse(FakeGateway.seen)
    def test_no_model_override_or_system_role(self):
        p=self.valid();p["model"]="openclaw/admin";self.assertEqual(400,self.request(p)[0])
        p=self.valid();p["messages"][0]["role"]="system";self.assertEqual(400,self.request(p)[0]);self.assertFalse(FakeGateway.seen)
    def test_no_extra_tools(self):
        p=self.valid();p["tools"]=[];self.assertEqual(400,self.request(p)[0]);self.assertFalse(FakeGateway.seen)
    def test_no_cleartext_remote(self):
        with self.assertRaises(ValueError):Config("http://example.com",GATEWAY,MOBILE)
    def test_separate_tokens(self):
        with self.assertRaises(ValueError):Config("http://localhost",MOBILE,MOBILE)

if __name__=="__main__":unittest.main()
