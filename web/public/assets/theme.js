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
  function apply() {
    if (theme === 'system') delete root.dataset.theme;
    else root.dataset.theme = theme;
    const meta = document.querySelector('meta[name="theme-color"]');
    const dark = theme === 'night' || (theme === 'system' && prefersDark.matches);
    if (meta) meta.content = dark ? '#181527' : '#f7f6ff';
  }
  apply();
  prefersDark.addEventListener?.('change', apply);
  document.addEventListener('DOMContentLoaded', () => {
    const control = document.querySelector('[data-theme-picker]');
    if (!control) return;
    control.value = theme;
    control.closest('label').hidden = false;
    control.addEventListener('change', () => {
      if (!themes.includes(control.value)) return;
      theme = control.value;
      try { localStorage.setItem(key, theme); } catch {}
      apply();
    });
    window.addEventListener('storage', event => {
      if (event.key !== key || (event.newValue !== null && !themes.includes(event.newValue))) return;
      theme = event.newValue || 'system';
      control.value = theme;
      apply();
    });
  });
})();
