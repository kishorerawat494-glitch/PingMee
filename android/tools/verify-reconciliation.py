#!/usr/bin/env python3
"""Verify every browser/Android difference is an explicitly tracked overlay edit.
No preview-only JavaScript or CSS is installed into Android production assets.
"""
import argparse, ast, csv, hashlib, importlib.util, json
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'app/src/main/assets_src'
TOOLS = ROOT / 'tools'
LEDGER = TOOLS / 'reconciliation-ledger.json'

def sha(b): return hashlib.sha256(b).hexdigest()
def load_preview():
    spec = importlib.util.spec_from_file_location('design_preview', TOOLS/'design-preview.py')
    mod = importlib.util.module_from_spec(spec); spec.loader.exec_module(mod); return mod

def module_ranges():
    tree = ast.parse((TOOLS/'build-ui.py').read_text())
    orders = {n.targets[0].id: ast.literal_eval(n.value) for n in tree.body
              if isinstance(n, ast.Assign) and isinstance(n.targets[0], ast.Name)
              and n.targets[0].id in ('CSS_ORDER','JS_ORDER')}
    parts = [('head', (SRC/'head.html').read_text()+'<style>\n')]
    parts += [(n,(SRC/n).read_text()) for n in orders['CSS_ORDER']]
    parts += [('body', '</style></head>\n'+(SRC/'body.html').read_text()+'<script>\n')]
    parts += [(n,(SRC/n).read_text()) for n in orders['JS_ORDER']]
    parts += [('tail','</script></body></html>\n')]
    pos=0; regions=[]
    for name, content in parts:
        if not content.endswith('\n'): raise ValueError(f'Unaligned module boundary: {name}')
        end=pos+len(content.splitlines(keepends=True)); regions.append((name,pos,end,sha(content.encode())))
        pos=end
    return regions, ''.join(content for _,content in parts).encode()

def inspect():
    preview=load_preview(); base=preview.ASSET.read_bytes(); design=preview.DESIGN.read_bytes()
    overlay=json.loads(preview.OVERLAY.read_text())
    regions, bundled=module_ranges()
    if bundled!=base: raise ValueError('assets_src does not reproduce interface.html')
    if preview.render(base,overlay)!=design: raise ValueError('Root design parity failed')
    records=[]
    for i,op in enumerate(overlay['edits'],1):
        a,b=op['start'],op['end']
        names=[n for n,s,e,_ in regions if (a<e and b>s) or (a==b and s<=a<e)]
        if len(names)!=1: raise ValueError(f'Edit {i}: ambiguous module ownership {names}')
        records.append({'edit':i,'module':names[0],'start':a,'end':b,
                        'before_sha256':op['before_sha256'],
                        'replacement_sha256':sha(''.join(op['replacement']).encode())})
    return {'schema':1,'android_sha256':sha(base),'root_sha256':sha(design),
            'modules':[{'module':n,'source_sha256':h} for n,_,_,h in regions], 'edits':records}

def check(ledger):
    observed=inspect()
    for key in observed:
        if ledger.get(key)!=observed[key]: raise ValueError(f'Stale or tampered reconciliation ledger: {key}')
    changed={e['module'] for e in observed['edits']}
    dispositions=ledger['dispositions']
    if set(dispositions)!=changed: raise ValueError('Missing or extra module disposition')
    for module,item in dispositions.items():
        if item.get('production')!='retain Android source' or item.get('preview')!='isolated overlay':
            raise ValueError(f'Unsafe platform disposition: {module}')
        if not item.get('reason') or item.get('owner_acceptance') not in ('pending','not required for build-only isolation'):
            raise ValueError(f'Missing disposition rationale/acceptance: {module}')
    return len(changed-{'head','body','tail'}),len(observed['edits'])

def main():
    p=argparse.ArgumentParser(description=__doc__); p.add_argument('--ledger',type=Path,default=LEDGER)
    p.add_argument('--candidate-ledger',type=Path,help='Write fresh hashes for a reviewed isolated source/preview pair; never overwrite existing files.')
    args=p.parse_args()
    try:
        previous=json.loads(args.ledger.read_text())
        if args.candidate_ledger:
            dest=args.candidate_ledger.resolve()
            if dest.exists() or dest.is_relative_to(ROOT.parent.resolve()):
                raise ValueError('Choose a new ledger path outside the project.')
            observed=inspect()
            changed={e['module'] for e in observed['edits']}
            if set(previous['dispositions'])!=changed:
                raise ValueError('Module ownership changed; review dispositions before regenerating ledger.')
            candidate={**previous,**observed}
            check(candidate)
            with dest.open('x',encoding='utf-8') as f: json.dump(candidate,f,ensure_ascii=False,indent=2); f.write('\n')
            print('Candidate ledger created; review before integration.'); return
        count,edits=check(previous)
        print(f'PASS {count} changed modules, {edits} exact overlay edits; Android source retained, review preview reproduced.')
        print('Semantic workstream approval remains separate from build-only reconciliation.')
    except (OSError,ValueError,KeyError,TypeError) as e: p.exit(1,f'{e}\n')
if __name__=='__main__': main()
