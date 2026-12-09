const {chromium}=require('playwright'),assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
 const browser=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
 const html=fs.readFileSync('app/src/main/assets/interface.html','utf8');
 try{
  const page=await browser.newPage({viewport:{width:320,height:600}});
  const errors=[],network=[];
  page.on('pageerror', e=>errors.push(e.message));
  await page.route('**/*',r=>new URL(r.request().url()).host==='remindai.invalid'
    ?r.fulfill({contentType:'text/html',body:html})
    :(network.push(r.request().url()),r.abort()));
  await page.addInitScript(()=>{
   const lang=new URL(location.href).searchParams.get('lang');
   window.calls=[];
   window.RemindNative={state:()=>JSON.stringify({tasks:[],events:[],checklists:[],notifications:false,exact:false,marketLanguage:lang,actionBinding:'fixture',settings:{}}),
     open:(...args)=>calls.push(['open',...args]),write:(...args)=>calls.push(['write',...args]),screen:()=>{},utilitySessionLeaseV3:()=> 'fixture',pilotEnabled:()=>false};
  });
  for(const lang of ['en','hi','ru','es','pt','fr','de','ar','id','zh','ja']){
   await page.goto('https://remindai.invalid/?lang='+lang);
   assert.equal(await page.locator('.tour-review').getAttribute('lang'),lang);
   assert.equal(await page.locator('.tour-review').getAttribute('dir'),lang==='ar'?'rtl':'ltr');
   assert.equal(await page.locator('.tour-features li').count(),6);
   assert.equal(await page.locator('[data-intro=account]').count(),0);
   assert.ok(await page.locator('.tour-review').evaluate(node=>node.scrollWidth<=node.clientWidth+1));
   assert.equal(await page.locator('#introNotifications').count(),0);
   assert.deepEqual(await page.evaluate(()=>calls.filter(c=>c[1]!=='speech-stop')),[]);
   if(lang==='en'||lang==='hi'){
    await page.locator('#introHeading').waitFor();
    assert.match(await page.locator('#introHeading').innerText(),lang==='hi'?/हम याद दिलाएँगे/:/We’ll remind you/);
    if(process.env.SHOTS)await page.screenshot({path:process.env.SHOTS+'/Welcome_'+lang+'.png'});
   }
   await page.locator('[data-intro=next]').click();
   assert.equal(await page.getByRole('progressbar').getAttribute('aria-valuenow'),'2');
   assert.ok(await page.locator('.tour-review').evaluate(node=>node.scrollWidth<=node.clientWidth+1));
   await page.locator('[data-intro=tour-type]').click();
   assert.equal(await page.locator('#introReminderForm').count(),1);
  }
  assert.deepEqual(errors,[]);assert.deepEqual(network,[]);
  console.log('11 locales at 320px, RTL, feature descriptions, no permissions or writes, then Speak and manual Review; no network or JS errors.');
 }finally{await browser.close()}
})().catch(e=>{console.error(e);process.exitCode=1});
