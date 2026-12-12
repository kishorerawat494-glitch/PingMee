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
  let control, reset, settings, trigger;
  function apply() {
    if (theme === 'system') delete root.dataset.theme;
    else root.dataset.theme = theme;
    const meta = document.querySelector('meta[name="theme-color"]');
    if (meta) meta.content = darkNow() ? '#181527' : '#f7f6ff';
    control?.setAttribute('aria-checked', String(darkNow()));
    reset?.setAttribute('aria-pressed', String(theme === 'system'));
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
    settings = document.querySelector('[data-theme-options]');
    trigger = settings?.querySelector('summary');
    if (!control || !reset || !settings || !trigger) return;
    document.querySelector('[data-theme-actions]').hidden = false;
    apply();
    control.addEventListener('click', () => {
      settings.open = false;
      setTheme(darkNow() ? 'light' : 'night');
    });
    reset.addEventListener('click', () => {
      setTheme('system');
      settings.open = false;
      control.focus();
    });
    document.addEventListener('click', event => {
      if (settings.open && !settings.contains(event.target)) settings.open = false;
    });
    document.addEventListener('keydown', event => {
      if (event.key !== 'Escape' || !settings.open) return;
      settings.open = false;
      trigger.focus();
    });
    window.addEventListener('storage', event => {
      if (event.key !== key || (event.newValue !== null && !themes.includes(event.newValue))) return;
      theme = event.newValue || 'system';
      apply();
    });
  });
})();
