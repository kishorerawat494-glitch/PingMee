import {chromium} from 'playwright';
import assert from 'node:assert/strict';
import {readFile,mkdir} from 'node:fs/promises';
import path from 'node:path';
const origin='https://site-preview.test';
let options={headless:true};
if(process.env.CHROMIUM_MODULE){
 const c=(await import(process.env.CHROMIUM_MODULE)).default;
 options={...options,executablePath:await c.executablePath(),args:c.args};
}
const browser=await chromium.launch(options);
const types={'.html':'text/html; charset=utf-8','.js':'application/javascript','.css':'text/css','.png':'image/png','.webp':'image/webp','.mp4':'video/mp4','.ttf':'font/ttf'};
const routes=['/','/features/','/faq/','/how-it-works/','/guide/','/family/','/offline/','/help/','/privacy/','/terms/','/delete-account/','/about/','/contact/','/speak/','/reminders/','/planner/','/events/','/plans/','/developer/','/speak/multiple-voice-reminders/','/reminders/lock-screen-alerts/','/planner/plan-around-an-appointment/','/events/yearly-birthday-reminders/','/family/delivery-status/','/offline/test-offline-reminders/'];
const errors=[];
async function wire(p){
 p.on('pageerror',e=>errors.push(e.message));
 await p.route('**/*',async route=>{
  const u=new URL(route.request().url());
  if(u.origin!==origin){errors.push('Unexpected external request '+u.origin);await route.abort();return;}
  const pathname=u.pathname.endsWith('/')?u.pathname+'index.html':u.pathname;
  try{
   const bytes=await readFile(path.join('dist',pathname));
   await route.fulfill({body:bytes,contentType:types[path.extname(pathname)]??'application/octet-stream',
     headers:{'content-security-policy':"default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self'; font-src 'self'; connect-src 'self'; object-src 'none'; base-uri 'self'; frame-ancestors 'none'; form-action 'none'"}});
  }catch(e){errors.push('Missing '+pathname);await route.fulfill({status:404,body:'not found'});}
 });
}
try {
 const p=await browser.newPage({viewport:{width:1440,height:1100},reducedMotion:'reduce'});
 await wire(p);
 if(process.env.SCREENSHOTS)await mkdir(process.env.SCREENSHOTS,{recursive:true});
 for(const url of routes){
  const r=await p.goto(origin+url);assert.equal(r.status(),200,url);
  assert.ok(await p.locator('h1').isVisible(),url);
  assert.ok(await p.locator('header img').evaluate(i=>i.complete&&i.naturalWidth>0));
  if(url==='/how-it-works/')await p.getByRole('button',{name:'Review reminder'}).waitFor();
  if(process.env.SCREENSHOTS&&['/','/how-it-works/','/privacy/','/terms/','/contact/','/features/','/reminders/','/plans/'].includes(url))await p.screenshot({path:process.env.SCREENSHOTS+'/desk-'+(url.split('/')[1]||'home')+'.png',fullPage:true});
 }
 await p.goto(origin+'/'); await p.evaluate(()=>document.fonts.ready); assert.ok(await p.evaluate(()=>document.fonts.check('700 24px Manrope')));
 assert.ok(await p.locator('.hero .preview-brand img').evaluate(img=>img.complete&&img.naturalWidth>0));
 assert.equal(await p.locator('.hero .hero-badge-bottom').count(),0,'No overlay may cover the phone');
 assert.ok(await p.locator('.home-hero-visual').evaluate(el=>getComputedStyle(el).backgroundImage.includes('home-hero-studio.webp')));
 for(const width of [320,390,768,1024]){
  await p.setViewportSize({width,height:850});
  for(const url of routes){
   await p.goto(origin+url);assert.ok(await p.evaluate(()=>document.documentElement.scrollWidth <= innerWidth+1),url+' @ '+width);
   if(process.env.SCREENSHOTS&&width===390&&['/','/how-it-works/','/privacy/','/terms/','/contact/','/features/','/reminders/','/plans/'].includes(url)){if(url==='/how-it-works/')await p.getByRole('button',{name:'Review reminder'}).waitFor();await p.screenshot({path:process.env.SCREENSHOTS+'/mob-'+(url.split('/')[1]||'home')+'.png',fullPage:true});}
  }
 }
 await p.goto(origin+'/how-it-works/');
 const button=name=>p.getByRole('button',{name,exact:true});
 const status=()=>p.locator('.step-status').innerText();
 for(const [name,expected] of [['Review reminder','Review reminder'],['Save reminder','Tasks'],['Show sample alert','Reminder due'],['Mark done','Done']]){await button(name).click();assert.ok((await status()).endsWith(expected));}
 await button('Replay from start').click();assert.ok((await status()).startsWith('Step 1'));
 await button('Play').click();await p.waitForFunction(()=>document.querySelector('.step-status')?.textContent?.includes('Step 2'));
 await button('Pause').click();
 const stopped=await status();await p.waitForTimeout(2350);assert.equal(await status(),stopped);
 await p.goto(origin+'/how-it-works/#family');await button('Review assignment').click();await button('Send sample reminder').click();
 assert.ok(await p.getByText('Saved · Waiting for the other phone').isVisible());
 await button('Simulate sync').click();assert.ok((await status()).endsWith('Delivered'));
 for(const [label,action,result] of [['Tasks','Save task','Tasks'],['Planner','Open Friday','Friday'],['Events','Save event','Events']]){await p.locator('.phone-tabs').getByRole('button',{name:label,exact:true}).click();await button(action).click();assert.ok((await status()).endsWith(result));}
 await p.goto(origin+'/reminders/');
 await p.getByRole('link',{name:'Try a sample reminder'}).click();
 assert.equal(new URL(p.url()).hash,'#manual');
 await p.getByRole('button',{name:'Save task',exact:true}).waitFor({state:'visible'});
 await p.goto(origin+'/speak/');
 await p.locator('#feature-questions summary').first().click();
 assert.ok(await p.locator('#feature-questions details').first().evaluate(x=>x.open));
 await p.goto(origin+'/plans/');
 assert.ok(await p.getByText('Planned · not on sale').isVisible());
 assert.equal(await p.locator('.plan-card').count(),2);
 await p.goto(origin+'/help/');await p.locator('summary').first().click();assert.ok(await p.locator('details').first().evaluate(x=>x.open));
 const noJs=await browser.newPage({javaScriptEnabled:false,viewport:{width:390,height:840}});await wire(noJs);
 for(const url of ['/','/privacy/','/delete-account/','/how-it-works/']){await noJs.goto(origin+url);assert.ok(await noJs.locator('h1').isVisible());}
 assert.ok(await noJs.getByText('What each walkthrough shows').isVisible());
 assert.deepEqual(errors,[]);console.log('Browser QA passed: 25 routes × 5 widths, Speak/Family/Planner/Tasks/Events, Play/Pause/Replay, legal and demo transcript without JavaScript, no missing or external assets.');
}finally{await browser.close();}
