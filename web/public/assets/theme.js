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
      control.title = window.pingmeeLocale?.message(dark?'switchDay':'switchNight') ?? (dark?'Switch to Day mode':'Switch to Night mode');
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
    control.hidden = false;
    window.addEventListener('pingmee:locale', apply);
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
  const toggle=sample.querySelector('[data-split-edit-toggle]');
  const review=sample.querySelector('[data-split-review]');
  const status=sample.querySelector('[data-split-status]');
  const edits=[...sample.querySelectorAll('[data-split-edit]')];
  const times=[...sample.querySelectorAll('[data-split-time]')];
  const originals=times.map(el=>el.textContent);
  const inputs=edits.map(el=>el.querySelector('input'));
  let shown=false,confirmed=null,current='splitNotice';
  const labels={splitNotice:status.textContent,timesChanged:'Times changed. Review the example again.',bothTimes:'Enter a time for both reminders.',timesConfirmed:'Example times confirmed. No alarms were set.'};
  const paint=()=>{
    const locale=window.pingmeeLocale;
    status.textContent=locale?.message(current)??labels[current];
    times.forEach((el,i)=>{
      if(!locale&&!confirmed){el.textContent=originals[i];return;}
      if(!confirmed){el.textContent=locale.message(i?'tomorrowWifi':'tomorrowInvoice');return;}
      const [hour,minute]=confirmed[i].split(':').map(Number);
      const time=new Intl.DateTimeFormat(locale?.code??'en',{hour:'numeric',minute:'2-digit',hour12:true,timeZone:'UTC'}).format(Date.UTC(2026,0,1,hour,minute));
      const day=locale?.message('tomorrow')??'Tomorrow';
      el.textContent=locale?.message('timeFormat',{day,time})??(day+' · '+time);
    });
  };
  toggle.hidden=false;
  toggle.addEventListener('click',()=>{
   shown=!shown;
   toggle.setAttribute('aria-expanded',String(shown));
   review.hidden=!shown;
   edits.forEach(el=>{el.hidden=!shown;});
  });
  inputs.forEach(input=>input.addEventListener('change',()=>{current='timesChanged';paint();}));
  review.addEventListener('click',()=>{
   const missing=inputs.find(input=>!input.value||!input.validity.valid);
   if(missing){current='bothTimes';paint();missing.focus();return;}
   confirmed=inputs.map(input=>input.value);current='timesConfirmed';paint();
  });
  window.addEventListener('pingmee:locale',paint);paint();
}
document.addEventListener('DOMContentLoaded',bindReminderExample,{once:true});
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
    const locale=window.pingmeeLocale;
    if(locale){const n=new Intl.NumberFormat(locale.code).format(count);status.textContent=locale.message(!words.length?'faqAll':count===1?'faqOne':count?'faqMany':'faqNone',{count:n});return;}
    status.textContent = !words.length ? 'Showing all ' + count + ' questions.'
      : count ? count + (count === 1 ? ' question found.' : ' questions found.')
        : 'No matching questions. Try a different word or clear the search.';
  }
  input.addEventListener('input', filter);
  window.addEventListener('pageshow', filter);
  window.addEventListener('pingmee:locale',filter);
  search.hidden = false;
  filter();
}
document.addEventListener('DOMContentLoaded', bindFaqSearch, {once:true});
