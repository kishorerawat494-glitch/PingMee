const {chromium}=require('playwright'), assert=require('node:assert/strict'), fs=require('node:fs');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox']});
 try {
  const p=await b.newPage({viewport:{width:390,height:844},locale:'en-IN',timezoneId:'Asia/Kolkata'});
  p.setDefaultTimeout(3800);
  const html=fs.readFileSync('app/src/main/assets/interface.html','utf8'),errors=[];
  p.on('pageerror',e=>errors.push(e.message));
  await p.route('https://pingmee.invalid/**',r=>r.fulfill({contentType:'text/html',body:html}));
  await p.addInitScript(()=>{
   const q=new URL(location.href).searchParams, signed=q.has('signed'), googleEnabled=q.has('google');
   const state={tasks:[],events:[],checklists:[],notifications:true,exact:true,reminderBackupEnabled:!q.has('paused'),profileDetails:{name:'Aarav Sharma',country:'IN'},profileTimeZone:'Asia/Kolkata',settings:{uiLocale:q.get('lang')||'en',theme:q.get('theme')||'light',welcomeSeen:true,setupLanguageSeen:true}};
   let familyFails=true;window.designCalls=[];window.familyCalls=[];window.familyTarget='';
   window.RemindNative={state:()=>JSON.stringify(state),accountInfo:()=>JSON.stringify({configured:true,signedIn:signed,email:signed?'aarav@example.test':'',googleEnabled}),
    open(){},screen(){},speak(){},voices(){},reminderBackup(){},familyConfigured:()=>true,takeFamilyAlertTarget(){const key=familyTarget;familyTarget='';return key;},
    familyCall(tag,action,json){
     familyCalls.push([action,JSON.parse(json)]);
     const failed=familyFails && action==='list_groups'; if(failed)familyFails=false;
     queueMicrotask(()=>window.familyResult(tag,{data:action==='list_groups'?[{id:'sample',label:'Our family',owner:true},{id:'other',label:'Joined family',owner:false}]:action==='invite'?{ok:true,token:'DEMO48R2'}:action==='list_tasks'?[{id:'test-task',task_key:'a'.repeat(64),direction:'received',status:'active',title:'Pick up groceries',due_at:'2099-12-09T10:00:00Z',time_zone:'Asia/Kolkata'}]:action==='task_info'?{set_by:'Rohit'}:[]},failed?'unavailable':null));
    },
    googleAccount(){window.designCalls.push('google')},
    write(action,payload){if(action==='settings'){state.settings={...state.settings,...JSON.parse(payload)};}return '';}
   };
  });
  for(const [w,theme,lang] of [[390,'light','en'],[390,'dark','en'],[320,'light','hi'],[320,'dark','ar'],[320,'light','fr']]){
   await p.setViewportSize({width:w,height:844});
   await p.goto('https://pingmee.invalid/?signed&theme='+theme+'&lang='+lang);
   await p.locator('#settingsBtn').click();
   const h=p.locator('.profile-head'), manage=h.locator('#openEmailAccount');
   assert.equal(await manage.count(),1);
   assert.ok((await manage.boundingBox()).height<=36);
   assert.equal(await p.locator('.profile-account-panel #openEmailAccount').count(),0);
   assert.equal(await p.locator('.profile-account-panel .profile-status-pill').count(),0);
   assert.equal(await p.locator('.profile-person .profile-data-row').count(),5);
   assert.ok(await h.evaluate(e=>e.scrollWidth<=e.clientWidth+1));
   assert.equal(await p.locator('#phone').getAttribute('data-dark'),String(theme==='dark'));
   if(lang==='en'&&process.env.SHOTS)await p.locator('#phone').screenshot({path:process.env.SHOTS+'/Profile-'+theme+'.png',animations:'disabled',caret:'hide'});
   await manage.click();await p.locator('#manageAccountForm').waitFor();
  }
  await p.goto('https://pingmee.invalid/?signed&paused');
  await p.locator('#settingsBtn').click();
  await p.locator('#profileSettingsToggle').click();
  await p.getByRole('button',{name:'Resume sync'}).waitFor();
  await p.locator('#openFamily').click();
  await p.getByText('Family couldn’t load').waitFor();
  assert.equal(await p.getByText('Loading…',{exact:true}).count(),0);
  await p.getByRole('button',{name:'Try again'}).click();
  const own=p.locator('.family-card').filter({hasText:'Our family'}), joined=p.locator('.family-card').filter({hasText:'Joined family'});
  await own.getByRole('button',{name:'View members'}).waitFor();
  assert.equal(await joined.getByRole('button',{name:'Add members'}).count(),0);
  await own.getByRole('button',{name:'Add members'}).click();
  const generate=p.getByRole('button',{name:'Generate invite code'});
  await generate.waitFor();
  assert.ok(await generate.evaluate(e=>document.activeElement===e));
  assert.ok(!(await p.evaluate(()=>familyCalls.some(([action])=>action==='invite'))));
  await generate.click();
  await p.locator('#familyInvite input').waitFor();
  assert.equal(await p.locator('#familyInvite input').inputValue(),'DEMO48R2');
  assert.deepEqual(await p.evaluate(()=>familyCalls.find(([action])=>action==='invite')),['invite',{group_id:'sample'}]);
  await p.evaluate(()=>{window.familyTarget='a'.repeat(64);window.refreshNative();});
  await p.getByText('Set by Rohit',{exact:true}).waitFor();
  assert.deepEqual(await p.evaluate(()=>familyCalls.find(([action])=>action==='task_info')),['task_info',{id:'test-task',task_key:'a'.repeat(64)}]);
  for(const available of [false,true]){
   await p.goto('https://pingmee.invalid/?guest'+(available?'&google':''));
   const skip=p.locator('.intro-actions [data-intro=skip]');
   if(await skip.isVisible())await skip.click();
   await p.locator('#settingsBtn').click();await p.locator('#openEmailAccount').click();
   const go=p.getByRole('button',{name:'Continue with Google'});
   assert.equal(await go.isDisabled(),!available);
   if(available){await go.click();assert.deepEqual(await p.evaluate(()=>designCalls),['google']);}
   else {await p.getByRole('button',{name:'Continue with email'}).click();await p.locator('#emailAccountForm').waitFor();}
  }
  assert.deepEqual(errors,[]);
  console.log('PASS: Profile account placement, auth options, Family recovery, Light/Dark and mobile-width layouts.');
 }finally{await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
