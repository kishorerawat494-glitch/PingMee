const {chromium}=require('playwright'),assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
 try{
  const p=await b.newPage({viewport:{width:390,height:820},timezoneId:'Asia/Kolkata'}),errors=[];
  const html=fs.readFileSync('app/src/main/assets/interface.html','utf8');
  p.on('pageerror',e=>errors.push(e.message));await p.route('https://remindai.invalid/**',r=>r.fulfill({contentType:'text/html',body:html}));
  await p.addInitScript(()=>{
   window.signed=new URL(location.href).searchParams.get('guest')!=='yes';
   window.fixture={tasks:[],events:[],checklists:[],notifications:true,exact:true,settings:{welcomeSeen:true,uiLocale:'en',theme:'light'},profileTimeZone:'Asia/Kolkata',profileDetails:{}};
   window.RemindNative={state:()=>JSON.stringify(fixture),screen:()=>{},open:()=>{},accountInfo:()=>JSON.stringify({configured:true,signedIn:signed,email:signed?'aarav@example.com':''}),write:(key,data)=>{if(key==='profileDetails')fixture.profileDetails=JSON.parse(data);return '';}};
  });
  await p.goto('https://remindai.invalid/');
  await p.locator('#settingsBtn').click();
  assert.equal(await p.getByText('No name set',{exact:true}).count(),0);
  assert.deepEqual(await p.locator('.profile-data-row dt').allTextContents(),['Name','Email address','Phone number','Country','Time zone']);
  assert.equal(await p.locator('.profile-data-row').getByText('aarav@example.com').count(),1);
  await p.locator('#editProfile').click();
  assert.equal(await p.locator('#profileEmail').getAttribute('readonly'),'');
  assert.equal(await p.locator('#profileForm [name=address]').count(),0);
  await p.locator('#profilePhone').fill('123');
  await p.locator('#profileForm button[type=submit]').click();
  assert.match(await p.locator('#profileFeedback').innerText(),/Enter a valid phone number/);
  await p.locator('#profileName').fill('Aarav Sharma');
  await p.locator('#profilePhone').fill('+91 00000 00000');await p.locator('#profileCountry').selectOption('IN');
  await p.locator('#profileForm button[type=submit]').click();
  assert.deepEqual(await p.evaluate(()=>fixture.profileDetails),{name:'Aarav Sharma',phone:'+91 00000 00000',country:'IN'});
  assert.ok(await p.locator('.profile-person').getByText('India',{exact:true}).isVisible());
  assert.ok(await p.locator('.profile-person').getByText('Asia/Kolkata',{exact:true}).isVisible());
  if(process.env.SHOTS){await p.evaluate(()=>document.fonts.ready);await p.screenshot({path:process.env.SHOTS+'/PingMee_Profile_Details.png'});}
  await p.goto('https://remindai.invalid/?guest=yes');
  await p.locator('[data-intro=skip]').click();await p.locator('#settingsBtn').click();
  assert.equal(await p.locator('.profile-data-row .profile-email-link').count(),0);assert.equal(await p.locator('#openEmailAccount').count(),1);
  assert.equal(await p.getByText('aarav@example.com').count(),0);
  await p.locator('#editProfile').click();assert.equal(await p.locator('#profileEmail').count(),0);
  assert.deepEqual(errors,[]);
  console.log('Profile fields, read-only account email, optional phone validation, country and phone time zone verified. No address field.');
 }finally{await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
