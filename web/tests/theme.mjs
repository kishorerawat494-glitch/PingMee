import assert from 'node:assert/strict';
import {readFile,mkdir} from 'node:fs/promises';
import path from 'node:path';
import {chromium} from 'playwright';
const origin='https://pingmee-theme.test';
const opts={headless:true};
if(process.env.CHROMIUM_MODULE){const c=(await import(process.env.CHROMIUM_MODULE)).default;opts.executablePath=await c.executablePath();opts.args=c.args;}
const browser=await chromium.launch(opts);
const errors=[];
const types={'.html':'text/html','.js':'application/javascript','.css':'text/css','.png':'image/png','.webp':'image/webp','.ttf':'font/ttf'};
async function wire(page){
 page.on('pageerror',e=>errors.push(e.message));
 await page.route('**/*',async r=>{
  const u=new URL(r.request().url());
  assert.equal(u.origin,origin);
  const k=u.pathname.endsWith('/')?u.pathname+'index.html':u.pathname;
  await r.fulfill({body:await readFile('dist'+k),contentType:types[path.extname(k)]??'application/octet-stream',headers:{'content-security-policy':"default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self'; font-src 'self'; connect-src 'self'; form-action 'none'"}});
 });
}
async function shot(p,name){if(process.env.SCREENSHOTS){await mkdir(process.env.SCREENSHOTS,{recursive:true});await p.screenshot({path:process.env.SCREENSHOTS+'/'+name+'.png',fullPage:true});}}
const root=p=>p.locator('html');
const picker=p=>p.getByRole('switch',{name:'Night mode'});
const body=p=>p.locator('body').evaluate(e=>getComputedStyle(e).backgroundColor);
try {
 const p=await browser.newPage({colorScheme:'light',viewport:{width:1440,height:900},reducedMotion:'reduce'});await wire(p);
 await p.goto(origin+'/'); await picker(p).waitFor();
 assert.ok(await picker(p).locator('.theme-moon').isVisible());
 assert.equal(await picker(p).getAttribute('aria-checked'),'false');
 const day=await body(p);
 await p.emulateMedia({colorScheme:'dark'});
 const night=await body(p);assert.notEqual(night,day,'System responds to OS setting');
 await picker(p).click();assert.equal(await body(p),day);
 await picker(p).click();assert.equal(await body(p),night);
 await p.goto(origin+'/privacy/');await picker(p).waitFor();assert.equal(await picker(p).getAttribute('aria-checked'),'true');
 await p.reload();assert.equal(await root(p).getAttribute('data-theme'),'night');
 const checks=['/','/features/','/privacy/','/how-it-works/','/reminders/','/help/'];
 for(const width of [320,390,768,1024,1440]){
  await p.setViewportSize({width,height:900});
  for(const route of checks){
   await p.goto(origin+route);assert.equal(await body(p),night,route);
   assert.ok(await p.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1),route+' '+width);
   assert.ok(await picker(p).isVisible());
   const footer=p.locator('footer.site-footer');
   assert.equal(await footer.count(),1);
   assert.equal(await footer.getByRole('link',{name:'support@pingmeeapp.in'}).getAttribute('href'),'mailto:support@pingmeeapp.in');
   assert.equal(await footer.getByRole('link',{name:'Delete account'}).getAttribute('href'),'/delete-account/');

   if(route==='/' && [320,390,1440].includes(width)){
    const use = p.locator('.home-use-cases');
    assert.equal(await use.locator('.use-case').count(),4);
    assert.ok(await use.locator('.use-link').evaluateAll(es=>es.every(e=>e.getBoundingClientRect().height>=44)));
    const primary = p.getByRole('link',{name:'Watch a reminder',exact:true});
    await primary.click();
    assert.equal(new URL(p.url()).hash,'#home-reminder-film');
    assert.ok(await p.locator('.home-walkthrough video').isVisible());
    if(process.env.SCREENSHOTS) await use.screenshot({path:process.env.SCREENSHOTS+'/components-night-'+width+'.png'});
    await picker(p).click();
    assert.equal(await body(p),day);
    assert.ok(await p.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1));
    if(process.env.SCREENSHOTS) await use.screenshot({path:process.env.SCREENSHOTS+'/components-day-'+width+'.png'});
    await picker(p).click();
    assert.equal(await body(p),night);
   }
   if(route==='/'){
    assert.ok(await p.locator('.hero-visual').evaluate(el=>{
      const panel=el.getBoundingClientRect(), phone=el.querySelector('.phone').getBoundingClientRect();
      const pics=[...el.querySelectorAll('.grip-back,.grip-front')];
      return pics.length===2 && pics.every(i=>i.complete&&i.naturalWidth>0)
       && phone.left>=panel.left-1&&phone.right<=panel.right+1&&phone.top>=panel.top-1&&phone.bottom<=panel.bottom+1;
    }), 'Correct photo grip and full phone should render at '+width);
   }
   if(width===390&&['/','/features/'].includes(route) || width===1440&&['/','/privacy/'].includes(route))await shot(p,'night-'+width+'-'+(route.split('/')[1]||'home'));
  }
 }
 for(const width of [320,390]){
  await p.setViewportSize({width,height:844});
  await p.goto(origin+'/');
  assert.equal(await picker(p).count(),1);
  assert.equal((await picker(p).textContent()).trim(),'');
  assert.equal(await p.getByLabel('Theme options').count(),0);
  assert.ok(await picker(p).evaluate(el=>{
   const r=el.getBoundingClientRect();
   return r.left>=0&&r.right<=innerWidth&&r.height>=44&&el.contains(document.elementFromPoint(r.left+r.width/2,r.top+r.height/2));
  }), 'Single switch has an unobstructed mobile touch target at '+width);
 }
 await p.goto(origin+'/help/');
 const contrast=await p.evaluate(()=>{
  const e=document.querySelector('.faq summary'), bg=getComputedStyle(e.parentElement).backgroundColor, fg=getComputedStyle(e).color;
  const lum=v=>v.match(/[\d.]+/g).slice(0,3).map(Number).map(x=>x/255).map(x=>x<=.04045?x/12.92:((x+.055)/1.055)**2.4).reduce((a,x,i)=>a+x*[.2126,.7152,.0722][i],0);
  const a=lum(fg),b=lum(bg);return(Math.max(a,b)+.05)/(Math.min(a,b)+.05);
 });
 assert.ok(contrast>=4.5,contrast);
 await picker(p).focus();
 await p.keyboard.press('Space');assert.equal(await body(p),day);
 assert.equal(await picker(p).getAttribute('aria-checked'),'false');
 assert.equal(await picker(p).getAttribute('title'),'Switch to Night mode');
 assert.equal(await p.locator('.theme-moon').isVisible(),true);
 assert.equal(await p.locator('.theme-sun').isVisible(),false);
 await p.keyboard.press('Enter');assert.equal(await body(p),night);
 assert.equal(await p.locator('.theme-sun').isVisible(),true);
 assert.equal(await p.locator('.theme-moon').isVisible(),false);
 const nojs=await browser.newPage({javaScriptEnabled:false,colorScheme:'dark'});await wire(nojs);await nojs.goto(origin+'/privacy/');assert.equal(await body(nojs),night);assert.equal(await picker(nojs).count(),0);
 assert.deepEqual(errors,[]);
 console.log('Theme QA passed: system change, saved override, reload/navigation, six pages × five widths, contrast, and no-JS fallback.');
}finally{await browser.close();}
