"""Set up PingMee GitHub Actions signing without putting credentials in Git."""
import argparse
import base64
import getpass
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile

REPO = "kishorerawat494-glitch/PingMee"
PACKAGE = "com.pingmee.app"
DEBUG_FINGERPRINT = "67F244BF56651E61A4F5907EE479D97D4238A1A10CEBC190C6DBD01E393E8723"

def tool(args, *, body=None, env=None, label=None):
    result = subprocess.run(args, input=body, encoding="utf-8", stdout=subprocess.PIPE,
                            stderr=subprocess.PIPE, env=env, check=False)
    if result.returncode:
        raise RuntimeError((label or args[0]) + " failed. Check account access or input; no secret was printed.")
    return result.stdout.strip()

def select_file(prompt):
    return Path(input(prompt).strip().strip('"')).expanduser().resolve()

def configs(supabase, firebase):
    properties = {}
    for line in supabase.read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if not line or line.startswith(("#", "!")):
            continue
        key, sep, value = line.partition("=")
        key = key.strip()
        if not sep or key in properties:
            raise ValueError("Invalid Supabase properties file.")
        properties[key] = value.strip()
    if (set(properties) != {"url", "publishableKey"} or
        not re.fullmatch(r"https://[a-zA-Z0-9.-]+\.supabase\.co/?", properties["url"]) or
        not re.fullmatch(r"sb_publishable_[A-Za-z0-9_-]{16,160}", properties["publishableKey"])):
        raise ValueError("Use only the Supabase URL and sb_publishable_ key. Never use service-role keys.")
    data = json.loads(firebase.read_text(encoding="utf-8"))
    if data.get("project_info", {}).get("project_id") != "pingmee-d2876" or not any(
        client.get("client_info", {}).get("android_client_info", {}).get("package_name") == PACKAGE
        for client in data.get("client", [])
    ):
        raise ValueError("Use google-services.json for PingMee Android, not a service account key.")
    return { "PINGMEE_SUPABASE_CONFIG_B64": b64(supabase),
             "PINGMEE_FIREBASE_CONFIG_B64": b64(firebase) }

def b64(path):
    return base64.b64encode(path.read_bytes()).decode("ascii")

