const TTL_SECONDS=180*24*60*60;
const PREFIX="pmg1";
const text=new TextEncoder();
const uuid=/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
export const validId=value=>typeof value==="string"&&uuid.test(value)&&value!=="00000000-0000-0000-0000-000000000000";
const matches=value=>typeof value==="string"&&/^[A-Za-z0-9_-]+$/.test(value);
const encode=bytes=>btoa(String.fromCharCode(...bytes)).replace(/=+$/,"").replace(/\+/g,"-").replace(/\//g,"_");
function decode(value) {
  if(!matches(value)||value.length%4===1)throw new Error("Invalid encoding");
  const bytes=Uint8Array.from(atob(value.replace(/-/g,"+").replace(/_/g,"/")),x=>x.charCodeAt(0));
  if(encode(bytes)!==value)throw new Error("Noncanonical encoding");
  return bytes;
}
async function key(value){
  if(!matches(value)||value.length<43||value.length>86)throw new Error("Missing Guest Speak key");
  const bytes=decode(value);
  if(bytes.length<32||bytes.length>64)throw new Error("Invalid Guest Speak key");
  return crypto.subtle.importKey("raw",bytes,{name:"HMAC",hash:"SHA-256"},false,["sign","verify"]);
}
const uuidBytes=id=>Uint8Array.from(id.replaceAll("-","").match(/../g),x=>parseInt(x,16));
const bytesUuid=bytes=>Array.from(bytes,(b,i)=>([4,6,8,10].includes(i)?"-":"")+b.toString(16).padStart(2,"0")).join("");
const seconds=now=>Math.floor(now.getTime()/1000);
const message=body=>text.encode("pingmee:guest:token:v1:"+body);

/** Separate, stable ID key preserves per-installation counters when signing keys rotate. */
export async function guestTokens(env){
  const idKey=env("PINGMEE_GUEST_ID_KEY"), signingKey=env("PINGMEE_GUEST_SIGNING_KEY");
  if(idKey===signingKey)throw new Error("Guest keys must be independent");
  const [identity,signature]=await Promise.all([key(idKey),key(signingKey)]);
  return {
    async installationId(installation){
      if(!validId(installation))throw new Error("Invalid installation");
      const bytes=new Uint8Array(await crypto.subtle.sign("HMAC",identity,text.encode("pingmee:guest:installation:v1:"+installation.toLowerCase()))).slice(0,16);
      bytes[6]=(bytes[6]&15)|64;bytes[8]=(bytes[8]&63)|128;
      return bytesUuid(bytes);
    },
    async issue(id,now){
      if(!validId(id))throw new Error("Invalid guest ID");
      const bytes=new Uint8Array(24);
      bytes.set(uuidBytes(id));
      new DataView(bytes.buffer).setBigUint64(16,BigInt(seconds(now)+TTL_SECONDS));
      const body=encode(bytes);
      const sig=new Uint8Array(await crypto.subtle.sign("HMAC",signature,message(body)));
      return `${PREFIX}_${body}.${encode(sig)}`;
    },
    async verify(header,now){
      const match=typeof header==="string"&&/^Bearer pmg1_([A-Za-z0-9_-]{32})\.([A-Za-z0-9_-]{43})$/.exec(header);
      if(!match)return null;
      try {
        const payload=decode(match[1]), mac=decode(match[2]);
        if(payload.length!==24||mac.length!==32||!await crypto.subtle.verify("HMAC",signature,mac,message(match[1])))return null;
        const exp=new DataView(payload.buffer).getBigUint64(16), time=BigInt(seconds(now));
        return exp>time&&exp<=time+BigInt(TTL_SECONDS)?bytesUuid(payload.subarray(0,16)):null;
      }catch{return null;}
    }
  };
}
