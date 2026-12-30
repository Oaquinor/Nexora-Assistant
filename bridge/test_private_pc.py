"""Owner-only PC pilot contract. No actual tailnet, credentials, or provider traffic."""
import tempfile,unittest
from pathlib import Path
import httpx
from fastapi.testclient import TestClient
from managed.server import create_app,Routes
from managed.store import Store,token,challenge,subject_key

ORIGIN="https://nexora-fixture.private-test.ts.net"
OWNER="owner@example.invalid"
SUB=subject_key("tailscale-serve",ORIGIN,OWNER)
HEADER={"Tailscale-User-Login":OWNER}
ROUTE={"origin":"http://127.0.0.1:17881","token":"a"*43}

class PrivatePC(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory();self.called=[]
        self.store=Store(Path(self.tmp.name)/"state.sqlite")
        def relay(req):
            self.called.append(req.url.path)
            assert req.headers["authorization"]=="Bearer "+"a"*43
            assert "tailscale-user-login" not in req.headers
            return httpx.Response(200,json={"ok":True})
        self.app=create_app(ORIGIN,self.store,None,Routes({SUB:ROUTE}),httpx.Client(transport=httpx.MockTransport(relay)),private_owner=OWNER)
        self.owner=TestClient(self.app,base_url=ORIGIN,headers=HEADER,client=("127.0.0.1",12345))
        self.stranger=TestClient(self.app,base_url=ORIGIN,client=("127.0.0.1",12345))
        self.forged=TestClient(self.app,base_url=ORIGIN,headers=HEADER,client=("192.0.2.20",12345))
    def tearDown(self): self.tmp.cleanup()
    def test_automatic_owner_login_without_invitation_or_provider_token(self):
        secret=token();start=self.owner.post("/v1/auth/start",json={"device_challenge":challenge(secret)}).json()
        self.assertEqual(403,self.stranger.get(start["browser_url"]).status_code)
        self.assertEqual(403,self.forged.get(start["browser_url"]).status_code)
        self.assertEqual(200,self.owner.get(start["browser_url"]).status_code)
        self.assertEqual(400,self.owner.get(start["browser_url"]).status_code)
        payload={"transaction":start["transaction"],"device_verifier":secret}
        session=self.owner.post("/v1/auth/complete",json=payload).json()
        self.assertEqual("ready",session["status"])
        self.assertEqual({"status","token"},set(session))
        self.assertEqual(410,self.owner.post("/v1/auth/complete",json=payload).status_code)
        auth={"Authorization":"Bearer "+session["token"]}
        status=self.owner.get("/v1/session/status",headers=auth)
        self.assertEqual(200,status.status_code)
        self.assertEqual({"account_id","expires_in"},set(status.json()))
        self.assertEqual(403,self.stranger.get("/v1/session/status",headers=auth).status_code)
        self.assertEqual(403,self.forged.get("/v1/session/status",headers=auth).status_code)
        self.assertEqual(403,self.stranger.get("/v1/models",headers=auth).status_code)
        self.assertEqual(403,self.forged.get("/v1/models",headers=auth).status_code)
        self.assertEqual(403,self.owner.get("/v1/models",headers={**auth,"Tailscale-User-Login":"other@example.invalid"}).status_code)
        self.assertEqual(200,self.owner.get("/v1/models",headers=auth).status_code)
        self.assertEqual(200,self.owner.post("/v1/chat/completions",headers=auth,json={"model":"auto","messages":[{"role":"user","content":"Hola"}]}).status_code)
        self.assertEqual(200,self.owner.post("/v1/session/revoke",headers=auth).status_code)
        self.assertEqual(401,self.owner.get("/v1/models",headers=auth).status_code)
        self.assertEqual(["/v1/models","/v1/chat/completions"],self.called)
    def test_requires_private_host_and_exact_single_owner_route(self):
        for origin,routes in (("https://public.example",Routes({SUB:ROUTE})),(ORIGIN,Routes({})),(ORIGIN,Routes({SUB:ROUTE,"b"*64:{"origin":"http://127.0.0.1:17882","token":"b"*43}}))):
            with self.assertRaises(ValueError):create_app(origin,self.store,None,routes,private_owner=OWNER)
    def test_no_oidc_or_anonymous_ticket_when_private(self):
        self.assertEqual(404,self.owner.get("/auth/openai/callback").status_code)
        self.assertEqual(403,self.stranger.post("/v1/auth/start",json={"device_challenge":challenge(token())}).status_code)
        self.assertEqual([],self.called)
