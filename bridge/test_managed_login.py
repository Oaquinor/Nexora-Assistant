"""No real identity login, provider credentials or service activation.
Exercises HTTP login, one-time state, mobile proof, account partition and routing.
"""
import json, tempfile, unittest, time
from pathlib import Path
from urllib.parse import urlsplit, parse_qs
import httpx, jwt
from fastapi.testclient import TestClient
from cryptography.hazmat.primitives.asymmetric import rsa
from managed.store import Store,token,challenge,subject_key,TTL,SESSION_TTL
from managed.server import create_app,Routes
from managed.oidc import OpenAiIdentity,ISSUER,AUTH,TOKEN,JWKS

ORIGIN="https://nexora.example"
CLIENT="oaiapp_fixture"
A=subject_key(ISSUER,CLIENT,"account-a")
B=subject_key(ISSUER,CLIENT,"account-b")
C=subject_key(ISSUER,CLIENT,"not-provisioned")

class SyntheticIdentity:
    calls=[]
    def authorization_url(self,state,verifier,nonce):
        self.calls.append((state,verifier,nonce))
        return AUTH+"?state="+state
    def verify_code(self,code,verifier,nonce):
        if code not in ("a","b","c"):raise ValueError("denied")
        assert self.calls[-1][1:]==(verifier,nonce)
        return {"a":A,"b":B,"c":C}[code]

