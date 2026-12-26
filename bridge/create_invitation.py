"""Operator only. Run inside the dedicated Nexora account instance.
Outputs a time-limited invitation for one customer. Never prints gateway credentials.
"""
import argparse
import base64
import secrets
import urllib.parse
from session_store import SessionStore

if __name__=="__main__":
    p=argparse.ArgumentParser()
    p.add_argument("--origin",required=True,help="The HTTPS origin assigned internally to this instance")
    p.add_argument("--db",required=True,help="Absolute private session DB path")
    p.add_argument("--ttl",type=int,default=600)
    a=p.parse_args()
    u=urllib.parse.urlsplit(a.origin)
    if u.scheme!="https" or not u.hostname or u.username or u.password or u.path not in ("","/") or u.query or u.fragment:
        p.error("HTTPS origin required")
    code=secrets.token_urlsafe(32)
    SessionStore(a.db,code,a.ttl)
    origin=a.origin.rstrip("/")
    print("NX1."+base64.urlsafe_b64encode(origin.encode()).decode().rstrip("=")+"."+code)
