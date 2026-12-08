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
   let familyFails=true;window.designCalls=[];
   window.RemindNative={state:()=>JSON.stringify(state),accountInfo:()=>JSON.stringify({configured:true,signedIn:signed,email:signed?'aarav@example.test':'',googleEnabled}),
    open(){},screen(){},speak(){},voices(){},reminderBackup(){},familyConfigured:()=>true,
    familyCall(tag,action){
     const failed=familyFails && action==='list_groups'; if(failed)familyFails=false;
     queueMicrotask(()=>window.familyResult(tag,{data:action==='list_groups'?[{id:'sample',label:'Our family',owner:true}]:[]},failed?'unavailable':null));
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
  await p.getByRole('button',{name:'Our family'}).waitFor();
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
