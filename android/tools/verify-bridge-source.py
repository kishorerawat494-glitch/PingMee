#!/usr/bin/env python3
"""Static cross-language source gate; not a replacement for Android/WebView tests."""
import argparse, re, subprocess, tempfile
from html.parser import HTMLParser
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
SOURCE=ROOT/'app/src/main/assets_src'
JAVA=ROOT/'app/src/main/java/com/pingmee/app/feature/home/MainActivity.java'
ASSET=ROOT/'app/src/main/assets/interface.html'
NATIVE=re.compile(r'@JavascriptInterface\s+public\s+[\w.<>\[\]]+\s+(\w+)\s*\(')
CALL=re.compile(r'\bRemindNative\s*(?:\?\.|\.)\s*(\w+)')
PREVIEW_RESET="if(btn.id==='resetPreview'&&isPreview){RemindNative.reset();pull();render();}"

class Scripts(HTMLParser):
    def __init__(self): super().__init__(convert_charrefs=False);self.scripts=[];self.active=False
    def handle_starttag(self,tag,attrs):
        if tag=='script':
            if self.active or dict(attrs).get('src') is not None or any(k=='src' for k,v in attrs): raise ValueError('External or nested script in offline bundle')
            self.scripts.append('');self.active=True
    def handle_endtag(self,tag):
        if tag=='script':self.active=False
    def handle_data(self,data):
        if self.active:self.scripts[-1]+=data

def inspect_bridge(sources,java):
    native=NATIVE.findall(java)
    if len(native)!=len(set(native)): raise ValueError('Duplicate annotated native bridge names')
    calls=set()
    for name,source in sources.items():
        if name=='js/core/events.js': source=source.replace(PREVIEW_RESET,'',1)
        if re.search(r'\bRemindNative\s*(?:\?\.)?\s*\[',source):raise ValueError(f'Dynamic native bridge access requires review: {name}')
        missing=set(CALL.findall(source))-set(native)
        if missing:raise ValueError(f'{name}: unimplemented native bridge references {sorted(missing)}')
        calls.update(CALL.findall(source))
    return len(calls),len(native)

def check_script(html,node='node',expected=1):
    p=Scripts();p.feed(html);p.close()
    if p.active or len(p.scripts)!=expected:raise ValueError(f'Expected {expected} complete inline scripts; got {len(p.scripts)}')
    with tempfile.TemporaryDirectory() as d:
        for i,script in enumerate(p.scripts):
            path=Path(d)/f'script-{i}.js';path.write_text(script,encoding='utf-8')
            proc=subprocess.run([node,'--check',str(path)],capture_output=True,text=True)
            if proc.returncode:raise ValueError(f'Inline script {i+1} syntax failure: {proc.stderr[:2000]}')
    return len(p.scripts)

def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--node',default='node');args=p.parse_args()
    try:
        sources={f.relative_to(SOURCE).as_posix():f.read_text(encoding='utf-8') for f in SOURCE.rglob('*.js')}
        count,annotated=inspect_bridge(sources,JAVA.read_text(encoding='utf-8'))
        android=check_script(ASSET.read_text(encoding='utf-8'),args.node)
        # Root review may have multiple scripts: validate each independently and concatenated to detect shared global conflicts.
        parser=Scripts();parser.feed((ROOT.parent/'PingMee.html').read_text(encoding='utf-8'));parser.close()
        if parser.active or not parser.scripts: raise ValueError('Root review has no complete script')
        # Check independently and as one classic-script sequence (all existing scripts are classic).
        check_script((ROOT.parent/'PingMee.html').read_text(encoding='utf-8'),args.node,len(parser.scripts))
        check_script('<script>'+ '\n;\n'.join(parser.scripts)+'</script>',args.node)
        print(f'PASS {count} static native bridge references match {annotated} annotated methods; preview-only reset isolated.')
        print(f'PASS whole Android inline script ({android}) and review scripts ({len(parser.scripts)}) parse with Node.')
    except (OSError,ValueError) as e:p.exit(1,f'{e}\n')
if __name__=='__main__':main()
