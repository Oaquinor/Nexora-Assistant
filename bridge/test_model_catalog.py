import json,threading,unittest,urllib.request,urllib.error
from http.server import ThreadingHTTPServer
from nexora_bridge import Config,create_server
from test_bridge import FakeGateway,GATEWAY,MOBILE
from model_catalog import Catalog

ENTRIES=[{"id":"openclaw/default","label":"Principal","tier":"standard"},
         {"id":"openclaw/fast","label":"Rápido QA","tier":"fast"},
         {"id":"openclaw/deep","label":"Avanzado QA","tier":"advanced"}]
class ModelTest(unittest.TestCase):
    def setUp(self):
        self.gw=ThreadingHTTPServer(("127.0.0.1",0),FakeGateway)
        self.bridge=create_server(Config("http://127.0.0.1:"+str(self.gw.server_port),GATEWAY,MOBILE,catalog=ENTRIES),("127.0.0.1",0))
        for s in (self.gw,self.bridge):threading.Thread(target=s.serve_forever,daemon=True).start()
        FakeGateway.seen.clear()
    def tearDown(self):
        for s in (self.bridge,self.gw):s.shutdown();s.server_close()
    def request(self,path,payload=None,token=MOBILE):
        req=urllib.request.Request("http://127.0.0.1:"+str(self.bridge.server_port)+path,
            data=json.dumps(payload).encode() if payload is not None else None,
            headers={"Authorization":"Bearer "+token,"Content-Type":"application/json"})
        try:
            with urllib.request.urlopen(req) as r:return r.status,json.load(r)
        except urllib.error.HTTPError as e:return e.code,json.load(e)
    def chat(self,model,text):
        return self.request("/v1/chat/completions",{"model":model,"messages":[{"role":"user","content":text}],"stream":False})
    def test_catalog_authenticated(self):
        self.assertEqual(401,self.request("/v1/models",token="bad")[0])
        code,body=self.request("/v1/models");self.assertEqual(200,code);self.assertEqual(ENTRIES,body["models"])
    def test_manual_respected_and_auto_routes(self):
        for req,txt,expected in [("openclaw/deep","Hola","openclaw/deep"),("auto","Hola","openclaw/fast"),("auto","Analiza la arquitectura","openclaw/deep")]:
            code,res=self.chat(req,txt);self.assertEqual(200,code);self.assertEqual(expected,res["selected"]["id"])
            self.assertEqual(expected,FakeGateway.seen[-1][2]["model"])
    def test_unknown_rejected_and_no_fallback(self):
        self.assertEqual(400,self.chat("openclaw/admin","Hola")[0]);self.assertFalse(FakeGateway.seen)
        self.assertEqual("openclaw/default",Catalog("openclaw/default").route("auto",[{"content":"Analiza"}])["id"])
    def test_bad_catalog(self):
        with self.assertRaises(ValueError):Catalog("openclaw/default",ENTRIES+[ENTRIES[0]])
        with self.assertRaises(ValueError):Catalog("openclaw/default",[ENTRIES[1]])
if __name__=="__main__":unittest.main()
