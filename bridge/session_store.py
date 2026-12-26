"""One isolated OpenClaw trust domain per Nexora account.

Invitations are random 256-bit one-time values, never gateway secrets.
Only hashes are persisted, and a bearer can be revoked. No cross-tenant
gateway sharing is implemented or permitted by this pilot.
"""
import hashlib
import hmac
import os
import re
import secrets
import sqlite3
import time
from contextlib import contextmanager

CODE = re.compile(r"[A-Za-z0-9_-]{43}\Z")
def digest(value):
    return hashlib.sha256(value.encode("ascii")).hexdigest()

class SessionStore:
    def __init__(self, path, invite=None, ttl=600, clock=time.time):
        self.path, self.clock = path, clock
        if not os.path.isabs(path):
            raise ValueError("Use absolute private database path")
        os.umask(0o077)
        with self.db() as c:
            c.execute("CREATE TABLE IF NOT EXISTS invitations (hash TEXT PRIMARY KEY, expires REAL NOT NULL, used INTEGER NOT NULL DEFAULT 0)")
            c.execute("CREATE TABLE IF NOT EXISTS sessions (hash TEXT PRIMARY KEY, expires REAL NOT NULL, revoked INTEGER NOT NULL DEFAULT 0)")
            if invite:
                if not CODE.fullmatch(invite) or not 1 <= ttl <= 3600:
                    raise ValueError("Invalid invitation or expiration")
                # Repeated start cannot reactivate or extend an existing invitation.
                c.execute("INSERT OR IGNORE INTO invitations(hash,expires) VALUES (?,?)",(digest(invite),clock()+ttl))
    @contextmanager
    def db(self):
        conn=sqlite3.connect(self.path, timeout=5)
        try:
            with conn:
                yield conn
        finally:
            conn.close()
    def redeem(self, code):
        if not isinstance(code,str) or not CODE.fullmatch(code):
            return None
        with self.db() as c:
            c.execute("BEGIN IMMEDIATE")
            changed=c.execute("UPDATE invitations SET used=1 WHERE hash=? AND used=0 AND expires>?",(digest(code),self.clock()))
            if changed.rowcount!=1:
                return None
            token=secrets.token_urlsafe(32)
            c.execute("INSERT INTO sessions(hash,expires) VALUES (?,?)",(digest(token),self.clock()+86400*30))
            return token
    def authorized(self, token):
        if not isinstance(token,str) or not CODE.fullmatch(token):
            return False
        with self.db() as c:
            return c.execute("SELECT 1 FROM sessions WHERE hash=? AND revoked=0 AND expires>?",(digest(token),self.clock())).fetchone() is not None
    def revoke(self, token):
        if not isinstance(token,str) or not CODE.fullmatch(token):
            return
        with self.db() as c:
            c.execute("UPDATE sessions SET revoked=1 WHERE hash=?",(digest(token),))
