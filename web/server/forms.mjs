const MAX_BODY_BYTES = 16_384;
const WRITE_TIMEOUT_MS = 8_000;
const LOCALE = /^[A-Za-z]{2,8}(?:-[A-Za-z0-9]{1,8})*$/;
const TOPICS = new Set(['support', 'waitlist', 'business', 'privacy', 'general']);
const EMAIL = /^[a-zA-Z0-9.!#$%&'*+/=?^_`{|}~-]+@[a-zA-Z0-9](?:[a-zA-Z0-9-]*[a-zA-Z0-9])?(?:\.[a-zA-Z0-9](?:[a-zA-Z0-9-]*[a-zA-Z0-9])?)+$/;
const responseHeaders = {
  'Cache-Control': 'no-store',
  'X-Content-Type-Options': 'nosniff',
};

class FormError extends Error {
  constructor(status, code, message) {
    super(message);
    this.status = status;
    this.code = code;
  }
}

function json(status, value, headers) {
  return Response.json(value, { status, headers: { ...responseHeaders, ...headers } });
}

async function readForm(request) {
  const type = request.headers.get('content-type')?.split(';', 1)[0].trim().toLowerCase();
  if (type !== 'application/json') throw new FormError(415, 'contentType', 'Send the form as JSON.');

  const length = Number(request.headers.get('content-length'));
  if (length > MAX_BODY_BYTES) throw new FormError(413, 'tooLarge', 'This submission is too large.');
  if (!request.body) throw new FormError(400, 'missingBody', 'The form data is missing.');

  const reader = request.body.getReader();
  const decoder = new TextDecoder('utf-8', { fatal: true });
  let body = '';
  let bytes = 0;
  try {
    while (true) {
      const { done, value } = await reader.read();
      if (done) break;
      bytes += value.byteLength;
      if (bytes > MAX_BODY_BYTES) {
        void reader.cancel().catch(() => {});
        throw new FormError(413, 'tooLarge', 'This submission is too large.');
      }
      body += decoder.decode(value, { stream: true });
    }
    body += decoder.decode();
    const result = JSON.parse(body);
    if (!result || typeof result !== 'object' || Array.isArray(result)) throw new Error();
    return result;
  } catch (error) {
    if (error instanceof FormError) throw error;
    throw new FormError(400, 'malformedBody', 'The form data could not be read.');
  } finally {
    reader.releaseLock();
  }
}

function localeCode(value) {
  if (value === undefined || value === null) return null;
  if (typeof value === 'string' && value.length <= 35 && LOCALE.test(value)) {
    try {
      const canonical = Intl.getCanonicalLocales(value)[0];
      if (canonical?.length <= 35) return canonical;
    } catch {
      // Reject malformed tags without limiting future registry entries.
    }
  }
  throw new FormError(400, 'invalidLocale', 'Choose a valid language.');
}

function validate(payload, kind) {
  if (payload.website !== undefined && (typeof payload.website !== 'string' || payload.website.trim() !== '')) {
    throw new FormError(400, 'honeypot', 'This submission could not be accepted.');
  }
  const email = typeof payload.email === 'string' ? payload.email.trim() : '';
  const local = email.split('@', 1)[0];
  if (email.length > 254 || local.length > 64 || !EMAIL.test(email) ||
      local.startsWith('.') || local.endsWith('.') || local.includes('..')) {
    throw new FormError(400, 'invalidEmail', 'Enter a valid email address.');
  }
  const locale = localeCode(payload.locale);
  if (kind === 'waitlist') return { email: email.toLowerCase(), locale };
  const name = typeof payload.name === 'string' ? payload.name.trim() : '';
  const message = typeof payload.message === 'string' ? payload.message.trim() : '';
  if (!name || name.length > 120 || /[\x00-\x1f\x7f]/.test(name)) {
    throw new FormError(400, 'invalidName', 'Enter a name with no more than 120 characters.');
  }
  if (!TOPICS.has(payload.topic)) throw new FormError(400, 'invalidTopic', 'Choose a topic.');
  if (!message || message.length > 3000 || message.includes('\u0000')) {
    throw new FormError(400, 'invalidMessage', 'Enter a message with no more than 3,000 characters.');
  }
  return { name, email, topic: payload.topic, message, locale };
}

function projectRoot(value) {
  if (typeof value !== 'string' || !value.trim()) return null;
  try {
    const url = new URL(value);
    if (url.protocol !== 'https:' || url.username || url.password ||
        url.pathname !== '/' || url.search || url.hash) return null;
    return url.origin;
  } catch {
    return null;
  }
}

export function supabaseFormRepository({ supabaseUrl, serviceRoleKey, fetchImpl = globalThis.fetch }) {
  const root = projectRoot(supabaseUrl);
  const key = typeof serviceRoleKey === 'string' ? serviceRoleKey.trim() : '';
  if (!root || !key || key.startsWith('sb_publishable_')) {
    throw new FormError(503, 'unavailable', 'This form is temporarily unavailable. Please try again later.');
  }

  const invoke = async (rpc, body, allowDuplicate) => {
    const headers = {
      'Content-Type': 'application/json',
      'Content-Profile': 'public',
      Accept: 'application/json',
      apikey: key,
    };
    // Legacy service_role keys are JWTs. New sb_secret keys belong only in apikey.
    if (!key.startsWith('sb_secret_')) headers.Authorization = 'Bearer ' + key;
    const response = await fetchImpl(root + '/rest/v1/rpc/' + rpc, {
      method: 'POST',
      headers,
      body: JSON.stringify(body),
      redirect: 'error',
      signal: AbortSignal.timeout(WRITE_TIMEOUT_MS),
    });
    if (!response.ok) throw new Error('Form storage write failed.');
    const result = await response.json();
    if (result?.created !== true && !(allowDuplicate && result?.created === false)) {
      throw new Error('Form storage did not confirm the write.');
    }
  };

  return {
    joinWaitlist({ email, locale }) {
      return invoke('pingmee_web_join_waitlist', { p_email: email, p_locale_code: locale ?? null }, true);
    },
    recordContact({ name, email, topic, message, locale }) {
      return invoke('pingmee_web_record_contact', {
        p_name: name, p_email: email, p_topic: topic, p_message: message, p_locale_code: locale ?? null,
      }, false);
    },
  };
}

export async function handleForm({ request, env }, kind, fetchImpl) {
  if (request.method !== 'POST') {
    return json(405, { code: 'method', error: 'Use POST to send this form.' }, { Allow: 'POST' });
  }
  if (request.headers.get('origin') !== new URL(request.url).origin ||
      request.headers.get('sec-fetch-site') === 'cross-site') {
    return json(403, { code: 'origin', error: 'Please submit the form from the PingMee website.' });
  }
  try {
    const data = validate(await readForm(request), kind);
    const repository = supabaseFormRepository({
      supabaseUrl: env?.SUPABASE_URL,
      serviceRoleKey: env?.SUPABASE_SERVICE_ROLE_KEY,
      fetchImpl,
    });
    if (kind === 'contact') await repository.recordContact(data);
    else await repository.joinWaitlist(data);
    // Same status and body for an existing waitlist email.
    return json(200, { ok: true });
  } catch (error) {
    if (error instanceof FormError) return json(error.status, { code: error.code, error: error.message });
    // Never return or log names, addresses, messages, keys or backend errors.
    return json(503, { code: 'writeFailed', error: 'We could not save your submission. Please try again later.' });
  }
}
