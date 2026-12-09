#!/usr/bin/env python3
"""Reproduce the isolated design-review HTML from a verified Android bundle.

This overlay is deliberately not an Android asset. Rebase it explicitly after
any change to the Android bundle; never silently restore stale production code.
"""
import argparse
import difflib
import hashlib
import json
import os
from pathlib import Path
import tempfile

ROOT = Path(__file__).resolve().parents[1]
PROJECT = ROOT.parent
ASSET = ROOT / 'app/src/main/assets/interface.html'
OVERLAY = ROOT / 'tools/design-preview-overlay.json'
DESIGN = PROJECT / 'PingMee.html'

def digest(data):
    return hashlib.sha256(data).hexdigest()

def render(base, overlay):
    if digest(base) != overlay['android_sha256']:
        raise ValueError('Android bundle changed; review and rebase design overlay before export.')
    if overlay.get('mode') == 'canonical':
        if overlay['edits'] or overlay['design_sha256'] != digest(base):
            raise ValueError('Canonical preview must contain zero edits and identical hashes.')
        return base
    lines = base.decode('utf-8').splitlines(keepends=True)
    previous = len(lines)
    for op in reversed(overlay['edits']):
        start, end = op['start'], op['end']
        if not 0 <= start <= end <= previous:
            raise ValueError('Invalid or overlapping design overlay range.')
        if digest(''.join(lines[start:end]).encode()) != op['before_sha256']:
            raise ValueError(f'Overlay preimage mismatch at {start}:{end}')
        lines[start:end] = op['replacement']
        previous = start
    output = ''.join(lines).encode()
    if digest(output) != overlay['design_sha256'] or b'window.pingmeeDesign=' not in output:
        raise ValueError('Design preview integrity check failed.')
    return output

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument('--check', action='store_true')
    mode.add_argument('--output', type=Path)
    mode.add_argument('--capture-manifest', type=Path, help='Capture a new review-only overlay after explicit owner approval; never overwrite an existing manifest.')
    args = parser.parse_args()
    try:
        if args.capture_manifest:
            target = args.capture_manifest.resolve()
            if target.exists() or target.is_relative_to((ROOT/'app').resolve()) or target in (DESIGN.resolve(), OVERLAY.resolve()):
                raise ValueError('Capture to a new staging path only; existing overlay/master is protected.')
            base, design = ASSET.read_bytes(), DESIGN.read_bytes()
            a = base.decode().splitlines(keepends=True)
            b = design.decode().splitlines(keepends=True)
            ops = [{'start': i, 'end': j, 'before_sha256': digest(''.join(a[i:j]).encode()), 'replacement': b[k:l]}
                   for tag, i, j, k, l in difflib.SequenceMatcher(None, a, b, autojunk=False).get_opcodes() if tag != 'equal']
            candidate = {'schema': 1, 'android_sha256': digest(base), 'design_sha256': digest(design),
                         'purpose': 'Design-review mock and UI overlay; never package as production asset. Owner review required for rebase.', 'edits': ops}
            if render(base, candidate) != design: raise ValueError('Capture parity failure.')
            target.parent.mkdir(parents=True, exist_ok=True)
            with target.open('x', encoding='utf-8') as f: f.write(json.dumps(candidate, ensure_ascii=False, indent=2)+'\n')
            print(f'Captured {len(ops)} overlay operations for review.')
            return
        output = render(ASSET.read_bytes(), json.loads(OVERLAY.read_text()))
        if args.check:
            if DESIGN.read_bytes() != output:
                raise ValueError('Root design-review HTML differs from the approved overlay.')
            print('Design preview parity OK:', digest(output))
            return
        dest = args.output.resolve()
        if dest in (ASSET.resolve(), DESIGN.resolve()) or dest.is_relative_to((ROOT/'app').resolve()):
            raise ValueError('Export only to an isolated review location, not the master root or Android app.')
        dest.parent.mkdir(parents=True, exist_ok=True)
        with tempfile.NamedTemporaryFile(dir=dest.parent, delete=False) as f:
            tmp = Path(f.name)
            try:
                f.write(output); f.flush(); os.fsync(f.fileno())
                os.replace(tmp, dest)
            finally:
                tmp.unlink(missing_ok=True)
        print('Design preview exported:', digest(output))
    except (OSError, ValueError, KeyError, TypeError) as exc:
        parser.exit(1, f'{exc}\n')

if __name__ == '__main__':
    main()
