#!/usr/bin/env python3
"""Offline, destructive-negative tests run only in a disposable copy."""
from pathlib import Path
import importlib.util, tempfile, shutil, subprocess, json, sys, hashlib
root=Path(__file__).resolve().parents[1]
spec=importlib.util.spec_from_file_location('preview',root/'tools/design-preview.py');m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)
a=m.ASSET.read_bytes(); ov=json.loads(m.OVERLAY.read_text()); b=m.DESIGN.read_bytes(); count=0

def check(value,label):
    global count
    assert value,label
    count+=1; print('PASS',label)

def run(script,*args):
    return subprocess.run([sys.executable,str(script),*map(str,args)],capture_output=True,text=True)
check(m.render(a,ov)==b,'byte-exact root design overlay')
check(m.render(a,ov)==m.render(a,ov),'deterministic overlay')
for name,base,overlay in [('stale base',a+b' ',ov),('tampered result hash',a,{**ov,'design_sha256':'0'*64}),('overlapping edits',a,{**ov,'edits':ov['edits']+[ov['edits'][0]]})]:
    try: m.render(base,overlay); result=False
    except ValueError: result=True
    check(result,'reject '+name)
for target in (m.ASSET,m.DESIGN,root/'app/unsafe.html'):
    check(run(root/'tools/design-preview.py','--output',target).returncode!=0,'protect '+target.name)
with tempfile.TemporaryDirectory() as tmp:
    t=Path(tmp)/'project'; r=t/'android'; src=r/'app/src/main/assets_src'; asset=r/'app/src/main/assets/interface.html'
    shutil.copytree(root/'tools',r/'tools',ignore=shutil.ignore_patterns('__pycache__'))
    shutil.copytree(root/'app/src/main/assets_src',src); asset.parent.mkdir(); asset.write_bytes(a); (t/'PingMee.html').write_bytes(b)
    build=r/'tools/build-ui.py'; design=r/'tools/design-preview.py'; export=r/'tools/export-browser-preview.py'
    check(run(build,'--check').returncode==0,'source-to-bundle parity')
    check(run(build).returncode==0 and asset.read_bytes()==a,'deterministic Android rebuild')
    check(run(design,'--check').returncode==0,'design source parity in copy')
    check(run(design,'--capture-manifest',t/'new-overlay.json').returncode==0 and json.loads((t/'new-overlay.json').read_text())==ov,'deterministic overlay recapture')
    check(run(design,'--capture-manifest',t/'new-overlay.json').returncode!=0,'refuse overwrite captured manifest')
    check(run(export,t/'basic.html').returncode==0 and (t/'basic.html').read_bytes()==a,'basic browser export parity')
    check(run(export,t/'PingMee.html').returncode!=0 and (t/'PingMee.html').read_bytes()==b,'protect root design in basic exporter')
    extra=src/'js/unlisted.js';extra.write_text('//test')
    check(run(build).returncode!=0 and asset.read_bytes()==a,'reject unlisted module without writing');extra.unlink()
    missing=src/'js/core/bridge.js';backup=missing.read_bytes();missing.unlink()
    check(run(build).returncode!=0 and asset.read_bytes()==a,'reject missing module without writing');missing.write_bytes(backup)
    text=build.read_text();build.write_text(text.replace('"js/core/bridge.js",','"js/core/bridge.js",\n    "js/core/bridge.js",',1))
    check(run(build).returncode!=0 and asset.read_bytes()==a,'reject duplicate module without writing');build.write_text(text)
    asset.write_bytes(a+b' ')
    check(run(build,'--check').returncode!=0,'reject stale generated asset')
    check(run(design,'--check').returncode!=0,'reject stale design base')
check(m.ASSET.read_bytes()==a and m.DESIGN.read_bytes()==b,'original snapshot bundles unchanged by tests')
print(f'{count}/{count} bundle-tool assertions passed.')
