"""Export the identical bundled Android UI for browser preview.

The HTML enables its existing browser fallback when the Android bridge is absent.
Keep demo behavior in that branch, not in a second generated copy of the UI.
"""
import argparse
from pathlib import Path
from shutil import copyfile

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("output", type=Path, help="Destination HTML file")
args = parser.parse_args()

source = Path(__file__).resolve().parents[1] / "app/src/main/assets/interface.html"
if args.output.resolve() != source.resolve():
    copyfile(source, args.output)
