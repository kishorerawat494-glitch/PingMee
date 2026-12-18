import assert from 'node:assert/strict';
import {chromium} from 'playwright';
import {handleForm} from '../supabase/functions/pingmee-website-forms/forms.mjs';
const origin=process.env.PINGMEE_PREVIEW??'http://127.0.0.1:4186';
const productionOrigin='https://www.pingmeeapp.in';
const waitlist=new Set(), contact=[];
const write=async(kind,payload)=>{
 if(!available)throw Error('Storage down');
 if(kind==='waitlist')waitlist.add(payload.email);
 else contact.push(payload);
 return 'ok';
};
let available=false;
const browser=await chromium.launch({executablePath:process.env.CHROMIUM_PATH,headless:true,args:['--no-sandbox']});
for(const width of [320,390,768,801,1440]){
 const page=await browser.newPage({viewport:{width,height:850},locale:width===390?'hi-IN':'en-GB',reducedMotion:'reduce'});
 page.setDefaultTimeout(5500);console.log("Checking",width);
 const errors=[]; page.on('pageerror',error=>errors.push(error.message));
 await page.route('**/functions/v1/pingmee-website-forms?*',async route=>{
  const req=route.request(),method=req.method();
  const headers={...await req.allHeaders(),origin:productionOrigin};
  const r=await handleForm(new Request(req.url(),{method,body:method==='POST'?req.postData():undefined,headers}),write);
  await route.fulfill({status:r.status,headers:{...Object.fromEntries(r.headers),'access-control-allow-origin':origin},body:await r.text()});
 });
 await page.goto(origin+'/features/');
 const nav=page.locator('.global-top');
 await page.evaluate(()=>window.scrollTo(0,600));
 assert.equal(Math.round((await nav.boundingBox()).y),0);
 assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth <= innerWidth),width);
 if(width<=800){
  assert.ok(await nav.locator('.header-launch').isVisible());
  const summary=page.locator('[data-nav-drawer] summary');
  await summary.click();
  assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth <= innerWidth),width);
  assert.equal(await page.locator('nav[aria-label="Mobile navigation"] a').count(),4);
  assert.equal(await nav.locator('.mobile-launch').getAttribute('href'),'/#early-access');
  await page.keyboard.press('Escape');assert.equal(await page.locator('[data-nav-drawer]').evaluate(el=>el.open),false);
  await summary.click();await nav.locator('.mobile-launch').click();
 }else{
  assert.ok(await nav.locator('.header-launch').isVisible());
  assert.equal(await nav.locator('.global-desktop-nav a').count(),4);
  await nav.locator('.header-launch').click();
 }
 await page.waitForURL('**/#early-access');
 await page.locator('#launch-email:focus').waitFor();
 assert.equal(await page.locator('main h1').innerText(),'One sentence. Two reminders.');
 assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth <= innerWidth),width);
 assert.equal(await page.locator('html').getAttribute('lang'),'en');
 assert.equal(await page.locator('.split-quote q').innerText(),'Tomorrow, send the invoice at 10:30 am and pay the Wi-Fi bill at 8 pm.');
 assert.equal(await page.getByRole('button',{name:'Try Hinglish'}).count(),0);
 await page.getByLabel('Invoice time').fill('11:15');
 await page.getByRole('button',{name:'Confirm example times'}).click();
 assert.equal(await page.locator('[data-split-time]').first().innerText(),'Tomorrow · 11:15 AM');
 assert.equal(await page.locator('[data-phone-preview-time=invoice]').innerText(),'Tomorrow · 11:15 AM');
 assert.match(await page.locator('[data-split-status]').innerText(),/No alarms were set/);
 await page.locator('.hero-how').click();await page.waitForURL('**/#home-reminder-flow');
 assert.ok((await page.locator('#home-reminder-flow').boundingBox()).y>=60);
 await page.locator('.home-answers-list summary').last().click();
 assert.ok(await page.locator('.home-answers-list details').last().evaluate(el=>el.open));
 await page.goto(origin+'/faq/');
 await page.getByRole('searchbox').fill('airplane');
 assert.equal(await page.locator('main details.faq:visible').count(),1);
 await page.getByRole('searchbox').fill('');
 await page.getByText("How can I hear about the Android release?",{exact:true}).click();
 await page.locator('main').getByRole('link',{name:'Get Early Access'}).click();
 await page.waitForURL('**/#early-access');
 await page.goto(origin+'/help/');
 assert.ok(await page.getByRole('navigation',{name:'Start with what went wrong'}).isVisible());
 if(width===390 || width===1440){
  await page.goto(origin+'/#early-access');
  const email=page.locator('#launch-email'),submit=page.locator('[data-waitlist] button');
  await email.fill('invalid');await submit.click();assert.equal(await email.getAttribute('aria-invalid'),'true');
  available=false;await email.fill('example+'+width+'@example.org');await submit.click();await page.locator('#launch-status[data-state=error]').waitFor();
  assert.equal(await email.inputValue(),'example+'+width+'@example.org');
  available=true;await submit.click();await page.locator('#launch-status[data-state=success]').waitFor();
  await page.goto(origin+'/contact/');
  await page.locator('#contact-name').fill('Local browser test');
  await page.locator('#contact-email').fill('example+'+width+'@example.org');
  await page.locator('#contact-topic').selectOption('support');
  await page.locator('#contact-message').fill('Local test storage only.');
  await page.getByRole('button',{name:'Send message'}).click();
  await page.getByText('Message received.',{exact:false}).waitFor();
  assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),width);
 }
 assert.deepEqual(errors,[]);await page.close();console.log(width+'px passed');
}
assert.equal(waitlist.size,2);
assert.equal(contact.length,2);
await browser.close();
