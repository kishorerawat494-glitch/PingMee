"""Export the bundled Android UI for browser preview.

The HTML enables its existing browser fallback when the Android bridge is absent.
Use a separate output path for this basic preview. The design review preview
at the project root also provides its own sample data and screen routes.
"""
import argparse
from pathlib import Path
import subprocess
import sys
import os
import tempfile

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("output", type=Path, help="Destination HTML file")
args = parser.parse_args()

android_root = Path(__file__).resolve().parents[1]
source = android_root / "app/src/main/assets/interface.html"
design_preview = android_root.parent / "PingMee.html"
output = args.output.resolve()

if output == design_preview.resolve() or (
    output.is_file() and b"window.pingmeeDesign" in output.read_bytes()
):
    parser.error("The design review preview has its own screen routes. Choose a different output path.")
if output == source.resolve():
    parser.error("Choose an output other than the packaged Android bundle.")
subprocess.run([sys.executable, str(android_root / 'tools/build-ui.py'), '--check'], check=True)
output.parent.mkdir(parents=True, exist_ok=True)
with tempfile.NamedTemporaryFile(dir=output.parent, prefix='.preview-', delete=False) as tmp:
    temp = Path(tmp.name)
    try:
        tmp.write(source.read_bytes())
        tmp.flush()
        os.fsync(tmp.fileno())
    except BaseException:
        temp.unlink(missing_ok=True)
        raise
try:
    if output.exists():
        os.chmod(temp, output.stat().st_mode & 0o777)
    os.replace(temp, output)
finally:
    temp.unlink(missing_ok=True)
