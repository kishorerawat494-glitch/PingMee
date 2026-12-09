#!/usr/bin/env python3
"""Test new reconciliation gate and checksum bootstrap without Android SDK/network."""
import copy, hashlib, importlib.util, json, os, pathlib, shutil, subprocess, tempfile, zipfile
ROOT=pathlib.Path(__file__).resolve().parents[1]; TOOLS=ROOT/'tools'
spec=importlib.util.spec_from_file_location('reconcile',TOOLS/'verify-reconciliation.py');m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)
ledger=json.loads(m.LEDGER.read_text()); count=0

def check(condition,label):
    global count
    if not condition: raise AssertionError(label)
    count+=1;print('PASS',label)

def rejects(mutator,label):
    bad=copy.deepcopy(ledger);mutator(bad)
    try:m.check(bad)
    except ValueError:check(True,label)
    else:check(False,label)

expected=(len(set(e['module'] for e in ledger['edits'])-{'head','body','tail'}),len(ledger['edits']))
check(m.check(ledger)==expected,f'all {expected[0]} differing modules and {expected[1]} overlay operations accounted for')
if ledger['edits']:
    rejects(lambda x:x['edits'].pop(),'reject missing edit')
    rejects(lambda x:x['edits'][0].update(replacement_sha256='0'*64),'reject changed replacement hash')
    rejects(lambda x:x['dispositions'].pop(next(iter(x['dispositions']))),'reject missing module disposition')
    rejects(lambda x:x['dispositions'][next(iter(x['dispositions']))].update(production='copy preview'),'reject unsafe preview-to-production overwrite')
else:
    rejects(lambda x:x['edits'].append({'edit':1}), 'reject unapproved canonical edit')
    rejects(lambda x:x['dispositions'].update({'unexpected':{'production':'copy preview'}}), 'reject extra disposition')
    rejects(lambda x:x.update(root_sha256='0'*64), 'reject changed canonical preview hash')
rejects(lambda x:x['modules'][0].update(source_sha256='0'*64),'reject stale module hash')
with tempfile.TemporaryDirectory() as td:
    p=pathlib.Path(td);tools=p/'tools';tools.mkdir();cache=p/'cache';cache.mkdir()
    shutil.copy2(TOOLS/'install-gradle.sh',tools/'install-gradle.sh')
    archive=cache/'gradle-8.11.1-bin.zip'
    # Synthetic archive fixture, not a Gradle installation; never execute it.
    with zipfile.ZipFile(archive,'w') as z:
        zi=zipfile.ZipInfo('gradle-8.11.1/bin/gradle');zi.create_system=3;zi.external_attr=0o100755<<16;z.writestr(zi,'#!/bin/sh\nexit 0\n')
    (tools/'gradle-toolchain.properties').write_text('GRADLE_VERSION=8.11.1\nGRADLE_BIN_SHA256='+hashlib.sha256(archive.read_bytes()).hexdigest()+'\n')
    env={**os.environ,'PINGMEE_GRADLE_CACHE':str(cache)}
    def run():return subprocess.run(['bash',str(tools/'install-gradle.sh')],env=env,capture_output=True,text=True)
    launcher=cache/'gradle-8.11.1/bin/gradle'
    check(run().returncode==0 and launcher.is_file(),'verified archive extracts launcher')
    check(run().returncode==0,'unchanged cached installation accepted')
    launcher.write_text('# tampered\n');check(run().returncode!=0,'tampered cached launcher rejected')
    archive.write_bytes(b'corrupt');check(run().returncode!=0,'invalid archive checksum rejected')
print(f'{count}/{count} new verification assertions passed.')
