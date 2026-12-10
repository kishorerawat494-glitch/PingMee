#!/usr/bin/env python3
"""Synthetic fixtures verify package acceptance/rejection; not Android compilation."""
import importlib.util,pathlib,tempfile,zipfile,warnings
T=pathlib.Path(__file__).resolve().parent
spec=importlib.util.spec_from_file_location('package_verify',T/'verify-package.py');m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)
n=0
def check(ok,label):
    global n
    if not ok:raise AssertionError(label)
    n+=1;print('PASS',label)
def reject(fn,label):
    try:fn()
    except ValueError:check(True,label)
    else:check(False,label)
with tempfile.TemporaryDirectory() as d:
    p=pathlib.Path(d);v=p/'version.properties';a=p/'sample.apk'
    baseline=b'VERSION_CODE=100\nVERSION_NAME=0.13.71\n'
    v.write_bytes(baseline);check(m.version(v)==('100','0.13.71'),'valid canonical version')
    v.write_bytes(baseline.replace(b'\n',b'\r\n'));check(m.version(v)==('100','0.13.71'),'CRLF canonical version accepted')
    for raw,label in [(baseline+b'VERSION_CODE=101\n','duplicate version code'),(baseline.replace(b'100',b'0'),'zero version'),(baseline.replace(b'100',b'2100000001'),'Play version code overflow'),(baseline.replace(b'0.13.71',b'0.13.bad'),'malformed version name'),(baseline.replace(b'0.13.71',b'0.13.2147483648'),'patch overflow'),(baseline.replace(b'\n',b'\r'),'lone CR rejected')]:
        v.write_bytes(raw);reject(lambda:m.version(v),label)
    good="package: name='com.pingmee.app' versionCode='100' versionName='0.13.71'\nsdkVersion:'26'\ntargetSdkVersion:'36'\n"
    def badge(s):return m.verify_badging(s,'100','0.13.71',26,36)
    check(badge(good) is None,'matching package metadata')
    canonical=good.replace("sdkVersion:", "minSdkVersion:")
    check(badge(canonical) is None,'Build Tools 35 aapt2 minimum SDK key')
    reject(lambda:badge(canonical.replace("minSdkVersion:'26'", "minSdkVersion:'25'")),'wrong aapt2 minimum SDK')
    reject(lambda:badge(canonical + "sdkVersion:'25'\n"),'ambiguous duplicate minimum SDK')
    for bad,label in [(good.replace('com.pingmee.app','com.wrong.app'),'wrong app ID'),(good.replace("versionCode='100'","versionCode='101'"),'wrong build code'),(good.replace('0.13.71','0.13.72'),'wrong app version'),(good.replace("sdkVersion:'26'","sdkVersion:'25'"),'wrong minimum SDK'),(good.replace("targetSdkVersion:'36'","targetSdkVersion:'35'"),'wrong target SDK'),(good+good,'duplicate package badging'),(good.replace("versionCode='100'","versionCode='100' versionCode='101'"),'duplicate metadata key')]:reject(lambda:badge(bad),label)
    def archive(entries):
        with warnings.catch_warnings():
            warnings.simplefilter('ignore',UserWarning)
            with zipfile.ZipFile(a,'w') as z:
                for k,b in entries:z.writestr(k,b)
    manifest=('AndroidManifest.xml',b'synthetic manifest');asset=('assets/ui-chime.wav',b'audio')
    archive([manifest,asset]);check(m.verify_native_archive(a) is None,'single manifest and native audio accepted')
    for entries,label in [([asset],'missing manifest'),([manifest,manifest,asset],'duplicate manifest'),
                          ([manifest,('assets/interface.html',b'legacy')],'legacy WebView interface'),
                          ([manifest,('assets/ui/help.HTML',b'legacy')],'nested HTML asset'),
                          ([manifest,('assets/ui/help.xhtml',b'legacy')],'XHTML asset')]:
        archive(entries);reject(lambda:m.verify_native_archive(a),label)
print(f'{n}/{n} package verification assertions passed (synthetic fixtures).')
