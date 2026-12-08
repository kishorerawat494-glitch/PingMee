const {chromium}=require('playwright'),assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
 try {
 const p=await b.newPage({viewport:{width:360,height:600}});p.setDefaultTimeout(3500);
 const html=fs.readFileSync('app/src/main/assets/interface.html','utf8'),errors=[];
 p.on('pageerror',e=>errors.push(e.message));
 await p.route('**/*',r=>r.request().url().startsWith('https://remindai.invalid/')?r.fulfill({contentType:'text/html',body:html}):r.abort());
 await p.addInitScript(()=>{
  let signed=sessionStorage.getItem('qaSigned')==='yes';
  const state={tasks:[],events:[],checklists:[],settings:{welcomeSeen:true,uiLocale:'en'},notifications:true,exact:true};
  window.calls=[];window.googleTaps=0;window.googleEnabled=false;
  window.RemindNative={state:()=>JSON.stringify(state),screen:()=>{},open:()=>{},accountInfo:()=>JSON.stringify({configured:true,signedIn:signed,googleEnabled:window.googleEnabled,email:signed?'test@example.test':''}),
    write:(kind,data)=>{if(kind==='settings')state.settings=JSON.parse(data);return '';},
    googleAccount:()=>{googleTaps++;queueMicrotask(()=>accountResult('Google sign-in is unavailable. Use your email instead.'));},
    signupCode:(action,email,code)=>{calls.push(['otp',action,email,code.length]);queueMicrotask(()=>{
      if(action==='resend')window.accountResult('If your email is awaiting confirmation, a new message is on its way.');
      else if(code==='012345'){signed=true;sessionStorage.setItem('qaSigned','yes');window.accountResult('Signed in.');}
      else window.accountResult('That code is invalid or expired. Check it or request a new one.');
    });},
    emailAccount:(mode,email,password)=>{calls.push([mode,email,password.length]);setTimeout(()=>{
      if(mode==='signup')window.accountResult('Check your email to confirm, then sign in.');
      if(mode==='signin'){signed=true;sessionStorage.setItem('qaSigned','yes');window.accountResult('Signed in.');}
      if(mode==='logout'){signed=false;sessionStorage.removeItem('qaSigned');window.accountResult('Signed out.');}
    },0);}
  };
 });
 const click=s=>p.locator(s).click();
 await p.goto('https://remindai.invalid/');
 assert.equal(await p.locator('.intro-progress').isHidden(),true);
 assert.ok(await p.locator('#openEmailAccount').isVisible());assert.ok(await p.locator('#createEmailAccount').isVisible());
 await click('#createEmailAccount');assert.equal(await p.locator('#introHeading').innerText(),'Create account');
 assert.equal(await p.locator('#accountPassword').getAttribute('autocomplete'),'new-password');
 assert.equal(await p.locator('#continueGoogle').isDisabled(),true);assert.ok(await p.locator('#googleUnavailable').isVisible());
 assert.equal(await p.getByRole('button',{name:'Continue as guest'}).count(),0);
 await p.locator('#accountSwitch').scrollIntoViewIfNeeded();assert.ok(await p.locator('#accountSwitch').isVisible());
 await p.evaluate(()=>{window.googleEnabled=true;window.accountProvidersChanged();});
 await click('#continueGoogle');await p.locator('#accountFeedback').filter({hasText:'Google sign-in is unavailable'}).waitFor();
 await p.evaluate(()=>{window.googleEnabled=false;window.accountProvidersChanged();});
 assert.equal(await p.locator('#continueGoogle').isDisabled(),true);assert.ok(await p.locator('#googleUnavailable').isVisible());
 assert.equal(await p.evaluate(()=>googleTaps),1);assert.ok(await p.locator('#emailAccountForm button[type=submit]').isEnabled());
 await click('[data-intro=back]');assert.ok(await p.locator('#openEmailAccount').isVisible());

 assert.equal(await p.locator('[data-intro=tour]').count(),0);
 await p.evaluate(()=>{introReturning=false;paintIntro()});await click('[data-intro=next]');
 assert.equal(await p.locator('.intro-tour-cards article').count(),3);
 await click('[data-intro=next]');
 assert.equal(await p.locator('#accountPassword').getAttribute('type'),'password');
 await click('[data-auth-tab=signup]');
 assert.equal(await p.locator('[data-auth-tab=signup]').getAttribute('aria-selected'),'true');
 assert.ok(await p.locator('#accountPasswordHelp').isVisible());
 assert.equal(await p.getByRole('button',{name:'Continue as guest'}).count(),0);
 await click('#accountPasswordToggle');assert.equal(await p.locator('#accountPassword').getAttribute('type'),'text');
 await click('#accountPasswordToggle');assert.equal(await p.locator('#accountPassword').getAttribute('type'),'password');
 await p.locator('#accountEmail').fill('test@example.test');await p.locator('#accountPassword').fill('sample-test-only');
 await click('#emailAccountForm button[type=submit]');
 await p.getByRole('heading',{name:'Verify email'}).waitFor();
 assert.equal(await p.locator('#otpEmail').inputValue(),'test@example.test');
 assert.equal(await p.locator('#accountPassword').count(),0);
 await click('#otpResend');
 assert.match(await p.locator('#accountFeedback').innerText(),/wait a minute/i);
 await p.evaluate(()=>{otpResendAfter=0});await click('#otpResend');
 await p.getByText('If your email is awaiting confirmation, a new message is on its way.').waitFor();
 await p.locator('#otpCode').fill('555555');await click('#signupCodeForm button[type=submit]');
 await p.getByText('That code is invalid or expired. Check it or request a new one.').waitFor();
 assert.equal(await p.locator('#otpCode').inputValue(),'');
 await click('#otpBack');await click('#otpOpen');
 assert.equal(await p.locator('#otpEmail').inputValue(),'test@example.test');
 await p.locator('#otpCode').fill('012345');await click('#signupCodeForm button[type=submit]');
 await p.locator('#introReminderForm').waitFor();await click('[data-intro=skip]');
 await p.reload();assert.equal(await p.locator('.intro-screen').count(),0);
 await click('#settingsBtn');assert.ok(await p.locator('#openEmailAccount').isVisible());await click('#openEmailAccount');assert.equal(await p.locator('#emailAccountScreen').getByText('test@example.test').count(),1);
 await click('#accountEnd');await p.locator('#emailAccountForm').waitFor();
 assert.deepEqual(errors,[]);console.log('Android bridge fixture: signup verification code, resend throttle, wrong code, resume, successful verification, restart and sign out.');
 }finally{await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
