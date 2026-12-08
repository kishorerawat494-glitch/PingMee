const {chromium}=require('playwright'),assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
 try{
  const p=await b.newPage({viewport:{width:390,height:844}}),errors=[];
  p.setDefaultTimeout(3500);p.on('pageerror',e=>errors.push(e.message));
  const html=fs.readFileSync('app/src/main/assets/interface.html','utf8');
  await p.route('https://remindai.invalid/**',r=>r.fulfill({contentType:'text/html',body:html}));
  await p.addInitScript(()=>{
    window.signed=!location.search.includes('guest');
    window.fixture={tasks:[],events:[],checklists:[],notifications:true,exact:true,settings:{welcomeSeen:true,setupLanguageSeen:true,uiLocale:'en',theme:'light'},profileDetails:{},reminderBackupStatus:'Not backed up'};
    window.backupClicks=0;
    window.RemindNative={state:()=>JSON.stringify(fixture),screen(){},open(){},accountInfo:()=>JSON.stringify({configured:true,signedIn:signed,email:signed?'test@example.test':''}),familyConfigured:()=>true,reminderBackup(){backupClicks++;},write(){return '';}};
  });
  await p.goto('https://remindai.invalid/');
  await p.locator('#settingsBtn').click();
  const button=p.locator('#toggleReminderBackup');
  await button.click();
  assert.equal(await p.evaluate(()=>backupClicks),1);
  await p.evaluate(()=>{fixture.reminderBackupEnabled=true;fixture.reminderBackupStatus='Backed up';window.refreshNative();});
  assert.equal(await button.innerText(),'Pause backup');
  assert.equal(await p.getByText('Backed up',{exact:true}).count(),1);
  await p.goto('https://remindai.invalid/?guest');
  const skip=p.locator('[data-intro=skip]').first();
  if(await skip.isVisible())await skip.click();
  await p.locator('#settingsBtn').click();
  assert.equal(await button.count(),0);
  assert.deepEqual(errors,[]);
  console.log('PASS: backup UI and native bridge for signed-in users; guests not offered backup');
 }finally{await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
