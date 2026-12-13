(() => {
  const key = 'pingmee.site-theme';
  const themes = ['system', 'light', 'night'];
  const root = document.documentElement;
  const prefersDark = window.matchMedia('(prefers-color-scheme: dark)');
  let theme = 'system';
  try {
    const saved = localStorage.getItem(key);
    if (themes.includes(saved)) theme = saved;
  } catch {}
  const darkNow = () => theme === 'night' || (theme === 'system' && prefersDark.matches);
  let control;
  function apply() {
    if (theme === 'system') delete root.dataset.theme;
    else root.dataset.theme = theme;
    const meta = document.querySelector('meta[name="theme-color"]');
    if (meta) meta.content = darkNow() ? '#181527' : '#f7f6ff';
    if (control) {
      const dark = darkNow();
      control.setAttribute('aria-checked', String(dark));
      control.title = dark ? 'Switch to Day mode' : 'Switch to Night mode';
    }
  }
  function setTheme(value) {
    theme = value;
    try { localStorage.setItem(key, theme); } catch {}
    apply();
  }
  apply();
  prefersDark.addEventListener?.('change', apply);
  function bindThemeSwitch() {
    control = document.querySelector('[data-theme-switch]');
    if (!control) return;
    apply();
    control.hidden = false;
    control.addEventListener('click', () => setTheme(darkNow() ? 'light' : 'night'));
    window.addEventListener('storage', event => {
      if (event.key !== key || (event.newValue !== null && !themes.includes(event.newValue))) return;
      theme = event.newValue || 'system';
      apply();
    });
  }
  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', bindThemeSwitch, {once: true});
  } else {
    bindThemeSwitch();
  }
})();
