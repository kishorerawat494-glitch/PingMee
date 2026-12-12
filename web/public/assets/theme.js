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
  let control, reset;
  function apply() {
    if (theme === 'system') delete root.dataset.theme;
    else root.dataset.theme = theme;
    const meta = document.querySelector('meta[name="theme-color"]');
    if (meta) meta.content = darkNow() ? '#181527' : '#f7f6ff';
    control?.setAttribute('aria-checked', String(darkNow()));
    if (reset) reset.hidden = theme === 'system';
  }
  function setTheme(value) {
    theme = value;
    try { localStorage.setItem(key, theme); } catch {}
    apply();
  }
  apply();
  prefersDark.addEventListener?.('change', apply);
  document.addEventListener('DOMContentLoaded', () => {
    control = document.querySelector('[data-theme-switch]');
    reset = document.querySelector('[data-theme-reset]');
    if (!control || !reset) return;
    document.querySelector('[data-theme-actions]').hidden = false;
    apply();
    control.addEventListener('click', () => setTheme(darkNow() ? 'light' : 'night'));
    reset.addEventListener('click', () => {setTheme('system');control.focus();});
    window.addEventListener('storage', event => {
      if (event.key !== key || (event.newValue !== null && !themes.includes(event.newValue))) return;
      theme = event.newValue || 'system';
      apply();
    });
  });
})();
