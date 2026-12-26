import json,threading,unittest,tempfile,os
from pathlib import Path
from http.server import BaseHTTPRequestHandler,ThreadingHTTPServer
from pilot_preflight import run,check_state_dir,PreflightError
from model_catalog import Catalog

TOKEN="synthetic-qa-"+("x"*32)
class Fixture(BaseHTTPRequestHandler):
    post_count=0
    anonymous=False
    def log_message(self,*_):pass
    def json(self,status,payload):
        raw=json.dumps(payload).encode();self.send_response(status);self.send_header("Content-Length",str(len(raw)));self.end_headers();self.wfile.write(raw)
    def do_GET(self):
        if self.headers.get("Authorization")!="Bearer "+TOKEN and not self.anonymous:return self.json(401,{"error":"unauthorized"})
        return self.json(200,{"data":[{"id":"openclaw/default"},{"id":"openclaw/fast"}]})
    def do_POST(self):
        Fixture.post_count+=1
        body=json.loads(self.rfile.read(int(self.headers["Content-Length"])))
        marker=body["messages"][0]["content"].split(": ")[-1]
        return self.json(200,{"choices":[{"message":{"content":marker}}]})
class PilotTest(unittest.TestCase):
    def setUp(self):
        Fixture.post_count=0;Fixture.anonymous=False
        self.server=ThreadingHTTPServer(("127.0.0.1",0),Fixture)
        self.origin="http://127.0.0.1:"+str(self.server.server_port)
        threading.Thread(target=self.server.serve_forever,daemon=True).start()
    def tearDown(self):self.server.shutdown();self.server.server_close()
    def test_readonly_and_explicit_probe(self):
        catalog=Catalog("openclaw/default")
        self.assertEqual("not requested",run(self.origin,TOKEN,catalog)["provider_probe"])
        self.assertEqual(0,Fixture.post_count)
        self.assertEqual(1,run(self.origin,TOKEN,catalog,probe=True)["agents_returning_probe"])
        self.assertEqual(1,Fixture.post_count)
    def test_reject_missing_agent(self):
        with self.assertRaises(PreflightError):run(self.origin,TOKEN,Catalog("openclaw/not-configured"))
        self.assertEqual(0,Fixture.post_count)
    def test_reject_unauthenticated_gateway(self):
        Fixture.anonymous=True
        with self.assertRaises(PreflightError):run(self.origin,TOKEN,Catalog("openclaw/default"))
    def test_reject_wrong_token_and_remote_origin(self):
        for origin,token in [(self.origin,"wrong"*10),("https://example.com:443",TOKEN)]:
            with self.assertRaises(PreflightError):run(origin,token,Catalog("openclaw/default"))
    @unittest.skipUnless(os.name=="posix","POSIX private state")
    def test_private_state_dir(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"sessions.sqlite";check_state_dir(str(p));os.chmod(d,0o755)
            with self.assertRaises(PreflightError):check_state_dir(str(p))
if __name__=="__main__":unittest.main()
