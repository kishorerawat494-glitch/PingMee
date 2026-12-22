import { storyPose, storyProgress } from './scroll-timeline.mjs';

const copy = (key, fallback) => window.pingmeeLocale?.message(key) ?? fallback;
const el = (tag, cls, text) => {
  const node = document.createElement(tag);
  if (cls) node.className = cls;
  if (text != null) node.textContent = text;
  return node;
};
const localized = (tag, cls, key, fallback) => {
  const node = el(tag, cls, copy(key, fallback));
  node.dataset.pmKey = key;
  node.dataset.pmFallback = fallback;
  return node;
};

function buildMicGlyph() {
  const wrap = el('div', 'pm-css-mic');
  wrap.setAttribute('aria-hidden', 'true');
  const cap = el('span', 'pm-css-mic-cap');
  const arc = el('span', 'pm-css-mic-arc');
  const stem = el('span', 'pm-css-mic-stem');
  wrap.append(cap, arc, stem);
  return wrap;
}

function buildScreen(index) {
  const pane = el('div', `pm-css-screen pm-css-screen-${index}`);
  const status = el('div', 'pm-css-status');
  status.append(el('span', 'pm-css-time', index === 2 ? '9:00' : '8:42'), el('span', 'pm-css-notch'));
  const brand = el('div', 'pm-css-brand', 'PingMee');
  const eyebrowKeys = ['motionSpeak', 'motionReminder', 'motionTomorrow'];
  const eyebrowFallbacks = ['SPEAK', 'REMINDER', 'TOMORROW MORNING'];
  const eyebrow = localized('div', 'pm-css-eyebrow', eyebrowKeys[index], eyebrowFallbacks[index]);
  pane.append(status, brand, eyebrow);

  if (index === 0) {
    pane.append(localized('div', 'pm-css-heading', 'motionPrompt', 'What\u2019s on your mind?'));
    const card = el('div', 'pm-css-card');
    card.append(
      localized('div', 'pm-css-quote', 'motionQuote1', '\u201cRemind me to call Dad'),
      localized('div', 'pm-css-quote', 'motionQuote2', 'tomorrow at nine.\u201d'),
    );
    const wave = el('div', 'pm-css-wave');
    wave.setAttribute('aria-hidden', 'true');
    for (let i = 0; i < 15; i++) {
      const bar = el('span', i % 3 === 0 ? 'pm-css-bar is-accent' : 'pm-css-bar');
      const pct = Math.round(24 + 68 * ((1 + Math.sin(i * 1.9)) * Math.sin(((i + 1) * Math.PI) / 16)) / 2);
      bar.style.height = `${pct}%`;
      wave.append(bar);
    }
    pane.append(card, wave, buildMicGlyph());
  } else if (index === 1) {
    pane.append(localized('div', 'pm-css-heading', 'motionReview', 'Review reminder'));
    const card = el('div', 'pm-css-card pm-css-card-review');
    card.append(
      localized('div', 'pm-css-card-title', 'callDad', 'Call Dad'),
      localized('div', 'pm-css-card-time', 'tomorrowNine', 'Tomorrow \u00b7 9:00 AM'),
      localized('div', 'pm-css-card-meta', 'motionCheck', 'Check the time before saving.'),
    );
    const cta = localized('div', 'pm-css-cta', 'motionSave', 'Save reminder');
    pane.append(card, cta);
  } else {
    pane.append(
      el('div', 'pm-css-big-clock', '9:00'),
      localized('div', 'pm-css-due-sub', 'motionDue', 'It\u2019s time for your reminder.'),
    );
    const card = el('div', 'pm-css-card pm-css-card-alert');
    card.append(
      el('div', 'pm-css-eyebrow', 'PINGMEE'),
      localized('div', 'pm-css-card-title', 'callDad', 'Call Dad'),
      localized('div', 'pm-css-card-meta', 'motionScheduled', 'Scheduled for 9:00 AM'),
    );
    pane.append(card);
  }

  pane.append(el('span', 'pm-css-home-bar'));
  return pane;
}

