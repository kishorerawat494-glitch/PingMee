#!/usr/bin/env python3
"""Test Gradle checksum bootstrap without Android SDK or network."""
import hashlib, os, pathlib, shutil, subprocess, tempfile, zipfile
ROOT=pathlib.Path(__file__).resolve().parents[1]; TOOLS=ROOT/'tools'
count=0

def check(condition,label):
    global count
    if not condition: raise AssertionError(label)
    count+=1;print('PASS',label)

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
