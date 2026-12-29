#!/usr/bin/env python3
"""Offline owner-controlled signing of an independently verified release artifact.

No provider credentials or passwords are read by this program; keytool and
apksigner/jarsigner prompt interactively. Never use a chat-supplied keystore.
The signed APK and AAB are different distribution choices; no upload occurs.
"""
import argparse
import hashlib
import json
import re
import subprocess
import sys
import tempfile
from pathlib import Path
from release_guard import aab_gate, manifest_gate, sha256

def hex_fingerprint(value):
    result=value.replace(":","").strip().lower()
    if not re.fullmatch(r"[a-f0-9]{64}",result):
        raise ValueError("Se requiere la huella SHA-256 exacta del certificado autorizado.")
    return result

def validate_input(apk,bundle,evidence,badging):
    meta=manifest_gate(badging)
    if evidence.get("status")!="UNSIGNED_NOT_FOR_DISTRIBUTION":raise ValueError("No es evidencia de release sin firma.")
    if any(evidence.get(k)!=v for k,v in meta.items()):raise ValueError("Identidad o versión diferente de la evidencia.")
    if evidence.get("apk_sha256")!=sha256(apk) or evidence.get("bundle_sha256")!=sha256(bundle):
        raise ValueError("Los binarios no corresponden a la evidencia de CI.")
    aab_gate(bundle)
    return meta

def verify_apk_report(value,expected):
    found=re.findall(r"(?m)^Signer #\d+ certificate SHA-256 digest: ([a-fA-F0-9:]+)\s*$",value)
    if len(found)!=1 or hex_fingerprint(found[0])!=expected:
        raise ValueError("La firma del APK no coincide con el certificado autorizado.")
    if re.search(r"(?im)^Signer #\d+ certificate DN:.*CN=Android Debug(?:,|$)",value):
        raise ValueError("No se admite una clave debug.")

def run(cmd,capture=False):
    return subprocess.run(cmd,check=True,capture_output=capture,text=capture)

def main():
    p=argparse.ArgumentParser(description=__doc__)
    for k in ("apk","bundle","evidence","keystore","out"):p.add_argument("--"+k,type=Path,required=True)
    p.add_argument("--alias",required=True);p.add_argument("--expected-cert-sha256",required=True)
    p.add_argument("--aapt2",required=True);p.add_argument("--apksigner",required=True)
    p.add_argument("--jarsigner",default="jarsigner");p.add_argument("--keytool",default="keytool")
    args=p.parse_args()
    if not sys.stdin.isatty():raise SystemExit("Ejecuta en la terminal del propietario: la contraseña no debe llegar al chat ni a CI.")
    expected=hex_fingerprint(args.expected_cert_sha256)
    if not args.keystore.is_file() or args.keystore.name.lower()=="debug.keystore" or args.alias.lower()=="androiddebugkey":raise ValueError("Usa la clave de publicación custodiada por el propietario.")
    if args.out.exists():raise ValueError("La carpeta de destino debe ser nueva; no se sobreescriben versiones.")
    evidence=json.loads(args.evidence.read_text(encoding="utf-8"))
    meta=validate_input(args.apk,args.bundle,evidence,run([args.aapt2,"dump","badging",str(args.apk)],True).stdout)
    # Before signing either artifact, export just the public certificate and check its hash.
    proc=subprocess.run([args.keytool,"-exportcert","-keystore",str(args.keystore),"-alias",args.alias],check=True,stdout=subprocess.PIPE)
    if hashlib.sha256(proc.stdout).hexdigest()!=expected:raise ValueError("La clave seleccionada no corresponde al certificado autorizado.")
    args.out.parent.mkdir(parents=True,exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="nexora-sign-",dir=args.out.parent) as tmp:
        d=Path(tmp);apk=d/"Nexora-release.apk";bundle=d/"Nexora-release.aab"
        # No passwords in arguments, environment, files or repository. Signers prompt.
        run([args.apksigner,"sign","--ks",str(args.keystore),"--ks-key-alias",args.alias,"--out",str(apk),str(args.apk)])
        verify_apk_report(run([args.apksigner,"verify","--print-certs",str(apk)],True).stdout,expected)
        if manifest_gate(run([args.aapt2,"dump","badging",str(apk)],True).stdout)!=meta:raise ValueError("El APK firmado cambió de identidad.")
        run([args.jarsigner,"-keystore",str(args.keystore),"-signedjar",str(bundle),str(args.bundle),args.alias])
        verified=run([args.jarsigner,"-verify","-verbose","-certs",str(bundle)],True).stdout
        # Android upload certificates usually are self-signed. Fingerprint, not the system trust store, is authoritative.
        if "jar verified." not in verified.lower() or "unsigned entries" in verified.lower():raise ValueError("El AAB no tiene una firma completa.")
        cert=run([args.keytool,"-printcert","-jarfile",str(bundle)],True).stdout
        fingerprints=re.findall(r"(?im)^\s*SHA256:\s*([A-Fa-f0-9:]+)\s*$",cert)
        if not fingerprints or expected not in [hex_fingerprint(x) for x in fingerprints]:raise ValueError("La firma del AAB no coincide.")
        d.joinpath("owner-release.json").write_text(json.dumps({**meta,"status":"OWNER_SIGNED_NOT_PUBLISHED","certificate_sha256":expected,"apk_sha256":sha256(apk),"bundle_sha256":sha256(bundle)},indent=2)+"\n",encoding="utf-8")
        args.out.mkdir(mode=0o700)
        for child in d.iterdir(): child.rename(args.out/child.name)
    print("Artefactos firmados y verificados. No se publicó una aplicación.")

if __name__=="__main__":main()
