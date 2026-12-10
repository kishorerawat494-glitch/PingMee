#!/usr/bin/env python3
"""AAB structure/manifest tests using synthetic fixtures; no actual bundletool execution."""
from pathlib import Path
import importlib.util,tempfile,zipfile,warnings
T=Path(__file__).resolve().parent
spec=importlib.util.spec_from_file_location('package',T/'verify-package.py');m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)
n=0
def check(ok,label):
    global n
    if not ok:raise AssertionError(label)
    n+=1;print('PASS',label)
def reject(fn,label):
    try:fn()
    except ValueError:check(True,label)
    else:check(False,label)
manifest='<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.pingmee.app" android:versionCode="100" android:versionName="0.13.71"><uses-sdk android:minSdkVersion="26" android:targetSdkVersion="36"/></manifest>'
def verify(xml):return m.verify_bundle_manifest(xml,'100','0.13.71',26,36)
check(verify(manifest) is None,'canonical AAB manifest accepted')
for a,b,label in [('com.pingmee.app','com.other.app','wrong application ID'),('versionCode="100"','versionCode="99"','wrong build code'),('0.13.71','0.13.70','wrong version name'),('minSdkVersion="26"','minSdkVersion="24"','wrong minimum SDK'),('targetSdkVersion="36"','targetSdkVersion="35"','wrong target SDK'),('</manifest>','<uses-sdk/></manifest>','duplicate uses-sdk')]:reject(lambda:verify(manifest.replace(a,b)),label)
with tempfile.TemporaryDirectory() as d:
    p=Path(d);a=p/'fixture.aab'
    files=[('base/manifest/AndroidManifest.xml',b'synthetic'),('base/assets/ui-chime.wav',b'audio'),('BundleConfig.pb',b'synthetic')]
    def archive(entries):
        with warnings.catch_warnings():
            warnings.simplefilter('ignore',UserWarning)
            with zipfile.ZipFile(a,'w') as z:
                for name,data in entries:z.writestr(name,data)
    archive(files);check(m.verify_native_archive(a,bundle=True) is None,'native base AAB layout accepted')
    for entries,label in [(files[:2],'missing BundleConfig'),(files+files[2:],'duplicate BundleConfig'),
                          (files[1:],'missing base manifest'),(files+files[:1],'duplicate base manifest'),
                          (files+[('base/assets/interface.html',b'legacy')],'legacy WebView interface'),
                          (files+[('feature/assets/local/help.htm',b'legacy')],'HTML in a feature module')]:
        archive(entries);reject(lambda:m.verify_native_archive(a,bundle=True),label)
print(f'{n}/{n} AAB fixture assertions passed.')
