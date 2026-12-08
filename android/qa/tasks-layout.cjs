const {chromium}=require('playwright'),a=require('node:assert/strict'),fs=require('node:fs');
(async()=>{const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
try{
 const p=await b.newPage({viewport:{width:390,height:760},timezoneId:'Asia/Kolkata'}),errs=[];
 p.setDefaultTimeout(3000);p.on('pageerror',e=>errs.push(e.message));
 const html=fs.readFileSync('app/src/main/assets/interface.html','utf8');
 await p.route('**/*',r=>r.request().url().startsWith('https://remindai.invalid/')?r.fulfill({contentType:'text/html',body:html}):r.abort());
 await p.addInitScript(()=>{
  window.fixture={tasks:[],events:[],checklists:[],settings:{welcomeSeen:true,uiLocale:'en',theme:'light'},notifications:true,exact:true};
  window.RemindNative={state:()=>JSON.stringify(fixture),screen:()=>{},open:()=>{},accountInfo:()=>JSON.stringify({configured:true,signedIn:true})};
 });
 await p.clock.setFixedTime(new Date('2026-12-06T08:00:00Z'));await p.goto('https://remindai.invalid/');
 await p.locator('#nav [data-page=Tasks]').click();
 a.ok(await p.locator('.tasks-empty-robot').isVisible());a.ok(await p.locator('#manualBtn').isVisible());
 if(process.env.TASK_PNG) await p.screenshot({path:process.env.TASK_PNG});
 await p.locator('#manualBtn').click();await p.locator('#reviewForm').waitFor();await p.locator('#panel [data-close]').click();
 await p.evaluate(()=>{fixture.tasks.push({id:'1',title:'Call Riya',date:days(0),time:'17:00',priority:'high',done:false},{id:'2',title:'Pick up parcel',date:days(1),time:'17:00',priority:'medium',done:false});refreshNative();});
 a.equal(await p.locator('#refSearchResults .art-task').count(),2);
 await p.locator('[data-filter=Upcoming]').click();a.equal(await p.locator('#refSearchResults .art-task').count(),1);
 await p.locator('#refTaskSearch').fill('missing');a.match(await p.locator('#refSearchResults').innerText(),/No matching tasks/);
 await p.locator('#clearTaskSearch').click();a.equal(await p.locator('#refSearchResults .art-task').count(),1);
 await p.locator('[data-filter=High]').click();a.match(await p.locator('#refSearchResults').innerText(),/Call Riya/);
 await p.setViewportSize({width:320,height:640});
 await p.evaluate(()=>{fixture.settings.theme='dark';fixture.settings.uiLocale='hi';refreshNative();});
 a.ok(await p.locator('.tasks-page').evaluate(el=>el.scrollWidth<=el.clientWidth+1));a.equal(await p.locator('#phone').getAttribute('data-dark'),'true');a.deepEqual(errs,[]);
 console.log('Tasks: empty and populated states, filters, clear search, Add task, narrow Hindi dark frame.');
}finally{await b.close();}})().catch(e=>{console.error(e);process.exitCode=1});
