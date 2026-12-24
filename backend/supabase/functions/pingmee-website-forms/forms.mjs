const MAX_BODY_BYTES = 16_384;
const TOPICS = new Set(['support', 'waitlist', 'business', 'privacy', 'general']);
const EMAIL = /^[a-zA-Z0-9.!#$%&'*+/=?^_`{|}~-]+@[a-zA-Z0-9](?:[a-zA-Z0-9-]*[a-zA-Z0-9])?(?:\.[a-zA-Z0-9](?:[a-zA-Z0-9-]*[a-zA-Z0-9])?)+$/;
const allowedOrigins = new Set(['https://www.pingmeeapp.in','https://pingmeeapp.in']);
const responseHeaders = {
  'Vary': 'Origin',
  'Cache-Control': 'no-store',
  'X-Content-Type-Options': 'nosniff',
};

class FormError extends Error {
  constructor(status, message) {
    super(message);
    this.status = status;
  }
}

function cors(origin) {
 return allowedOrigins.has(origin) ? {
  'Access-Control-Allow-Origin': origin,
  'Access-Control-Allow-Methods': 'POST, OPTIONS',
  'Access-Control-Allow-Headers': 'authorization, apikey, content-type',
  'Access-Control-Max-Age': '600',
 } : {};
}
function json(status, value, origin, headers) {
 return Response.json(value,{status,headers:{...responseHeaders,...cors(origin),...headers}});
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


export async function handleForm(request, write) {
 const origin=request.headers.get('origin');
 const send=(status,value,headers)=>json(status,value,origin,headers);
 if(!allowedOrigins.has(origin))return send(403,{error:'Please submit the form from the PingMee website.'});
 if(request.method==='OPTIONS')return new Response(null,{status:204,headers:{...responseHeaders,...cors(origin)}});
 if(request.method!=='POST')return send(405,{error:'Use POST to send this form.'},{Allow:'POST, OPTIONS'});
 const kind=new URL(request.url).searchParams.get('kind');
 if(!['waitlist','contact'].includes(kind))return send(404,{error:'This form does not exist.'});
 try{
  const payload=validate(await readForm(request),kind);
  const outcome=await write(kind,payload);
  if(outcome==='limited')return send(429,{error:'Too many submissions. Please wait and try again.'},{'Retry-After':'60'});
  if(outcome==='invalid')return send(400,{error:'Check your details and try again.'});
  if(outcome!=='ok')throw Error('Form storage write failed');
  return send(200,{ok:true});
 }catch(error){
  if(error instanceof FormError)return send(error.status,{error:error.message});
  return send(503,{error:'We could not save your submission. Please try again later.'});
 }
}

export function supabaseWriter(url,key, fetcher=fetch){
 return async (kind,payload)=>{
  if(!url||!key)throw Error('Storage not configured');
  const r=await fetcher(new URL('/rest/v1/rpc/pingmee_website_submit_v1',url),{
   method:'POST',headers:{'Content-Type':'application/json',apikey:key,Authorization:'Bearer '+key},
   body:JSON.stringify({p_kind:kind,p_payload:payload}),
   signal:AbortSignal.timeout(7000)
  });
  if(!r.ok)throw Error('Storage write failed');
  return r.json();
 };
}