export function mountCssStage({ host, section, sticky, onScene = () => {}, onFallback = () => {} }) {
  let frame = 0;
  let observer = null;
  let resize = null;
  let visible = false;
  let stopped = false;
  let active = -1;
  let progress = 0;

  const wrapper = el('div', 'pm-css-stage');
  wrapper.setAttribute('aria-hidden', 'true');
  const shadow = el('div', 'pm-css-shadow');
  const phone = el('div', 'pm-css-phone');
  const back = el('div', 'pm-css-depth');
  const bezel = el('div', 'pm-css-bezel');
  const screens = [0, 1, 2].map(buildScreen);
  bezel.append(...screens);
  phone.append(back, bezel);
  wrapper.append(shadow, phone);

  function retranslate() {
    for (const node of wrapper.querySelectorAll('[data-pm-key]')) {
      node.textContent = copy(node.dataset.pmKey, node.dataset.pmFallback);
    }
  }

  function target() {
    const rect = section.getBoundingClientRect();
    const s = sticky.getBoundingClientRect();
    const top = parseFloat(getComputedStyle(sticky).top) || 0;
    return storyProgress(rect.top, rect.height, s.height + top, top);
  }

  function draw() {
    frame = 0;
    if (stopped || !visible) return;
    const end = target();
    const delta = end - progress;
    progress = Math.abs(delta) < 0.0009 ? end : progress + delta * 0.28;
    const p = storyPose(progress);
    const rx = (p.pitch * 57.2958).toFixed(2);
    const ry = (p.yaw * 57.2958).toFixed(2);
    const rz = (-5.4 + p.yaw * 1.1).toFixed(2);
    const ty = (-p.lift * 52).toFixed(1);
    const scale = Math.min(1.06, Math.max(0.86, 7.2 / p.distance)).toFixed(4);
    phone.style.transform = `translate3d(0, ${ty}px, 0) scale(${scale}) rotateX(${rx}deg) rotateY(${ry}deg) rotateZ(${rz}deg)`;
    shadow.style.transform = `translate3d(${(p.yaw * 26).toFixed(1)}px, ${(18 - p.lift * 16).toFixed(1)}px, 0) scale(${(0.92 + (scale - 0.86) * 0.5).toFixed(3)})`;
    screens.forEach((pane, i) => {
      const w = p.weights[i];
      pane.style.opacity = w.toFixed(4);
      pane.style.visibility = w > 0.001 ? 'visible' : 'hidden';
    });
    if (p.scene !== active) {
      active = p.scene;
      onScene(active);
    }
    if (Math.abs(end - progress) > 0.0009) refresh();
  }

  function refresh() {
    if (!frame && !stopped && visible) frame = requestAnimationFrame(draw);
  }

  function cleanup() {
    if (stopped) return;
    stopped = true;
    cancelAnimationFrame(frame);
    observer?.disconnect();
    resize?.disconnect();
    window.removeEventListener('scroll', refresh);
    window.removeEventListener('resize', refresh);
    window.removeEventListener('pingmee:locale', retranslate);
    wrapper.remove();
  }

  try {
    host.append(wrapper);
    observer = new IntersectionObserver(
      ([entry]) => {
        visible = entry.isIntersecting;
        if (visible) {
          progress = target();
          refresh();
        } else if (frame) {
          cancelAnimationFrame(frame);
          frame = 0;
        }
      },
      { rootMargin: '100px' },
    );
    observer.observe(section);
    resize = new ResizeObserver(refresh);
    resize.observe(host);
    window.addEventListener('resize', refresh, { passive: true });
    window.addEventListener('scroll', refresh, { passive: true });
    window.addEventListener('pingmee:locale', retranslate);
    visible = true;
    progress = target();
    draw();
    return cleanup;
  } catch {
    cleanup();
    onFallback();
    return () => {};
  }
}
