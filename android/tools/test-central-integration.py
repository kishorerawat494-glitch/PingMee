#!/usr/bin/env python3
"""Test only the new integration tooling; no Android dependencies or secrets."""
import copy, hashlib, importlib.util, json, pathlib, subprocess, tempfile
T=pathlib.Path(__file__).resolve().parent
spec=importlib.util.spec_from_file_location('rebase',T/'rebase-design-overlay.py');r=importlib.util.module_from_spec(spec);spec.loader.exec_module(r)
count=0
def check(ok,name):
    global count
    if not ok:raise AssertionError(name)
    count+=1; print('PASS',name)
def reject(fn,name):
    try:fn()
    except ValueError:check(True,name)
    else:check(False,name)
base=b'first\nkeep before\nreplace me\nkeep after\nlast\n'
design=base.replace(b'replace me',b'window.pingmeeDesign=1;')
ledger={'schema':1,'android_sha256':r.digest(base),'design_sha256':r.digest(design),'edits':[{'start':2,'end':3,'before_sha256':r.digest(b'replace me\n'),'replacement':['window.pingmeeDesign=1;\n']}]}
check(r.rebase(base,base,ledger)==(ledger,design),'unchanged base reuses verified overlay')
new=b'extra\n'+base
candidate,out=r.rebase(base,new,ledger)
check(out==b'extra\n'+design and candidate['edits'][0]['start']==3,'disjoint insertion retained and offset adjusted')
new=base.replace(b'last',b'new final')
check(r.rebase(base,new,ledger)[1]==design.replace(b'last',b'new final'),'disjoint production edit survives review overlay')
reject(lambda:r.rebase(base,base.replace(b'replace me',b'updated'),ledger),'overlap rejected')
reject(lambda:r.rebase(base,base.replace(b'keep after',b'changed boundary'),ledger),'adjacent conflict rejected')
reject(lambda:r.rebase(base,base.replace(b'keep after',b'insert at boundary\nkeep after'),ledger),'boundary insertion rejected')
reject(lambda:r.rebase(base+b'bad',base,ledger),'stale historical base rejected')
bad=copy.deepcopy(ledger);bad['edits'][0]['replacement']=['window.pingmeeDesign=2;\n']
reject(lambda:r.rebase(base,base,bad),'tampered historical overlay rejected')
# Real current overlay: a non-overlapping comment near the beginning, never written to production.
old=r.preview.ASSET.read_bytes(); overlay=json.loads(r.preview.OVERLAY.read_text())
check(r.rebase(old,old,overlay)[1]==r.preview.DESIGN.read_bytes(),'real reviewed overlay reproduces exact review bytes')
# Add a harmless trailing comment after existing HTML, unless the last overlay touches the boundary.
# Choose a line inside a long equal block (unique appended comment within an unchanged region).
lines=old.decode().splitlines(keepends=True)
covered={i for op in overlay['edits'] for i in range(max(0,op['start']-2),op['end']+2)}
idx=next(i for i in range(3,len(lines)-3) if i not in covered and lines[i].startswith('/*') and lines[i].rstrip().endswith('*/'))
changed=lines.copy();changed[idx]=changed[idx].rstrip('\n')+' \n'; merged=''.join(changed).encode()
rebased,out=r.rebase(old,merged,overlay)
check(r.preview.render(merged,rebased)==out and len(rebased['edits'])==len(overlay['edits']),'real merged non-overlapping change rebases all reviewed edits')
with tempfile.TemporaryDirectory() as d:
    p=pathlib.Path(d);dest=p/'review';oldp=p/'old.html';newp=p/'new.html';op=p/'overlay.json'
    oldp.write_bytes(base);newp.write_bytes(base);op.write_text(json.dumps(ledger))
    args=['python3',str(T/'rebase-design-overlay.py'),'--old-base',str(oldp),'--new-base',str(newp),'--overlay',str(op),'--output-dir',str(dest)]
    check(subprocess.run(args,capture_output=True).returncode==0 and (dest/'PingMee.html').read_bytes()==design,'CLI creates isolated review outputs')
    check(subprocess.run(args,capture_output=True).returncode!=0,'CLI refuses overwrite')
print(f'{count}/{count} central integration assertions passed.')
