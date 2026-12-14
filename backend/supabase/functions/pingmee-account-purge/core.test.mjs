import test from 'node:test';
import assert from 'node:assert/strict';
import {purgeHandler} from './core.mjs';
const request_id='00000000-0000-4000-8000-000000000001';
const actor='00000000-0000-4000-8000-000000000002';
const secret='x'.repeat(32);
const req=(override={},key=secret)=>new Request('https://unused/',{method:'POST',headers:{'x-pingmee-purge-secret':key},
  body:JSON.stringify({request_id,confirmation:'purge permanently',...override})});
test('requires operator authorization and explicit confirmation plus request capability only',async()=>{
  const h=purgeHandler({secret,prepare:()=>assert.fail()});
  assert.equal((await h(req({},'wrong'))).status,403);
  assert.equal((await h(req({confirmation:false}))).status,400);
  assert.equal((await h(req({actor}))).status,400);
  assert.equal((await h(req({family_transfers:{wrong:actor}}))).status,400);
  assert.equal((await h(req({request_id:[request_id]}))).status,400);
  assert.equal((await h(req({padding:'x'.repeat(16_384)}))).status,400);
});
test('media first, hard Auth delete last, only DB completion proof is success',async()=>{
  const seen=[];
  const h=purgeHandler({secret,prepare:async(id,_transfers,lease)=>{
    assert.equal(id,request_id);
    assert.match(lease,/^[0-9a-f-]{36}$/);
    seen.push('prepare');
    if(seen.includes('delete'))return {status:'completed'};
    return {status:'in_review',actor,media:seen.includes('remove')?[]:[{bucket:'cover',path:'f/cover.webp'}]};
  },remove:async(b,p)=>{assert.equal(b,'cover');assert.deepEqual(p,['f/cover.webp']);seen.push('remove');},
  deleteAuth:async id=>{assert.equal(id,actor);seen.push('delete');}});
  const r=await h(req());
  assert.equal(r.status,200);
  assert.deepEqual(await r.json(),{status:'completed',request_id});
  assert.deepEqual(seen,['prepare','remove','prepare','delete','prepare']);
});
test('retry is fail-closed after Storage failure or missing DB proof; worker busy never deletes',async()=>{
  let remove=0, del=0;
  const failing=purgeHandler({secret,prepare:async()=>({status:'in_review',actor,media:[{bucket:'b',path:'p'}]}),
    remove:async()=>{++remove;throw Error('private message')},deleteAuth:async()=>++del});
  const r=await failing(req());
  assert.equal(r.status,503);assert.equal(del,0);assert.equal(remove,1);assert.ok(!(await r.text()).includes('private message'));
  const noProof=purgeHandler({secret,prepare:async()=>({status:'in_review',actor,media:[]}),deleteAuth:async()=>++del});
  assert.equal((await noProof(req())).status,503);assert.equal(del,1);
  const busy=purgeHandler({secret,prepare:async()=>({status:'busy'}),deleteAuth:async()=>assert.fail()});
  assert.equal((await busy(req())).status,409);
});

test('finishes if the fourth media batch empties storage without starting a fifth removal',async()=>{
  let removed=0;
  let deleted=false;
  const h=purgeHandler({secret,
    prepare:async()=>deleted ? {status:'completed'} : {
      status:'in_review',actor,media:removed===4 ? [] : [{bucket:'b',path:`p${removed}`}],
    },
    remove:async()=>{removed++;},
    deleteAuth:async()=>{assert.equal(removed,4);deleted=true;},
  });
  assert.equal((await h(req())).status,200);
  assert.equal(deleted,true);
});
