"""Validate the locale sources, embed them for offline HTML, and install Android native copies."""
import argparse
import json
import pathlib
import re

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--check", action="store_true", help="Validate without rewriting generated files.")
args = parser.parse_args()

root = pathlib.Path(__file__).resolve().parent.parent
source = root / "i18n"
keys = set(json.loads((source / "keys.json").read_text()))
codes = ("es", "pt", "fr", "de", "ar", "id", "zh", "ja")
data = {}
for lang in codes:
    def no_duplicate(pairs):
        answer = dict(pairs)
        if len(answer) != len(pairs):
            raise ValueError(f"{lang}: duplicate translation key")
        return answer
    pack = json.loads((source / (lang + ".json")).read_text(), object_pairs_hook=no_duplicate)
    if pack.keys() != keys:
        raise ValueError(f"{lang}: missing {sorted(keys - pack.keys())}, extra {sorted(pack.keys() - keys)}")
    assert all(isinstance(s, str) and s.strip() and not any(c in s for c in "<>") for s in pack.values()), lang
    data[lang] = pack
native = root / "app/src/main/assets/i18n"
if not args.check:
    native.mkdir(exist_ok=True)
for lang, pack in data.items():
    target = native / (lang + ".json")
    if args.check:
        if json.loads(target.read_text()) != pack:
            raise SystemExit(f"{target}: generated copy is out of sync; run python3 i18n/sync.py")
    else:
        target.write_text(json.dumps(pack,ensure_ascii=False,separators=(",",":"))+"\n")
p=root/"app/src/main/assets/interface.html"
s=p.read_text()
payload=json.dumps(data,ensure_ascii=False,separators=(",",":")).replace("</","<\\/")
s,n=re.subn(r"/\* GLOBAL_PACKS_START \*/.*?/\* GLOBAL_PACKS_END \*/",
    lambda _: "/* GLOBAL_PACKS_START */const GLOBAL_PACKS="+payload+";/* GLOBAL_PACKS_END */",s,flags=re.S)
assert n==1
if args.check:
    match = re.search(r"/\* GLOBAL_PACKS_START \*/const GLOBAL_PACKS=(.*?);/\* GLOBAL_PACKS_END \*/", p.read_text(), flags=re.S)
    if not match or json.loads(match.group(1)) != data:
        raise SystemExit("Web locale packs are out of sync; run python3 i18n/sync.py")
else:
    p.write_text(s)
print(f"{len(codes)} new packs × {len(keys)} localized strings validated.")
