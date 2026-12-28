"""Check unsigned release inputs, no signing, deployment, credentials or network."""
import argparse
import hashlib
import json
import re
import subprocess
import zipfile
from pathlib import Path

PACKAGE = "com.ojunny.nexora"
LABEL = "Nexora Assistant"

def manifest_gate(badging: str) -> dict:
    pkg = re.search(r"^package: name='([^']+)' versionCode='([^']+)' versionName='([^']+)'", badging, re.M)
    if not pkg or pkg.group(1) != PACKAGE:
        raise ValueError("Release must have the exact stable application ID")
    if not pkg.group(2).isdigit() or int(pkg.group(2)) < 11:
        raise ValueError("Release version code must be at least 11")
    if not re.fullmatch(r"\d+\.\d+\.\d+(?:-rc\.\d+)?", pkg.group(3)):
        raise ValueError("Release version must not be a preview or QA variant")
    label = re.search(r"^application-label:'([^']+)'$", badging, re.M)
    if not label or label.group(1) != LABEL:
        raise ValueError("Release app label must match Nexora Assistant")
    if re.search(r"^application-debuggable(?:\s|$)", badging, re.M):
        raise ValueError("Release cannot be debuggable")
    sdk = re.search(r"^(?:minSdkVersion|sdkVersion):'(\d+)'$", badging, re.M)
    target = re.search(r"^targetSdkVersion:'(\d+)'$", badging, re.M)
    if not sdk or int(sdk.group(1)) != 26 or not target or int(target.group(1)) < 35:
        raise ValueError(f"Unexpected minimum or target SDK: min={sdk.group(1) if sdk else None}, target={target.group(1) if target else None}")
    return {"package": pkg.group(1), "versionCode": int(pkg.group(2)),
            "versionName": pkg.group(3), "label": label.group(1),
            "minSdk": int(sdk.group(1)), "targetSdk": int(target.group(1))}

def aab_gate(path: Path) -> None:
    with zipfile.ZipFile(path) as z:
        names = z.namelist()
        if len(names) != len(set(names)) or z.testzip() is not None:
            raise ValueError("Invalid bundle ZIP")
        if "BundleConfig.pb" not in names or "base/manifest/AndroidManifest.xml" not in names:
            raise ValueError("Missing bundle manifest or config")
        if not any(re.fullmatch(r"base/dex/classes(?:\d+)?\.dex", n) for n in names):
            raise ValueError("Bundle lacks application executable")
        if any(re.match(r"META-INF/(?:[^/]+\.(?:SF|RSA|DSA|EC)|SIG-[^/]+)$", n, re.I) for n in names):
            raise ValueError("This release-readiness workflow must not contain a signed bundle")

def sha256(path: Path) -> str:
    with path.open("rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest()

def main() -> None:
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--apk", required=True, type=Path)
    p.add_argument("--bundle", required=True, type=Path)
    p.add_argument("--aapt2", required=True)
    p.add_argument("--apksigner", required=True)
    p.add_argument("--output", required=True, type=Path)
    args = p.parse_args()
    badging = subprocess.run([args.aapt2, "dump", "badging", str(args.apk)], check=True, text=True, capture_output=True).stdout
    result = manifest_gate(badging)
    # The verifier must actually run; any unrelated error does not establish that an APK is unsigned.
    check = subprocess.run([args.apksigner, "verify", "--verbose", str(args.apk)], capture_output=True, text=True)
    diagnostic = check.stdout + check.stderr
    if check.returncode == 0 or "DOES NOT VERIFY" not in diagnostic or not re.search(r"(?:Missing META-INF/MANIFEST\.MF|No APK Signature Scheme v[123] signature|No signers)", diagnostic, re.I):
        raise ValueError("Expected a structurally valid unsigned release APK, not a signed or unreadable APK")
    aab_gate(args.bundle)
    result.update({"status": "UNSIGNED_NOT_FOR_DISTRIBUTION", "apk_sha256": sha256(args.apk),
                   "bundle_sha256": sha256(args.bundle)})
    args.output.write_text(json.dumps(result, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(result, indent=2))

if __name__ == "__main__":
    main()
