#!/usr/bin/env python3
"""Regression tests for the new static cross-language and script gates."""
import importlib.util
from pathlib import Path
T=Path(__file__).resolve().parent
spec=importlib.util.spec_from_file_location('bridge',T/'verify-bridge-source.py');m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)
java='@JavascriptInterface public void foo(){}\n@JavascriptInterface public String bar(int n){}'
count=0
def check(ok,name):
    global count
    if not ok:raise AssertionError(name)
    count+=1;print('PASS',name)
def reject(fn,name):
    try:fn()
    except ValueError:check(True,name)
    else:check(False,name)
check(m.inspect_bridge({'feature.js':'RemindNative.foo(); window.RemindNative?.bar?.(1)'},java)==(2,2),'direct and optional bridge methods match')
reject(lambda:m.inspect_bridge({'feature.js':'RemindNative.missing()'},java),'missing direct bridge method rejected')
reject(lambda:m.inspect_bridge({'feature.js':'RemindNative?.missing?.()'},java),'missing optional bridge method rejected')
reject(lambda:m.inspect_bridge({'feature.js':'RemindNative[method]()'},java),'dynamic access requires review')
reject(lambda:m.inspect_bridge({'feature.js':'RemindNative.foo()'},java+java),'duplicate annotated methods rejected')
check(m.inspect_bridge({'js/core/events.js':m.PREVIEW_RESET},java)==(0,2),'exact guarded preview reset is exempt')
reject(lambda:m.inspect_bridge({'feature.js':m.PREVIEW_RESET},java),'preview-only exemption cannot leak to another module')
reject(lambda:m.inspect_bridge({'js/core/events.js':'RemindNative.reset()'},java),'unguarded preview reset rejected')
check(m.check_script('<script>const a=1; console.log(a)</script>')==1,'valid inline bundle parses')
reject(lambda:m.check_script('<script>const a=1; const a=2;</script>'),'duplicate lexical declaration rejected')
reject(lambda:m.check_script('<script>function bad( {</script>'),'invalid syntax rejected')
reject(lambda:m.check_script('<script src="external.js"></script>'),'external script rejected')
reject(lambda:m.check_script('<script>let a=1;</script><script>let b=2;</script>'),'unexpected duplicate script rejected')
reject(lambda:m.check_script('<script>let a=1;'),'incomplete script rejected')
print(f'{count}/{count} bridge/source regression assertions passed.')
