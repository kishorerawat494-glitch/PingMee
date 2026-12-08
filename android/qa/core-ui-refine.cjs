const {chromium}=require('playwright'),assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
 try{
 const p=await b.newPage({viewport:{width:390,height:820},timezoneId:'Asia/Kolkata',deviceScaleFactor:2,reducedMotion:'reduce'});
 const html=fs.readFileSync('app/src/main/assets/interface.html','utf8'),errors=[];
 p.on('pageerror',e=>errors.push(e.message));
 await p.clock.setFixedTime(new Date('2026-12-07T04:30:00Z'));
 await p.route('https://remindai.invalid/**',r=>r.fulfill({contentType:'text/html',body:html}));
 await p.addInitScript(()=>{
  const params=new URLSearchParams(location.search), theme=params.get('theme')||'light';
  const mk=(id,title,date,time,done=false)=>({id,title,date,time,status:done?'done':'pending',done,priority:id==='2'?'high':'medium',category:'Personal'});
  const state={tasks:[mk('1','Send the notes','2026-12-06','09:00',true),mk('2','Call Mum','2026-12-07','17:00'),mk('3','Pick up groceries','2026-12-08','17:30'),mk('4','Evening workout','2026-12-09','18:30')],events:[],notifications:true,exact:true,offlineRelease:false,
  settings:{welcomeSeen:true,uiLocale:params.get('lang')||'en',theme},profileDetails:{name:'Maya Sharma'}};
  window.actions=[];
  window.RemindNative={state:()=>JSON.stringify(state),accountInfo:()=>JSON.stringify({configured:true,signedIn:true}),screen(){},open:(...a)=>actions.push(a),liveEnabled:()=>true,voices(){},takeAlertTarget:()=>''};
 });
 const unclipped=()=>p.locator('#phone').evaluate(e=>e.scrollWidth<=e.clientWidth+1);
 const snap=async(name)=>{if(process.env.SHOTS)await p.locator('#phone').screenshot({path:process.env.SHOTS+'/'+name+'.png',animations:'disabled',caret:'hide'});};
 for(const [width,lang,theme] of [[390,'en','light'],[390,'en','dark'],[320,'hi','light'],[320,'ar','dark']]){
  await p.setViewportSize({width,height:width===320?640:820});
  await p.goto('https://remindai.invalid/?theme='+theme+'&lang='+lang);
  const ct=p.locator('.home-quick-actions'), list=p.locator('.home-board .art-task-list');
  assert.equal(await p.locator('.home-board [data-brief-metric]').count(),4);
  assert.ok((await ct.boundingBox()).y<(await list.boundingBox()).y);
  const actions=await ct.locator('button').evaluateAll(e=>e.map(x=>x.getBoundingClientRect()));
  assert.ok(actions.every(x=>x.height>=44));assert.ok(Math.abs(actions[0].width-actions[1].width)<=1);
  assert.ok(await unclipped());
  if(width===390)await snap('Home-'+theme);
  await p.locator('#manualBtn').click();await p.locator('#reviewForm').waitFor();await p.locator('#panel [data-close]').click();
  await p.locator('#refViewTasks').click();
  assert.equal(await p.locator('[data-state=open] .art-task').count(),3);
  assert.equal(await p.locator('[data-state=completed] .art-task').count(),1);
  assert.ok((await p.locator('[data-state=open]').boundingBox()).y<(await p.locator('[data-state=completed]').boundingBox()).y);
  assert.ok(await p.locator('.tasks-page .art-filter button').evaluateAll(b=>b.every(x=>x.getBoundingClientRect().height>=44)));
  assert.ok(await unclipped());
  if(width===390)await snap('Tasks-'+theme);
  await p.locator('#refTaskSearch').fill('groceries');assert.equal(await p.locator('#refSearchResults .art-task').count(),1);
  await p.evaluate(()=>openSheet(()=>assistant(false)));
  assert.equal(await p.locator('.voice-panel .art-idle-assistant').count(),0);
  await p.locator('#cloudTalk').waitFor({state:'visible'});
  assert.ok(await unclipped());
  if(width===390)await snap('Speak-'+theme);
  await p.locator('#voiceMic').click();
  await p.evaluate(()=>plannerVoiceStatus('Listening…','listening'));
  assert.equal(await p.locator('#panel').getAttribute('data-view'),'live');assert.ok((await p.locator('#micStatus').innerText()).trim());
  assert.equal(await p.locator('#cloudTalk').isVisible(),false);
  await p.locator('#cancelRecording').click();
  await p.locator('#cloudTalk').click();await p.locator('#liveLanguage').waitFor();
 }
 assert.deepEqual(errors,[]);
 console.log('PASS: Home CTA and KPI alignment, Tasks grouping and filters, Speak and Live entry at 390px and 320px (English, Hindi, Arabic; light and dark).');
 }finally{await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
