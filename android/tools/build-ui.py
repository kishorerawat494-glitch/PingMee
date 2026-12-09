"""Bundle modular assets_src/ into app/src/main/assets/interface.html."""
import argparse
import os
import tempfile
from collections import Counter
from pathlib import Path

root = Path(__file__).resolve().parents[1]
src = root / "app" / "src" / "main" / "assets_src"
out = root / "app" / "src" / "main" / "assets" / "interface.html"

CSS_ORDER = [
    "css/fonts.css",
    "css/base.css",
    "css/components.css",
    "css/auth.css",
    "css/pages.css",
    "css/family.css",
    "css/features.css",
    "css/dock.css",
    "css/onboarding.css",
    "css/page-art.css",
]

JS_ORDER = [
    "js/core/i18n.js",
    "js/core/bridge.js",
    "js/pages/auth.js",
    "js/pages/family.js",
    "js/pages/profile.js",
    "js/pages/onboarding.js",
    "js/pages/home.js",
    "js/pages/planner.js",
    "js/pages/tasks.js",
    "js/pages/events.js",
    "js/pages/speak.js",
    "js/pages/quick-add.js",
    "js/features/sync.js",
    "js/features/todo.js",
    "js/features/calculator.js",
    "js/features/smart-rescheduling.js",
    "js/features/life-timeline.js",
    "js/features/productivity-state.js",
    "js/features/market-currency.js",
    "js/features/locale-ui.js",
    "js/features/timeline-ui.js",
    "js/features/widget-navigation.js",
    "js/features/expense.js",
    "js/features/notes.js",
    "js/features/timer.js",
    "js/features/habits.js",
    "js/features/tools-hub.js",
    "js/core/events.js",
    "js/pages/page-art.js",
]

def validate_inventory():
    declared = CSS_ORDER + JS_ORDER
    duplicates = sorted(k for k, n in Counter(declared).items() if n > 1)
    actual = {p.relative_to(src).as_posix() for p in src.rglob('*') if p.is_file() and p.suffix in ('.css', '.js')}
    missing = sorted(set(declared) - actual)
    unlisted = sorted(actual - set(declared))
    if duplicates or missing or unlisted:
        raise SystemExit(f"Invalid module inventory: duplicates={duplicates}, missing={missing}, unlisted={unlisted}")

validate_inventory()
head = (src / "head.html").read_text(encoding="utf-8")
body = (src / "body.html").read_text(encoding="utf-8")
css = "".join((src / rel).read_text(encoding="utf-8") for rel in CSS_ORDER)
js = "".join((src / rel).read_text(encoding="utf-8") for rel in JS_ORDER)

bundle = f"{head}<style>\n{css}</style></head>\n{body}<script>\n{js}</script></body></html>\n"
bundle_bytes = bundle.encode("utf-8")

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--check", action="store_true", help="Verify the checked-in bundle without writing")
args = parser.parse_args()

if args.check:
    if not out.is_file() or out.read_bytes() != bundle_bytes:
        parser.exit(1, f"{out.relative_to(root)} is missing or stale. Run tools/build-ui.py.\n")
    operation = "Verified"
else:
    out.parent.mkdir(parents=True, exist_ok=True)
    # Same-directory atomic replacement; leave the previous bundle intact on error.
    with tempfile.NamedTemporaryFile(dir=out.parent, prefix='.interface-', delete=False) as tmp:
        temp = Path(tmp.name)
        try:
            tmp.write(bundle_bytes)
            tmp.flush()
            os.fsync(tmp.fileno())
        except BaseException:
            temp.unlink(missing_ok=True)
            raise
    try:
        if out.exists():
            os.chmod(temp, out.stat().st_mode & 0o777)
        os.replace(temp, out)
    finally:
        temp.unlink(missing_ok=True)
    operation = "Built"

print(f"{operation} {out.relative_to(root)} ({len(bundle_bytes)} bytes) from {len(CSS_ORDER)} CSS + {len(JS_ORDER)} JS modules.")
