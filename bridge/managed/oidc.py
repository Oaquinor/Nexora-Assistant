"""OpenAI partner website OIDC (identity-only).
A registered commercial client is required. The operator's separate OpenClaw
provider authorization is never inferred from, or copied out of, these tokens.
"""
import hmac, urllib.parse
import httpx, jwt
from .store import challenge,subject_key

ISSUER="https://auth.openai.com"
AUTH=ISSUER+"/api/accounts/authorize"
TOKEN=ISSUER+"/api/accounts/oauth/token"
JWKS=ISSUER+"/.well-known/jwks.json"
DISCOVERY=ISSUER+"/.well-known/openid-configuration"

class OpenAiIdentity:
    def __init__(self,client_id,redirect,auth_method="none",secret=None):
        if not client_id.startswith("oaiapp_") or client_id in ("oaiapp_example","oaiapp_test") or not redirect.startswith("https://"):
            raise ValueError("Registered OpenAI partner client and HTTPS callback required")
        if auth_method not in ("none","client_secret_basic","client_secret_post") or (auth_method!="none" and not secret) or (auth_method=="none" and secret):
            raise ValueError("Use the registered client authentication method")
        self.client_id,self.redirect,self.auth_method,self.secret=client_id,redirect,auth_method,secret
        self.http=httpx.Client(timeout=httpx.Timeout(12),follow_redirects=False,trust_env=False)
    def check_discovery(self):
        response=self.http.get(DISCOVERY);response.raise_for_status();obj=response.json()
        if (obj.get("issuer"),obj.get("authorization_endpoint"),obj.get("token_endpoint"),obj.get("jwks_uri"))!=(ISSUER,AUTH,TOKEN,JWKS):
            raise RuntimeError("Unexpected official OIDC metadata")
    def authorization_url(self,state,verifier,nonce):
        return AUTH+"?"+urllib.parse.urlencode({"response_type":"code","client_id":self.client_id,"redirect_uri":self.redirect,
            "scope":"openid profile email","state":state,"nonce":nonce,"code_challenge":challenge(verifier),"code_challenge_method":"S256"})
    def verify_code(self,code,verifier,nonce):
        if not isinstance(code,str) or not code or len(code)>4096:raise ValueError("invalid authorization code")
        fields={"grant_type":"authorization_code","code":code,"redirect_uri":self.redirect,"code_verifier":verifier}
        auth=None
        if self.auth_method=="client_secret_basic":auth=(self.client_id,self.secret)
        else:
            fields["client_id"]=self.client_id
            if self.auth_method=="client_secret_post":fields["client_secret"]=self.secret
        response=self.http.post(TOKEN,data=fields,auth=auth);response.raise_for_status()
        raw=response.json().get("id_token")
        if not isinstance(raw,str) or len(raw)>20000:raise ValueError("missing ID token")
        # Avoid attacker-provided JKU or x5u URLs. Obtain keys exclusively from official JWKS.
        header=jwt.get_unverified_header(raw)
        if header.get("alg")!="RS256" or not isinstance(header.get("kid"),str) or any(k in header for k in ("jku","x5u","jwk")):
            raise ValueError("unapproved signing algorithm or key URL")
        keys_resp=self.http.get(JWKS);keys_resp.raise_for_status()
        keys=[key for key in keys_resp.json().get("keys",[]) if key.get("kid")==header["kid"] and key.get("kty")=="RSA" and key.get("use","sig")=="sig" and key.get("alg","RS256")=="RS256"]
        if len(keys)!=1:raise ValueError("signing key not found")
        claims=jwt.decode(raw,jwt.PyJWK.from_dict(keys[0]).key,algorithms=["RS256"],audience=self.client_id,issuer=ISSUER,
            options={"require":["iss","aud","sub","exp","iat","nonce"]},leeway=30)
        if not isinstance(claims.get("nonce"),str) or not hmac.compare_digest(claims["nonce"],nonce):raise ValueError("nonce mismatch")
        audience=claims["aud"]
        if "azp" in claims and claims["azp"]!=self.client_id or isinstance(audience,list) and len(audience)>1 and claims.get("azp")!=self.client_id:raise ValueError("authorized party mismatch")
        sub=claims.get("sub")
        if not isinstance(sub,str) or not 1<=len(sub)<=512:raise ValueError("invalid account identity")
        # Identity only: do not persist id/access/refresh tokens or email.
        return subject_key(ISSUER,self.client_id,sub)
