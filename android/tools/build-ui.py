"""Bundle modular assets_src/ into app/src/main/assets/interface.html."""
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
    "css/features.css",
    "css/dock.css",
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
    "js/features/expense.js",
    "js/features/notes.js",
    "js/features/timer.js",
    "js/features/habits.js",
    "js/features/tools-hub.js",
    "js/core/events.js",
]

head = (src / "head.html").read_text(encoding="utf-8")
body = (src / "body.html").read_text(encoding="utf-8")
css = "".join((src / rel).read_text(encoding="utf-8") for rel in CSS_ORDER)
js = "".join((src / rel).read_text(encoding="utf-8") for rel in JS_ORDER)

bundle = f"{head}<style>\n{css}</style></head>\n{body}<script>\n{js}</script></body></html>\n"
out.write_text(bundle, encoding="utf-8")
print(f"Built {out.relative_to(root)} ({len(bundle)} bytes) from {len(CSS_ORDER)} CSS + {len(JS_ORDER)} JS modules.")
