const {chromium}=require('playwright'),assert=require('node:assert/strict'),fs=require('node:fs'),{pathToFileURL}=require('node:url');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
 try{
  const p=await b.newPage({viewport:{width:360,height:650}}),errors=[];
  p.on('pageerror',e=>errors.push(e.message));
  const asset=fs.readFileSync('app/src/main/assets/interface.html','utf8');
  await p.route('https://remindai.invalid/**',r=>r.fulfill({body:asset,contentType:'text/html'}));
  await p.addInitScript(()=>{
   if(location.hostname!=='remindai.invalid')return;
   window.google=false;window.signed=false;window.taps=0;window.writes=[];window.signup=[];
   const state={tasks:[],events:[],checklists:[],notifications:true,exact:true,settings:{uiLocale:'en',welcomeSeen:true}};
   window.RemindNative={state:()=>JSON.stringify(state),screen:()=>{},open:()=>{},
    accountInfo:()=>JSON.stringify({configured:true,googleEnabled:google,signedIn:signed,email:signed?'qa@example.test':''}),
    googleAccount:()=>{taps++;queueMicrotask(()=>accountResult('Google sign-in wasn’t completed. Try again.'));},
    emailAccount:(act,email,pw)=>{signup.push([act,email,pw.length]);queueMicrotask(()=>accountResult('Check your email to confirm, then sign in.'));},
    signupCode:(act,email,code)=>{if(act==='verify'&&code==='123456'){signed=true;queueMicrotask(()=>accountResult('Signed in.'));}},
    write:(kind,p)=>{writes.push(kind);if(kind==='settings')state.settings=JSON.parse(p);return '';}};
  });
  await p.goto('https://remindai.invalid/');
  await p.locator('#openEmailAccount').click();
  assert.equal(await p.locator('#emailAccountForm').count(),0);
  assert.equal(await p.locator('[role=tab]').count(),0);
  assert.ok(await p.locator('#continueGoogle').isDisabled());
  assert.ok(await p.locator('#googleUnavailable').isVisible());
  await p.evaluate(()=>{google=true;window.accountProvidersChanged();});
  await p.locator('#continueGoogle').click();
  await p.getByText('Google sign-in wasn’t completed. Try again.').waitFor();
  assert.equal(await p.evaluate(()=>taps),1);
  await p.locator('#openAuthEmail').click();
  assert.equal(await p.locator('#continueGoogle').count(),0);
  assert.ok(await p.locator('#emailAccountForm').isVisible());
  await p.locator('#authOtherMethod').click();assert.equal(await p.locator('#emailAccountForm').count(),0);
  await p.locator('#openAuthEmail').click();await p.locator('#accountSwitch').click();
  assert.equal(await p.locator('#accountPassword').getAttribute('autocomplete'),'new-password');
  await p.locator('#accountEmail').fill('qa@example.test');await p.locator('#accountPassword').fill('example-123');
  await p.locator('#emailAccountForm button[type=submit]').click();
  await p.locator('#otpCode').waitFor();await p.locator('#otpCode').fill('123456');await p.locator('#signupCodeForm button[type=submit]').click();
  await p.locator('#introReminderForm').waitFor({timeout:2500}).catch(async()=>{assert.equal(await p.locator('#phone').getAttribute('data-page'),'Home');});
  assert.equal(await p.evaluate(()=>signed),true);
  await p.goto('https://remindai.invalid/');
  await p.locator('[data-intro=skip]').click();assert.equal(await p.locator('#phone').getAttribute('data-page'),'Home');assert.equal(await p.evaluate(()=>signed),false);
  const preview=process.env.PREVIEW;
  if(preview){
   await p.setViewportSize({width:390,height:820});
   await p.goto(pathToFileURL(preview).href);await p.locator('#openAuthEmail').waitFor();
   assert.equal(await p.locator('#emailAccountForm').count(),0);
   await p.evaluate(()=>document.fonts.ready);
   await p.screenshot({path:process.env.SHOT,animations:'disabled'});
   await p.locator('#openAuthEmail').click();assert.ok(await p.locator('#emailAccountForm').isVisible());
   assert.ok(await p.locator('#accountEmail').isDisabled());
  }
  assert.deepEqual(errors,[]);console.log('Google-first entry, backend unavailable fallback, email-only form, signup OTP, offline Home, interactive preview.');
 }finally{await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
