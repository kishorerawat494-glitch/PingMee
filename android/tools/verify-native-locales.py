#!/usr/bin/env python3
"""Verify the tracked native Android locale resource contract; no network or emulator."""
from collections import Counter
from pathlib import Path
from xml.etree import ElementTree as ET
import re

main = Path(__file__).resolve().parents[1] / "app/src/main"
res = main / "res"
locale_dirs = {"en": "values", **{lang: "values-" + ("in" if lang == "id" else lang)
        for lang in ("hi", "ru", "fr", "it", "pt", "es", "de", "ar", "ja", "ko", "id")}}
A = "{http://schemas.android.com/apk/res/android}"
fmt = lambda s: Counter(re.findall(r"%[1-9]\d*\$[sd]", s or ""))
def read(lang):
    file = res / locale_dirs[lang] / "strings.xml"
    root = ET.parse(file).getroot()
    entries = root.findall("string")
    assert len({e.attrib["name"] for e in entries}) == len(entries), file
    strings = {e.attrib["name"]:e.text for e in entries if e.attrib.get("translatable")!="false"}
    plurals = {e.attrib["name"]: {row.attrib["quantity"]:row.text for row in e.findall("item")} for e in root.findall("plurals")}
    return root, strings, plurals
root, base, bp = read("en")
assert root.find("string[@name='app_name']").attrib["translatable"]=="false"
for lang in locale_dirs:
    _, values, pp = read(lang)
    assert values.keys()==base.keys(), (lang, sorted(values.keys()^base.keys()))
    assert all(values[k] and fmt(values[k])==fmt(base[k]) for k in base), lang
    assert pp.keys()==bp.keys(), lang
    assert "other" in pp["pm_reminder_count"] and all(fmt(x)=={"%1$d":1} for x in pp["pm_reminder_count"].values()), lang
    assert all(v.count("PingMee")==base[k].count("PingMee") for k,v in values.items()), lang
for lang, grammar in {"ar":{"zero","one","two","few","many","other"},"ru":{"one","few","many","other"},"fr":{"one","many","other"}}.items():
    assert set(read(lang)[2]["pm_reminder_count"])==grammar, lang
cfg=ET.parse(res/"xml/locales_config.xml").getroot()
assert {n.attrib[A+"name"] for n in cfg.findall("locale")}==set(locale_dirs)
app=ET.parse(main/"AndroidManifest.xml").getroot().find("application")
assert app.attrib[A+"supportsRtl"]=="true" and app.attrib[A+"localeConfig"]=="@xml/locales_config"
service=next(s for s in app.findall("service") if s.attrib[A+"name"]=="androidx.appcompat.app.AppLocalesMetadataHolderService")
assert service.attrib[A+"exported"]=="false" and service.find("meta-data").attrib[A+"value"]=="true"
ui=main/"java/com/pingmee/app/ui"
for path in ui.rglob("*.kt"):
    source=path.read_text()
    assert not re.search(r'\bText\s*\(\s*"[A-Za-z]',source), path
    assert not re.search(r'\b(?:start|end)\s*=\s*.*(?:Left|Right)\b',source), path
    assert set(re.findall(r"R\.string\.(pm_\w+)",source)) <= set(base),path
print(f"Verified {len(locale_dirs)} locales, {len(base)} translatable keys each, plural and placeholder parity, RTL metadata, and no direct English Text literals.")
