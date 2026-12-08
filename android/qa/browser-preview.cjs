const {chromium}=require('playwright'),assert=require('node:assert/strict'),{pathToFileURL}=require('node:url'),path=require('node:path');
(async()=>{
 const [file,shots]=process.argv.slice(2);
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
 try {
 const p=await b.newPage({viewport:{width:390,height:740}});p.setDefaultTimeout(4000);
 const errors=[],outgoing=[];
 p.on('pageerror',e=>errors.push(e.message));p.on('request',r=>{if(/^https?:/.test(r.url()))outgoing.push(r.url());});
 await p.goto(pathToFileURL(path.resolve(file)).href);
 const click=s=>p.locator(s).click(), heading=s=>p.getByRole('heading',{name:s,exact:true});
 const shot=async n=>{if(shots)await p.screenshot({path:path.join(shots,n+'.png')});};
 const fit=async()=>assert.ok(await p.locator('.intro-screen').evaluate(e=>e.scrollWidth<=e.clientWidth+1));
 await heading('Say it. Set a reminder.').waitFor();await fit();await shot('Board-01-Welcome');
 await click('[data-intro=next]');await heading('Make room for your day').waitFor();
 assert.equal(await p.locator('.intro-tour-cards article').count(),3);await fit();await shot('Board-02-Tour');
 await click('[data-intro=next]');await heading('Log in').waitFor();
 assert.ok(await p.locator('#accountEmail').isDisabled());await fit();await shot('Board-03-Account');
 await click('[data-intro=next]');await heading('Set your first reminder').waitFor();
 assert.equal(await p.locator('#introTask').inputValue(),'');assert.equal(await p.locator('#introTask').getAttribute('placeholder'),'Pick up a parcel');
 await click('[data-intro=example]');assert.equal(await p.locator('#introTime').inputValue(),'18:00');await fit();await shot('Board-04-Reminder');
 await click('[form=introReminderForm]');await heading('Reminder saved').waitFor();
 assert.equal(await p.locator('.intro-progress').getAttribute('aria-valuenow'),'5');
 assert.ok(await p.locator('#introNotifications').isVisible());await fit();await shot('Board-05-Notifications');
 await click('[data-intro=finish]');await p.locator('.home-board').waitFor();await shot('Board-06-Home');
 assert.match(await p.locator('.home-board').innerText(),/Pick up a parcel/);
 const nums=await p.locator('.brief-metrics strong').allTextContents();assert.deepEqual(nums,['0','0','0','0']);
 await click('#settingsBtn');await click('.profile-footer [data-page=Settings]');await click('[data-theme=dark]');assert.equal(await p.locator('#phone').getAttribute('data-dark'),'true');
 await click('#brandHome');assert.equal(await p.locator('#phone').getAttribute('data-page'),'Home');
 await p.reload();await heading('Say it. Set a reminder.').waitFor();
 assert.ok(await p.locator('.intro-progress').isHidden());
 assert.equal(await p.locator('[data-intro=tour]').count(),0);await click('[data-intro=skip]');await click('#previewTour');await click('[data-intro=next]');await heading('Make room for your day').waitFor();
 await p.setViewportSize({width:320,height:610});await fit();
 assert.deepEqual(errors,[]);assert.deepEqual(outgoing,[]);
 console.log('Approved preview sequence: Welcome, three-card tour, safe account preview, first reminder, optional notifications, Home. Verified compact and dark layouts.');
 }finally{await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1});
