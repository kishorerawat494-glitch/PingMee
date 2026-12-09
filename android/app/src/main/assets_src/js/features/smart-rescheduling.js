/* WS08: pure scheduling engine; never writes without an explicit confirmation. */
(function(g){'use strict';
const minute=60000;
function start(r){if(!r||!/^\d{4}-\d{2}-\d{2}$/.test(r.date)||!/^\d{2}:\d{2}$/.test(r.time))return NaN;const d=new Date(r.date+'T'+r.time);return d.getFullYear()===+r.date.slice(0,4)&&d.getMonth()+1===+r.date.slice(5,7)&&d.getDate()===+r.date.slice(8,10)&&d.getHours()===+r.time.slice(0,2)&&d.getMinutes()===+r.time.slice(3,5)?+d:NaN;}
function duration(r){return Number.isFinite(r.durationMinutes)&&r.durationMinutes>0?Math.min(1440,r.durationMinutes):30;}
function overlap(a,b){return a.start<b.end&&b.start<a.end;}
// Jump to the first relevant calendar period; do not scan decades of expired occurrences.
function occurrences(r,from,to){
 const first=start(r);if(!Number.isFinite(first)||!Number.isFinite(from)||!Number.isFinite(to)||from>to||first>to)return [];
 const base=new Date(first),repeat=String(r.repeat||'none').toLowerCase(),span=duration(r)*minute;
 if(!['daily','weekly','monthly','yearly'].includes(repeat))return first+span>from?[first]:[];
 const anchor=r.ws08AnchorDate&&/^\d{4}-\d{2}-\d{2}$/.test(r.ws08AnchorDate)?new Date(r.ws08AnchorDate+'T12:00:00'):base;
 const anchorDay=anchor.getDate(),anchorMonth=anchor.getMonth(),hour=base.getHours(),min=base.getMinutes();
 const earliest=new Date(Math.max(first,from-span)),serial=d=>Date.UTC(d.getFullYear(),d.getMonth(),d.getDate())/86400000;
 let k=repeat==='daily'||repeat==='weekly'?Math.max(0,Math.floor((serial(earliest)-serial(base))/(repeat==='weekly'?7:1))-1):repeat==='monthly'?Math.max(0,(earliest.getFullYear()-base.getFullYear())*12+earliest.getMonth()-base.getMonth()-1):Math.max(0,earliest.getFullYear()-base.getFullYear()-1);
 const out=[];for(;;k++){
  let d=new Date(first);if(k){if(repeat==='daily'||repeat==='weekly')d.setDate(base.getDate()+k*(repeat==='weekly'?7:1));else{d.setDate(1);if(repeat==='monthly')d.setMonth(base.getMonth()+k);else{d.setFullYear(base.getFullYear()+k);d.setMonth(anchorMonth);}d.setDate(Math.min(anchorDay,new Date(d.getFullYear(),d.getMonth()+1,0).getDate()));}d.setHours(hour,min,0,0);}
  const n=+d;if(!Number.isFinite(n)||n>to)break;if(n>=first&&n+span>from&&d.getHours()===hour&&d.getMinutes()===min)out.push(n);
 }return out;
}
function slots(records,exclude,from,to){return records.filter(r=>!r.done&&String(r.id)!==String(exclude)).flatMap(r=>occurrences(r,from,to).map(x=>({start:x,end:x+duration(r)*minute})));}
function reasons(r,records,now=Date.now()){const s=start(r);if(r.done||!Number.isFinite(s))return [];const scanFrom=Math.max(s,now),end=scanFrom+14*86400000,span=duration(r)*minute,busy=slots(records,r.id,scanFrom,end+span),initialBusy=s<now?slots(records,r.id,s,s+span):[];return [...(s<now?['missed']:[]),...((initialBusy.some(b=>overlap(b,{start:s,end:s+span}))||occurrences(r,scanFrom,end).some(x=>busy.some(b=>overlap(b,{start:x,end:x+span}))))?['conflict']:[])];}
function suggest(r,records,now=Date.now(),limit=3){if(!reasons(r,records,now).length)return [];const busy=slots(records,r.id,now,now+15*86400000),out=[];let d=new Date(now);d.setSeconds(0,0);d.setMinutes(Math.ceil((d.getMinutes()+1)/15)*15);const max=now+14*86400000;for(; +d<max&&out.length<limit;d=new Date(+d+15*minute)){const e=new Date(+d+duration(r)*minute);if(d.getHours()<8||e.getDate()!==d.getDate()||e.getHours()>21||(e.getHours()===21&&e.getMinutes()>0))continue;if(!busy.some(x=>overlap(x,{start:+d,end:+e}))&&validSlot(r,records,+d,now))out.push(+d);}return out;}
function revision(r){return JSON.stringify([r.id,r.ws08Revision,r.ws08AnchorDate,r.date,r.time,r.title,r.notes,r.repeat,r.durationMinutes,r.done,r.status,r.priority,r.category,r.alarmMode,r.alarmVoice,r.alarmSpokenType]);}
function proposal(record,proposed){const d=new Date(proposed),pad=n=>String(n).padStart(2,'0');return {...record,ws08AnchorDate:undefined,date:`${d.getFullYear()}-${pad(d.getMonth()+1)}-${pad(d.getDate())}`,time:`${pad(d.getHours())}:${pad(d.getMinutes())}`};}
// A wall-clock label in a DST fold represents two different instants. The native
// reminder editor requires a unique offset, so do not offer either folded slot.
function uniqueLocalInstant(ms){const d=new Date(ms),offset=d.getTimezoneOffset();const offsets=new Set([new Date(ms-86400000).getTimezoneOffset(),new Date(ms+86400000).getTimezoneOffset()]);for(const other of offsets){if(other===offset)continue;const alt=new Date(ms+(other-offset)*minute);if(alt.getFullYear()===d.getFullYear()&&alt.getMonth()===d.getMonth()&&alt.getDate()===d.getDate()&&alt.getHours()===d.getHours()&&alt.getMinutes()===d.getMinutes())return false;}return true;}
function validSlot(record,records,proposed,now){if(!Number.isFinite(proposed)||proposed<=now||!uniqueLocalInstant(proposed)||start(proposal(record,proposed))!==proposed)return false;const end=proposed+14*86400000,span=duration(record)*minute,busy=slots(records,record.id,proposed,end+span);return occurrences(proposal(record,proposed),proposed,end).every(x=>!busy.some(b=>overlap(b,{start:x,end:x+span})));}
function accept({record,records,proposed,confirmed,expectedStart,expectedRevision,now=Date.now(),save}){if(confirmed!==true)return {ok:false,reason:'confirmation-required'};if(!record||record.done||start(record)!==expectedStart||(expectedRevision!==undefined&&revision(record)!==expectedRevision))return {ok:false,reason:'stale'};if(!validSlot(record,records,proposed,now))return {ok:false,reason:'conflict-or-past'};const patch=proposal(record,proposed);return {ok:save(patch)===true,patch};}
const api={start,reasons,suggest,accept,occurrences,revision,validSlot};if(typeof module!=='undefined')module.exports=api;else g.PingMeeReschedule=api;
})(globalThis);
