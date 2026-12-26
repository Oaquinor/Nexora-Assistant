import tempfile
import os
import secrets
import threading
import unittest
from concurrent.futures import ThreadPoolExecutor
from session_store import SessionStore

class SessionTests(unittest.TestCase):
    def test_single_use_concurrent_and_revoke(self):
        with tempfile.TemporaryDirectory() as d:
            code=secrets.token_urlsafe(32)
            store=SessionStore(os.path.join(d,"sessions.sqlite"),code)
            with ThreadPoolExecutor(8) as pool:
                results=list(pool.map(store.redeem,[code]*8))
            tokens=[t for t in results if t]
            self.assertEqual(1,len(tokens))
            self.assertTrue(store.authorized(tokens[0]))
            self.assertFalse(store.authorized(code))
            self.assertNotEqual(tokens[0],code)
            store.revoke(tokens[0])
            self.assertFalse(store.authorized(tokens[0]))
            self.assertIsNone(SessionStore(store.path,code).redeem(code))
    def test_expiration_and_isolation(self):
        with tempfile.TemporaryDirectory() as d:
            t=[1000]
            code=secrets.token_urlsafe(32)
            a=SessionStore(os.path.join(d,"a.sqlite"),code,2,lambda:t[0])
            b=SessionStore(os.path.join(d,"b.sqlite"),clock=lambda:t[0])
            self.assertIsNone(b.redeem(code))
            token=a.redeem(code)
            self.assertTrue(a.authorized(token))
            self.assertFalse(b.authorized(token))
            t[0]+=86400*30
            self.assertFalse(a.authorized(token))
            expired=secrets.token_urlsafe(32)
            SessionStore(a.path,expired,1,lambda:t[0])
            t[0]+=1
            self.assertIsNone(a.redeem(expired))

    def test_managed_http_pair_chat_revoke(self):
        import json
        import urllib.request
        import urllib.error
        from http.server import ThreadingHTTPServer
        from test_bridge import FakeGateway
        from nexora_bridge import Config, create_server
        with tempfile.TemporaryDirectory() as d:
            code=secrets.token_urlsafe(32)
            store=SessionStore(os.path.join(d,"db.sqlite"),code)
            gw=ThreadingHTTPServer(("127.0.0.1",0),FakeGateway)
            bridge=create_server(Config("http://127.0.0.1:"+str(gw.server_port),"gateway-only","",sessions=store),("127.0.0.1",0))
            for server in (gw,bridge):threading.Thread(target=server.serve_forever,daemon=True).start()
            def req(path,body=None,token=None):
                headers={"Content-Type":"application/json"}
                if token:headers["Authorization"]="Bearer "+token
                req=urllib.request.Request("http://127.0.0.1:"+str(bridge.server_port)+path, None if body is None else json.dumps(body).encode(),headers)
                try:
                    with urllib.request.urlopen(req) as r:return r.status,json.load(r)
                except urllib.error.HTTPError as e:return e.code,json.load(e)
            try:
                status,response=req("/v1/session/redeem",{"code":code})
                self.assertEqual(200,status);token=response["token"]
                self.assertEqual(401,req("/v1/session/redeem",{"code":code})[0])
                self.assertEqual(200,req("/health",token=token)[0])
                self.assertEqual(401,req("/health",token=code)[0])
                self.assertEqual(200,req("/v1/chat/completions",{"model":"openclaw/default","messages":[{"role":"user","content":"test"}]},token)[0])
                self.assertEqual(200,req("/v1/session/revoke",{},token)[0])
                self.assertEqual(401,req("/health",token=token)[0])
            finally:
                for server in (bridge,gw):server.shutdown();server.server_close()