class ManagedLogin(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory();self.now=1000
        self.store=Store(Path(self.tmp.name)/"auth.sqlite",lambda:self.now)
        self.routes=Routes({A:{"origin":"http://127.0.0.1:17881","token":"a"*43},B:{"origin":"http://127.0.0.1:17882","token":"b"*43}})
        self.up=[]
        def handler(req):
            self.up.append((req.url.port,req.url.path,req.headers.get("authorization")))
            expect="Bearer "+("a"*43 if req.url.port==17881 else "b"*43)
            assert req.headers["authorization"]==expect
            return httpx.Response(200,json={"tenant":"a" if req.url.port==17881 else "b"})
        self.app=create_app(ORIGIN,self.store,SyntheticIdentity(),self.routes,httpx.Client(transport=httpx.MockTransport(handler)))
        self.a=TestClient(self.app,base_url=ORIGIN);self.b=TestClient(self.app,base_url=ORIGIN)
    def tearDown(self):self.tmp.cleanup()
    def begin(self,c):
        secret=token()
        data=c.post("/v1/auth/start",json={"device_challenge":challenge(secret)}).json()
        web=c.get(data["browser_url"],follow_redirects=False)
        self.assertEqual(303,web.status_code)
        state=parse_qs(urlsplit(web.headers["location"]).query)["state"][0]
        return data["transaction"],secret,state,data["browser_url"]
    def finish(self,c,state,code):
        return c.get("/auth/openai/callback",params={"state":state,"code":code})
    def poll(self,c,transaction,secret):
        return c.post("/v1/auth/complete",json={"transaction":transaction,"device_verifier":secret})
    def login(self,c,code):
        tx,secret,state,_=self.begin(c)
        self.assertEqual(200,self.finish(c,state,code).status_code)
        r=self.poll(c,tx,secret)
        self.assertEqual("ready",r.json()["status"])
        return r.json()["token"]
    def test_two_accounts_routed_internally_and_revoked(self):
        a=self.login(self.a,"a");b=self.login(self.b,"b")
        h=lambda t:{"Authorization":"Bearer "+t}
        self.assertEqual("a",self.a.get("/v1/models",headers=h(a)).json()["tenant"])
        self.assertEqual("b",self.b.post("/v1/plans/propose",headers=h(b),json={"model":"auto"}).json()["tenant"])
        self.assertEqual(401,self.a.get("/v1/models").status_code)
        self.assertEqual(404,self.a.get("/v1/models?origin=http://evil",headers=h(a)).status_code)
        self.assertEqual(404,self.a.post("/v1/tools/invoke",headers=h(a),json={}).status_code)
        self.assertEqual(200,self.a.post("/v1/session/revoke",headers=h(a)).status_code)
        self.assertEqual(401,self.a.get("/v1/models",headers=h(a)).status_code)
        self.assertEqual("b",self.b.get("/v1/models",headers=h(b)).json()["tenant"])
        self.assertEqual([(17881,"/v1/models","Bearer "+"a"*43),(17882,"/v1/plans/propose","Bearer "+"b"*43),(17882,"/v1/models","Bearer "+"b"*43)],self.up)
    def test_ticket_state_browser_cookie_device_proof_and_one_time_session(self):
        tx,secret,state,url=self.begin(self.a)
        self.assertEqual(400,self.a.get(url,follow_redirects=False).status_code)
        self.assertEqual(400,self.finish(self.b,state,"a").status_code)
        self.assertEqual("pending",self.poll(self.a,tx,secret).json()["status"])
        self.assertEqual(200,self.finish(self.a,state,"a").status_code)
        self.assertEqual(410,self.poll(self.b,tx,token()).status_code)
        self.assertEqual(400,self.finish(self.a,state,"a").status_code)
        self.assertEqual("ready",self.poll(self.a,tx,secret).json()["status"])
        self.assertEqual(410,self.poll(self.a,tx,secret).status_code)
    def test_unprovisioned_verified_account_no_token(self):
        tx,secret,state,_=self.begin(self.a)
        self.assertEqual(200,self.finish(self.a,state,"c").status_code)
        r=self.poll(self.a,tx,secret)
        self.assertEqual({"status":"pending_activation"},r.json())
        self.assertIn(C,[e["subject"] for e in self.store.enrollments()])
        self.assertEqual([],self.up)
    def test_expired_tx_and_session_and_denial(self):
        tx,secret,state,_=self.begin(self.a)
        self.now+=TTL+1
        self.assertEqual(400,self.finish(self.a,state,"a").status_code)
        self.assertEqual(410,self.poll(self.a,tx,secret).status_code)
        tx,secret,state,_=self.begin(self.a)
        self.assertEqual(400,self.finish(self.a,state,"invalid").status_code)
        self.assertEqual("denied",self.poll(self.a,tx,secret).json()["status"])
        session=self.login(self.a,"a")
        self.now+=SESSION_TTL+1
        self.assertEqual(401,self.a.get("/health",headers={"Authorization":"Bearer "+session}).status_code)
    def test_expiry_relogin_same_opaque_identity_and_revocation(self):
        def status(client,session):
            return client.get("/v1/session/status",headers={"Authorization":"Bearer "+session})
        old=self.login(self.a,"a");first=status(self.a,old)
        self.assertEqual(200,first.status_code)
        self.assertEqual({"account_id","expires_in"},set(first.json()))
        self.assertEqual(SESSION_TTL,first.json()["expires_in"])
        account=first.json()["account_id"]
        self.assertNotEqual(A,account);self.assertNotEqual(old,account)
        self.assertEqual(401,self.a.get("/v1/session/status").status_code)
        b=self.login(self.b,"b")
        self.assertNotEqual(account,status(self.b,b).json()["account_id"])
        self.now+=SESSION_TTL
        self.assertEqual(401,status(self.a,old).status_code)
        fresh=self.login(self.a,"a")
        self.assertNotEqual(old,fresh)
        self.assertEqual(account,status(self.a,fresh).json()["account_id"])
        self.assertEqual(401,status(self.a,old).status_code)
        self.assertEqual(200,self.a.post("/v1/session/revoke",headers={"Authorization":"Bearer "+fresh}).status_code)
        self.assertEqual(401,status(self.a,fresh).status_code)
        self.assertEqual([],self.up,"identity status must not consult model")
        self.assertEqual(account,status(self.a,self.login(self.a,"a")).json()["account_id"])
    def test_routes_prevent_shared_bridge_or_secret(self):
        for routes in ({A:{"origin":"https://example.com","token":"a"*43}}, {A:{"origin":"http://127.0.0.1:1","token":"a"*43},B:{"origin":"http://127.0.0.1:1","token":"b"*43}}, {A:{"origin":"http://127.0.0.1:1","token":"a"*43},B:{"origin":"http://127.0.0.1:2","token":"a"*43}}):
            with self.assertRaises(ValueError):Routes(routes)

class IdentityVerification(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.private=rsa.generate_private_key(public_exponent=65537,key_size=2048)
        cls.jwk=json.loads(jwt.algorithms.RSAAlgorithm.to_jwk(cls.private.public_key()))
        cls.jwk.update({"kid":"fixture","alg":"RS256","use":"sig"})
    def setUp(self):
        self.nonce=token();now=int(time.time())
        self.claims={"iss":ISSUER,"aud":CLIENT,"sub":"fixture-sub","iat":now,"exp":now+500,"nonce":self.nonce}
        self.identity=OpenAiIdentity(CLIENT,ORIGIN+"/auth/openai/callback")
        self.headers={"kid":"fixture"}
        def handler(req):
            if str(req.url)==TOKEN:
                signed=jwt.encode(self.claims,self.private,algorithm="RS256",headers=self.headers)
                return httpx.Response(200,json={"id_token":signed,"access_token":"synthetic-discarded"})
            if str(req.url)==JWKS:return httpx.Response(200,json={"keys":[self.jwk]})
            raise AssertionError("External or unregistered URI requested")
        self.identity.http.close()
        self.identity.http=httpx.Client(transport=httpx.MockTransport(handler),follow_redirects=False)
    def test_correct_identity_and_no_inference_scope(self):
        self.assertEqual(subject_key(ISSUER,CLIENT,"fixture-sub"),self.identity.verify_code("fixture-code","fixture-verifier",self.nonce))
        url=self.identity.authorization_url(token(),token(),self.nonce)
        fields=parse_qs(urlsplit(url).query)
        self.assertEqual(["openid profile email"],fields["scope"])
        self.assertEqual(["S256"],fields["code_challenge_method"])
    def test_reject_mismatched_nonce_issuer_audience_expiry_or_key_url(self):
        original=dict(self.claims)
        for key,value in (("nonce","incorrect"),("iss","https://example.com"),("aud","other"),("exp",1),("azp","wrong")):
            self.claims={**original,key:value}
            with self.assertRaises(Exception):self.identity.verify_code("fixture-code","fixture-verifier",self.nonce)
        self.claims=original;self.headers={"kid":"fixture","jku":"https://example.com"}
        with self.assertRaises(ValueError):self.identity.verify_code("fixture-code","fixture-verifier",self.nonce)
