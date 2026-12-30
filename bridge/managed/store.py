"""Durable one-time browser/mobile exchanges and opaque Nexora sessions.
Only hashed account identity and hashed session tokens persist indefinitely;
OIDC transaction state is short-lived. No provider access or refresh tokens.
"""
import base64, hashlib, os, re, secrets, sqlite3, time
from contextlib import contextmanager
from pathlib import Path

TTL=900
SESSION_TTL=86400
def token(): return secrets.token_urlsafe(32)
def digest(s): return hashlib.sha256(s.encode("ascii")).hexdigest()
def challenge(s): return base64.urlsafe_b64encode(hashlib.sha256(s.encode("ascii")).digest()).decode().rstrip("=")
def opaque(s): return isinstance(s,str) and re.fullmatch(r"[A-Za-z0-9_-]{43}",s) is not None
def subject_key(issuer,client,sub): return hashlib.sha256((issuer+"\0"+client+"\0"+sub).encode()).hexdigest()

class Store:
    def __init__(self,path,clock=time.time):
        self.path=Path(path);self.clock=clock
        parent=self.path.parent
        if self.path.is_symlink() or parent.is_symlink() or not parent.is_dir() or parent.stat().st_mode&0o077:
            raise ValueError("Use an existing private state directory (0700)")
        if not self.path.exists():
            fd=os.open(self.path,os.O_CREAT|os.O_EXCL|os.O_WRONLY,0o600);os.close(fd)
        if self.path.stat().st_mode&0o077:raise ValueError("State database requires mode 0600")
        with self.write() as db:
            db.executescript("""
            CREATE TABLE IF NOT EXISTS login(id TEXT PRIMARY KEY, ticket TEXT UNIQUE, device_challenge TEXT NOT NULL,
              state TEXT UNIQUE, cookie TEXT, verifier TEXT, nonce TEXT, expires INTEGER NOT NULL,
              status TEXT NOT NULL, subject TEXT);
            CREATE TABLE IF NOT EXISTS enrollment(subject TEXT PRIMARY KEY, first_seen INTEGER NOT NULL);
            CREATE TABLE IF NOT EXISTS sessions(hash TEXT PRIMARY KEY, subject TEXT NOT NULL, expires INTEGER NOT NULL);
            CREATE TABLE IF NOT EXISTS account_ids(subject TEXT PRIMARY KEY, opaque_id TEXT UNIQUE NOT NULL);
            """)
    @contextmanager
    def write(self):
        db=sqlite3.connect(self.path,timeout=5,isolation_level=None)
        db.row_factory=sqlite3.Row
        try:
            db.execute("BEGIN IMMEDIATE");yield db
            if db.in_transaction:db.commit()
        except Exception:
            if db.in_transaction:db.rollback()
            raise
        finally:db.close()
    def now(self):return int(self.clock())
    def clean(self,db):
        now=self.now();db.execute("DELETE FROM login WHERE expires<=?",(now,));db.execute("DELETE FROM sessions WHERE expires<=?",(now,))
    def start(self,device_challenge):
        if not opaque(device_challenge):raise ValueError("invalid device challenge")
        tx,ticket=token(),token()
        with self.write() as db:
            self.clean(db)
            if db.execute("SELECT COUNT(*) FROM login").fetchone()[0]>=500:raise ValueError("busy")
            db.execute("INSERT INTO login(id,ticket,device_challenge,expires,status) VALUES(?,?,?,?,?)",
                        (digest(tx),digest(ticket),device_challenge,self.now()+TTL,"created"))
        return tx,ticket
    def browser(self,ticket):
        if not opaque(ticket):return None
        state,cookie,verifier,nonce=token(),token(),secrets.token_urlsafe(64),token()
        with self.write() as db:
            self.clean(db)
            row=db.execute("SELECT id FROM login WHERE ticket=? AND status='created'",(digest(ticket),)).fetchone()
            if not row:return None
            changed=db.execute("UPDATE login SET ticket=NULL,state=?,cookie=?,verifier=?,nonce=?,status='browser' WHERE id=? AND status='created'",
                (digest(state),digest(cookie),verifier,nonce,row["id"])).rowcount
            if changed!=1:return None
        return {"state":state,"cookie":cookie,"verifier":verifier,"nonce":nonce}
    def verify_private_browser(self,ticket,subject):
        """Consume an owner-authorized private-network browser ticket once."""
        if not opaque(ticket):return False
        with self.write() as db:
            self.clean(db)
            changed=db.execute("UPDATE login SET ticket=NULL,subject=?,status='verified' WHERE ticket=? AND status='created'",(subject,digest(ticket))).rowcount
            if changed:db.execute("INSERT OR IGNORE INTO enrollment(subject,first_seen) VALUES(?,?)",(subject,self.now()))
            return changed==1
    def claim_callback(self,state,cookie):
        if not opaque(state) or not opaque(cookie):return None
        with self.write() as db:
            self.clean(db)
            row=db.execute("SELECT id,verifier,nonce FROM login WHERE state=? AND cookie=? AND status='browser'",(digest(state),digest(cookie))).fetchone()
            if not row:return None
            db.execute("UPDATE login SET state=NULL,cookie=NULL,verifier=NULL,nonce=NULL,status='processing' WHERE id=?",(row["id"],))
        return dict(row)
    def finish_callback(self,tx_hash,subject):
        with self.write() as db:
            self.clean(db)
            if subject is None:
                db.execute("UPDATE login SET status='denied' WHERE id=? AND status='processing'",(tx_hash,));return False
            changed=db.execute("UPDATE login SET status='verified',subject=? WHERE id=? AND status='processing'",(subject,tx_hash)).rowcount
            if changed:db.execute("INSERT OR IGNORE INTO enrollment(subject,first_seen) VALUES(?,?)",(subject,self.now()))
            return changed==1
    def complete(self,tx,verifier,provisioned):
        if not opaque(tx) or not opaque(verifier):return ("invalid",None)
        with self.write() as db:
            self.clean(db)
            row=db.execute("SELECT * FROM login WHERE id=? AND device_challenge=?",(digest(tx),challenge(verifier))).fetchone()
            if not row:return ("invalid",None)
            if row["status"]=="denied":return ("denied",None)
            if row["status"]=="redeemed":return ("invalid",None)
            if row["status"]!="verified":return ("pending",None)
            if not provisioned(row["subject"]):return ("pending_activation",None)
            session=token()
            db.execute("INSERT INTO sessions(hash,subject,expires) VALUES(?,?,?)",(digest(session),row["subject"],self.now()+SESSION_TTL))
            db.execute("UPDATE login SET status='redeemed',subject=NULL WHERE id=?",(row["id"],))
            return ("ready",session)
    def session(self,value):
        if not opaque(value):return None
        with self.write() as db:
            self.clean(db)
            row=db.execute("SELECT subject FROM sessions WHERE hash=?",(digest(value),)).fetchone()
            return row["subject"] if row else None
    def session_details(self,value):
        """Only a live bearer may retrieve the random stable local-history identity."""
        if not opaque(value):return None
        with self.write() as db:
            self.clean(db)
            row=db.execute("SELECT subject,expires FROM sessions WHERE hash=?",(digest(value),)).fetchone()
            if not row:return None
            db.execute("INSERT OR IGNORE INTO account_ids(subject,opaque_id) VALUES(?,?)",(row["subject"],token()))
            alias=db.execute("SELECT opaque_id FROM account_ids WHERE subject=?",(row["subject"],)).fetchone()[0]
            return {"subject":row["subject"],"account_id":alias,"expires_in":row["expires"]-self.now()}
    def revoke(self,value):
        if not opaque(value):return False
        with self.write() as db:return db.execute("DELETE FROM sessions WHERE hash=?",(digest(value),)).rowcount==1
    def enrollments(self):
        with self.write() as db:return [dict(row) for row in db.execute("SELECT subject,first_seen FROM enrollment ORDER BY first_seen")]
