const MAX_BODY_BYTES = 16_384;
const TOPICS = new Set(['support', 'waitlist', 'business', 'privacy', 'general']);
const EMAIL = /^[a-zA-Z0-9.!#$%&'*+/=?^_`{|}~-]+@[a-zA-Z0-9](?:[a-zA-Z0-9-]*[a-zA-Z0-9])?(?:\.[a-zA-Z0-9](?:[a-zA-Z0-9-]*[a-zA-Z0-9])?)+$/;
const responseHeaders = {
  'Cache-Control': 'no-store',
  'X-Content-Type-Options': 'nosniff',
};

class FormError extends Error {
  constructor(status, message) {
    super(message);
    this.status = status;
  }
}

function json(status, value, headers) {
  return Response.json(value, { status, headers: { ...responseHeaders, ...headers } });
}

async function readForm(request) {
  const type = request.headers.get('content-type')?.split(';', 1)[0].trim().toLowerCase();
  if (type !== 'application/json') throw new FormError(415, 'Send the form as JSON.');

  const length = Number(request.headers.get('content-length'));
  if (length > MAX_BODY_BYTES) throw new FormError(413, 'This submission is too large.');
  if (!request.body) throw new FormError(400, 'The form data is missing.');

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
        throw new FormError(413, 'This submission is too large.');
      }
      body += decoder.decode(value, { stream: true });
    }
    body += decoder.decode();
    const result = JSON.parse(body);
    if (!result || typeof result !== 'object' || Array.isArray(result)) throw new Error();
    return result;
  } catch (error) {
    if (error instanceof FormError) throw error;
    throw new FormError(400, 'The form data could not be read.');
  } finally {
    reader.releaseLock();
  }
}

function validate(payload, kind) {
  if (payload.website !== undefined && (typeof payload.website !== 'string' || payload.website.trim() !== '')) {
    throw new FormError(400, 'This submission could not be accepted.');
  }
  const email = typeof payload.email === 'string' ? payload.email.trim() : '';
  const local = email.split('@', 1)[0];
  if (email.length > 254 || local.length > 64 || !EMAIL.test(email) ||
      local.startsWith('.') || local.endsWith('.') || local.includes('..')) {
    throw new FormError(400, 'Enter a valid email address.');
  }
  if (kind === 'waitlist') return { email: email.toLowerCase() };
  const name = typeof payload.name === 'string' ? payload.name.trim() : '';
  const message = typeof payload.message === 'string' ? payload.message.trim() : '';
  if (!name || name.length > 120 || /[\x00-\x1f\x7f]/.test(name)) {
    throw new FormError(400, 'Enter a name with no more than 120 characters.');
  }
  if (!TOPICS.has(payload.topic)) throw new FormError(400, 'Choose a topic.');
  if (!message || message.length > 3000 || message.includes('\u0000')) {
    throw new FormError(400, 'Enter a message with no more than 3,000 characters.');
  }
  return { name, email, topic: payload.topic, message };
}

export function d1FormRepository(db) {
  const write = async (sql, values) => {
    const result = await db.prepare(sql).bind(...values).run();
    if (result?.success !== true) throw new Error('Form storage write failed.');
  };
  return {
    joinWaitlist({ email }) {
      return write('INSERT INTO waitlist_signups (email) VALUES (?) ON CONFLICT(email) DO NOTHING', [email]);
    },
    recordContact({ name, email, topic, message }) {
      return write('INSERT INTO contact_submissions (name, email, topic, message) VALUES (?, ?, ?, ?)',
        [name, email, topic, message]);
    },
  };
}

export async function handleForm({ request, env }, kind) {
  if (request.method !== 'POST') return json(405, { error: 'Use POST to send this form.' }, { Allow: 'POST' });
  if (request.headers.get('origin') !== new URL(request.url).origin ||
      request.headers.get('sec-fetch-site') === 'cross-site') {
    return json(403, { error: 'Please submit the form from the PingMee website.' });
  }
  try {
    const data = validate(await readForm(request), kind);
    if (!env?.PINGMEE_FORMS?.prepare) {
      return json(503, { error: 'This form is temporarily unavailable. Please try again later.' });
    }
    const repository = d1FormRepository(env.PINGMEE_FORMS);
    if (kind === 'contact') await repository.recordContact(data);
    else await repository.joinWaitlist(data);
    return json(200, { ok: true });
  } catch (error) {
    if (error instanceof FormError) return json(error.status, { error: error.message });
    // Never log submitted names, email addresses or messages.
    return json(503, { error: 'We could not save your submission. Please try again later.' });
  }
}