def find_keytool():
    candidates = [shutil.which("keytool")]
    if "JAVA_HOME" in os.environ:
        candidates += [Path(os.environ["JAVA_HOME"]) / "bin" / ("keytool.exe" if os.name == "nt" else "keytool")]
    if os.name == "nt":
        candidates += [Path(os.environ.get("ProgramFiles", r"C:\Program Files")) / "Android/Android Studio/jbr/bin/keytool.exe"]
    return next((str(x) for x in candidates if x and Path(x).is_file()), None)

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--config-dir", type=Path, help="Directory containing the two mobile config files")
    parser.add_argument("--keystore", type=Path, help="Path to your release/upload keystore")
    parser.add_argument("--first-release", action="store_true", help="Create a new upload key only for a first Play release")
    parser.add_argument("--check-only", action="store_true", help="Validate config files without contacting GitHub or creating a key")
    args = parser.parse_args()
    supabase = args.config_dir / "supabase.properties" if args.config_dir else select_file("Path to supabase.properties: ")
    firebase = args.config_dir / "google-services.json" if args.config_dir else select_file("Path to google-services.json: ")
    values = configs(supabase, firebase)
    print("Mobile configuration checks passed.")
    if args.check_only:
        return
    gh, keytool = shutil.which("gh"), find_keytool()
    if not gh or not keytool:
        raise RuntimeError("Install GitHub CLI and JDK 17, or use Android Studio's bundled JDK.")
    owner = tool([gh, "api", "user", "--jq", ".login"], label="GitHub sign-in (run gh auth login first)")
    if owner.casefold() != REPO.split("/")[0].casefold():
        raise RuntimeError("Sign in to GitHub CLI with the owner account for " + REPO + ".")
    listed = json.loads(tool([gh, "secret", "list", "--app", "actions", "--repo", REPO, "--json", "name"],
                            label="GitHub Actions secret access"))
    wanted = set(values) | {"PINGMEE_KEYSTORE_B64", "PINGMEE_STORE_PASSWORD", "PINGMEE_KEY_ALIAS",
                            "PINGMEE_KEY_PASSWORD"}
    existing = sorted(x["name"] for x in listed if x.get("name") in wanted)
    if existing and input("Replace these existing PingMee secrets? " + ", ".join(existing) + "\nType REPLACE: ").strip() != "REPLACE":
        raise RuntimeError("No GitHub secrets changed.")
    path = (args.keystore or select_file("Keystore path (.p12/.jks): ")).expanduser().resolve()
    alias = "pingmee-upload" if args.first_release else input("Existing key alias: ").strip()
    if not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9_.-]{0,99}", alias):
        raise ValueError("Invalid key alias.")
    if alias.casefold() == "androiddebugkey":
        raise ValueError("Do not use the Android debug key for release.")
    if args.first_release:
        if path.exists():
            raise ValueError("This keystore already exists. It will not be overwritten.")
        if input("Only create a new key for a first Play release. Type FIRST RELEASE to confirm: ").strip() != "FIRST RELEASE":
            raise RuntimeError("No key created.")
    elif not path.is_file():
        raise FileNotFoundError("Existing keystore not found.")
    storepass = getpass.getpass("Keystore password (hidden): ")
    keypass = storepass if args.first_release else (getpass.getpass("Key password (Enter if same): ") or storepass)
    if not storepass or (args.first_release and (len(storepass) < 12 or storepass != getpass.getpass("Repeat keystore password: "))):
        raise ValueError("Use a matching, non-empty password with at least 12 characters for a new key.")
    env = dict(os.environ, PINGMEE_LOCAL_STORE=storepass, PINGMEE_LOCAL_KEY=keypass)
    if args.first_release:
        path.parent.mkdir(parents=True, exist_ok=True)
        tool([keytool, "-genkeypair", "-keystore", str(path), "-storetype", "PKCS12",
              "-alias", alias, "-keyalg", "RSA", "-keysize", "2048", "-validity", "10000",
              "-dname", "CN=PingMee Upload", "-storepass:env", "PINGMEE_LOCAL_STORE",
              "-keypass:env", "PINGMEE_LOCAL_KEY"], env=env, label="Key creation")
        print("Upload key created locally. Keep a protected backup.")
    base = [keytool, "-J-Duser.language=en", "-keystore", str(path), "-alias", alias,
            "-storepass:env", "PINGMEE_LOCAL_STORE"]
    # Put the command before the keystore options for compatibility with JDK 17.
    listing = tool([base[0], base[1], "-list", "-v", *base[2:]], env=env, label="Keystore validation")
    match = re.search(r"SHA256:\s*((?:[A-Fa-f0-9]{2}:){31}[A-Fa-f0-9]{2})", listing)
    if not match:
        raise ValueError("Could not read the signing certificate fingerprint.")
    if match.group(1).replace(":", "").upper() == DEBUG_FINGERPRINT:
        raise ValueError("This is the prior QA debug certificate, not a release key.")
    with tempfile.TemporaryDirectory() as td:
        tool([base[0], base[1], "-certreq", *base[2:], "-keypass:env", "PINGMEE_LOCAL_KEY",
              "-file", str(Path(td) / "check.csr")], env=env, label="Signing key password verification")
    print("Signing certificate SHA-256:", match.group(1))
    if input("Set the six Actions secrets for " + REPO + "? Type SAVE: ").strip() != "SAVE":
        raise RuntimeError("No GitHub secrets changed.")
    values.update(PINGMEE_KEYSTORE_B64=b64(path), PINGMEE_STORE_PASSWORD=storepass,
                  PINGMEE_KEY_ALIAS=alias, PINGMEE_KEY_PASSWORD=keypass)
    for name, value in values.items():
        tool([gh, "secret", "set", name, "--app", "actions", "--repo", REPO],
             body=value, label="Saving " + name)
        print("Saved", name)
    final = json.loads(tool([gh, "secret", "list", "--app", "actions", "--repo", REPO, "--json", "name"]))
    if not wanted.issubset({x["name"] for x in final}):
        raise RuntimeError("GitHub did not confirm all six secret names.")
    print("Six secret names verified. No build was launched. Run the release workflow on main when ready.")

if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, RuntimeError) as error:
        # Do not print JSON parser source excerpts or tool stderr.
        if isinstance(error, json.JSONDecodeError):
            print("Setup stopped: one of the JSON responses or files is invalid.", file=sys.stderr)
        else:
            print("Setup stopped:", str(error), file=sys.stderr)
        sys.exit(1)
