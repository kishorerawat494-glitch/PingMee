#!/usr/bin/env python3
"""Rebase a reviewed preview overlay onto a merged Android bundle, fail on overlap.
Writes a new review directory only. Does not update production or approve UI changes.
"""
import argparse, difflib, hashlib, importlib.util, json, os, tempfile
from pathlib import Path

TOOLS = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location('preview', TOOLS/'design-preview.py')
preview = importlib.util.module_from_spec(spec); spec.loader.exec_module(preview)

def digest(b): return hashlib.sha256(b).hexdigest()

def rebase(old, new, overlay):
    preview.render(old, overlay)  # verify entire historical base and overlay first
    if old == new: return overlay, preview.render(old, overlay)
    a = old.decode('utf-8').splitlines(keepends=True)
    b = new.decode('utf-8').splitlines(keepends=True)
    blocks = difflib.SequenceMatcher(None, a, b, autojunk=False).get_matching_blocks()
    result = []
    for i, op in enumerate(overlay['edits'], 1):
        s, e = op['start'], op['end']
        # Require one unchanged adjacent line on either side when available;
        # an insertion at the same boundary or edits adjacent to an overlay conflict.
        lo, hi = max(0, s-1), min(len(a), e+1)
        matches = [m for m in blocks if m.size and m.a <= lo and hi <= m.a+m.size]
        if len(matches) != 1:
            raise ValueError(f'Overlay edit {i} overlaps or touches merged Android changes ({s}:{e}); owner review required.')
        m = matches[0]; shift = m.b-m.a
        ns, ne = s+shift, e+shift
        if (s == 0 and ns != 0) or (e == len(a) and ne != len(b)):
            raise ValueError(f'Overlay edit {i} conflicts at file boundary.')
        # Repeated context cannot identify which copy was intended safely.
        while True:
            context = a[lo:hi]
            if context and sum(b[k:k+len(context)] == context for k in range(len(b)-len(context)+1)) == 1: break
            next_lo, next_hi = max(m.a, lo-1), min(m.a+m.size, hi+1)
            if (next_lo,next_hi)==(lo,hi):
                raise ValueError(f'Overlay edit {i} has ambiguous context; owner review required.')
            lo,hi=next_lo,next_hi
        if digest(''.join(b[ns:ne]).encode()) != op['before_sha256']:
            raise ValueError(f'Overlay edit {i} preimage changed.')
        result.append({**op, 'start':ns,'end':ne})
    lines = b.copy()
    previous = len(b)
    for op in reversed(result):
        s,e=op['start'],op['end']
        if not 0 <= s <= e <= previous: raise ValueError('Rebased edits overlap or are unordered.')
        lines[s:e]=op['replacement']; previous=s
    design=''.join(lines).encode()
    candidate={**overlay,'android_sha256':digest(new),'design_sha256':digest(design),'edits':result}
    if preview.render(new,candidate)!=design: raise ValueError('Rebase integrity failed.')
    return candidate, design

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--old-base',required=True,type=Path);p.add_argument('--new-base',required=True,type=Path)
    p.add_argument('--overlay',required=True,type=Path);p.add_argument('--output-dir',required=True,type=Path)
    args=p.parse_args(); dest=args.output_dir.resolve()
    try:
        if dest.exists() or dest.is_relative_to(preview.PROJECT.resolve()):
            raise ValueError('Use a new staging directory outside the project.')
        candidate,design=rebase(args.old_base.read_bytes(),args.new_base.read_bytes(),json.loads(args.overlay.read_text()))
        dest.parent.mkdir(parents=True,exist_ok=True)
        with tempfile.TemporaryDirectory(dir=dest.parent) as tmp:
            stage=Path(tmp)/'candidate';stage.mkdir()
            (stage/'design-preview-overlay.json').write_text(json.dumps(candidate,ensure_ascii=False,indent=2)+'\n')
            (stage/'PingMee.html').write_bytes(design)
            (stage/'REVIEW_REQUIRED.txt').write_text('Mechanical rebase only. Review and regenerate reconciliation ledger before integration.\n')
            # mkdir is a no-clobber reservation; rename only our newly created empty dir.
            dest.mkdir(); os.replace(stage,dest)
        print(f'Rebased {len(candidate["edits"])} edits into {dest}; review required.')
    except (OSError,ValueError,KeyError,TypeError) as exc:p.exit(1,f'{exc}\n')
if __name__=='__main__':main()
