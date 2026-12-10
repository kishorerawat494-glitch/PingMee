#!/usr/bin/env python3
"""Fail closed on canonical version drift or WebView HTML packaged in native Android artifacts."""
import argparse, re, subprocess, zipfile
import xml.etree.ElementTree as ET
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
APP_ID='com.pingmee.app'
MAX_PLAY_CODE=2100000000

def version(path):
    raw=path.read_bytes().decode('utf-8').replace('\r\n','\n')
    m=re.fullmatch(r'VERSION_CODE=([1-9][0-9]{0,9})\nVERSION_NAME=([0-9]+\.[0-9]+\.[0-9]+)\n?',raw)
    if not m or int(m[1])>MAX_PLAY_CODE or int(m[2].split('.')[-1])>2147483647:
        raise ValueError('Invalid canonical version.properties: exactly two keys, numeric version and valid version code required.')
    return m[1],m[2]

def verify_badging(text, code, name, min_sdk, target_sdk, application_id=APP_ID):
    packages=[l for l in text.splitlines() if l.startswith('package: ')]
    if len(packages)!=1: raise ValueError('Expected exactly one package badging record.')
    for key,expected in [('name',application_id),('versionCode',code),('versionName',name)]:
        values=re.findall(r"(?:^|\s)"+key+r"='([^']*)'",packages[0])
        if values!=[expected]: raise ValueError(f'Packaged {key} does not match expected {expected}.')
    for key,expected in [('(?:minSdkVersion|sdkVersion)',min_sdk),('targetSdkVersion',target_sdk)]:
        values=re.findall(r'^'+key+r":'([^']*)'$",text,re.M)
        if values!=[str(expected)]: raise ValueError(f'Packaged SDK does not match expected {expected}.')

def verify_native_archive(archive, bundle=False):
    manifest='base/manifest/AndroidManifest.xml' if bundle else 'AndroidManifest.xml'
    with zipfile.ZipFile(archive) as z:
        entries=z.namelist()
        if entries.count(manifest)!=1:
            raise ValueError('Archive must contain exactly one base manifest.')
        if bundle and entries.count('BundleConfig.pb')!=1:
            raise ValueError('AAB must contain exactly one BundleConfig.pb.')
        html=[name for name in entries if
            (re.match(r'^[^/]+/assets/', name, re.IGNORECASE) if bundle else name.lower().startswith('assets/'))
            and Path(name).suffix.lower() in {'.html','.htm','.xhtml'}]
        if html:
            raise ValueError('Native build contains HTML assets: '+', '.join(html))

def verify_bundle_manifest(text,code,name,min_sdk,target_sdk):
    root=ET.fromstring(text)
    ns='{http://schemas.android.com/apk/res/android}'
    if root.tag!='manifest' or root.get('package')!=APP_ID:raise ValueError('Unexpected bundle application ID.')
    for key,value in [('versionCode',code),('versionName',name)]:
        if root.get(ns+key)!=str(value):raise ValueError(f'Bundle {key} does not match canonical version.')
    sdk=root.findall('uses-sdk')
    if len(sdk)!=1 or sdk[0].get(ns+'minSdkVersion')!=str(min_sdk) or sdk[0].get(ns+'targetSdkVersion')!=str(target_sdk):
        raise ValueError('Bundle SDK values do not match expected levels.')

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--version-file',type=Path,default=ROOT/'version.properties')
    kind=p.add_mutually_exclusive_group();kind.add_argument('--apk',type=Path);kind.add_argument('--aab',type=Path)
    p.add_argument('--archive-only',action='store_true',help='Verify the AAB archive layout and absence of HTML assets without bundletool.')
    p.add_argument('--application-id',default=APP_ID)
    p.add_argument('--bundletool',type=Path,help='Central build host supplied bundletool JAR');p.add_argument('--aapt2',type=Path)
    p.add_argument('--min-sdk',type=int);p.add_argument('--target-sdk',type=int)
    args=p.parse_args()
    try:
        code,name=version(args.version_file)
        if args.archive_only and not args.aab:
            raise ValueError('--archive-only requires --aab.')
        if args.apk:
            if not args.aapt2 or args.min_sdk is None or args.target_sdk is None:raise ValueError('APK verification requires aapt2, min SDK and target SDK.')
            text=subprocess.run([str(args.aapt2),'dump','badging',str(args.apk)],check=True,capture_output=True,text=True).stdout
            verify_badging(text,code,name,args.min_sdk,args.target_sdk,args.application_id);verify_native_archive(args.apk)
            print(f'PASS packaged {args.application_id} {name} ({code}); SDKs verified, no HTML assets.')
        elif args.aab:
            verify_native_archive(args.aab,bundle=True)
            if args.archive_only:
                print('PASS AAB archive layout; no HTML assets.')
                return
            if not args.bundletool or args.min_sdk is None or args.target_sdk is None:raise ValueError('AAB verification requires bundletool JAR, min SDK and target SDK.')
            command=['java','-jar',str(args.bundletool)]
            subprocess.run([*command,'validate',f'--bundle={args.aab}'],check=True,capture_output=True,text=True)
            xml=subprocess.run([*command,'dump','manifest',f'--bundle={args.aab}','--module=base'],check=True,capture_output=True,text=True).stdout
            verify_bundle_manifest(xml,code,name,args.min_sdk,args.target_sdk)
            print(f'PASS AAB {APP_ID} {name} ({code}); SDKs verified, no HTML assets.')
        else: print(f'{code} {name}')
    except (ValueError,OSError,ET.ParseError,zipfile.BadZipFile,subprocess.CalledProcessError) as exc:p.exit(1,f'{exc}\n')
if __name__=='__main__':main()
