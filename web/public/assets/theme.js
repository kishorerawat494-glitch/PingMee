(() => {
  const key = 'pingmee.site-theme';
  const themes = ['light', 'night'];
  const root = document.documentElement;
  let theme = 'light';
  try {
    const saved = localStorage.getItem(key);
    if (themes.includes(saved)) theme = saved;
  } catch {}
  const darkNow = () => theme === 'night';
  let control;
  function apply() {
    root.dataset.theme = theme;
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
  function bindThemeSwitch() {
    control = document.querySelector('[data-theme-switch]');
    if (!control) return;
    apply();
    const slot = document.querySelector('[data-drawer-theme-slot]');
    const drawer = document.querySelector('[data-nav-drawer]');
    if (slot && drawer) {
      const narrow = matchMedia('(max-width: 356px)');
      function place(event) {
        if (event.matches) slot.append(control);
        else drawer.before(control);
      }
      place(narrow);
      narrow.addEventListener('change', place);
    }
    control.hidden = false;
    control.addEventListener('click', () => setTheme(darkNow() ? 'light' : 'night'));
    window.addEventListener('storage', event => {
      if (event.key !== key || (event.newValue !== null && !themes.includes(event.newValue))) return;
      theme = event.newValue || 'light';
      apply();
    });
  }
  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', bindThemeSwitch, {once: true});
  } else {
    bindThemeSwitch();
  }
})();

// This example never records, saves or sends data.
function bindReminderExample() {
  const sample = document.querySelector('[data-split-example]');
  if (!sample) return;
  const review = sample.querySelector('[data-split-review]');
  const status = sample.querySelector('[data-split-status]');
  const edits = [...sample.querySelectorAll('[data-split-edit]')];
  const times = [...sample.querySelectorAll('[data-split-time]')];
  const phoneTimes = [...document.querySelectorAll('[data-phone-preview-time]')];
  review.hidden = false;
  edits.forEach(el => { el.hidden = false; });
  const format = value => {
    const [hour, minute] = value.split(':').map(Number);
    return (hour % 12 || 12) + ':' + String(minute).padStart(2, '0') + (hour < 12 ? ' AM' : ' PM');
  };
  edits.forEach(el => el.querySelector('input').addEventListener('change', () => {
    status.textContent = 'Times changed. Review the example again.';
  }));
  review.addEventListener('click', () => {
    const inputs = edits.map(el => el.querySelector('input'));
    const missing = inputs.find(input => !input.value || !input.validity.valid);
    if (missing) {
      status.textContent = 'Enter a time for both reminders.';
      missing.focus();
      return;
    }
    inputs.forEach((input, index) => {
      const time = 'Tomorrow · ' + format(input.value);
      times[index].textContent = time;
      if (phoneTimes[index]) phoneTimes[index].textContent = time;
    });
    status.textContent = 'Example times confirmed. No alarms were set.';
  });
}
document.addEventListener('DOMContentLoaded', bindReminderExample, {once:true});

function bindFaqSearch() {
  const search = document.querySelector('[data-faq-search]');
  if (!search) return;
  const input = search.querySelector('input');
  const status = search.querySelector('[data-faq-status]');
  const items = [...search.parentElement.querySelectorAll(':scope > details.faq')];
  if (!input || !status || !items.length) return;
  const normalize = value => value.normalize('NFKC').toLocaleLowerCase('en').trim();
  const indexed = items.map(item => [item, normalize(item.textContent)]);
  function filter() {
    const words = normalize(input.value).split(/\s+/).filter(Boolean);
    let count = 0;
    for (const [item, text] of indexed) {
      const matches = words.every(word => text.includes(word));
      item.hidden = !matches;
      if (matches) count++;
    }
    status.textContent = !words.length ? 'Showing all ' + count + ' questions.'
      : count ? count + (count === 1 ? ' question found.' : ' questions found.')
        : 'No matching questions. Try a different word or clear the search.';
  }
  input.addEventListener('input', filter);
  window.addEventListener('pageshow', filter);
  search.hidden = false;
  filter();
}
document.addEventListener('DOMContentLoaded', bindFaqSearch, {once:true});
