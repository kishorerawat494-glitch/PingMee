import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {DatabaseSync} from 'node:sqlite';
import {chromium} from 'playwright';
import {onRequest as waitlist} from '../functions/api/waitlist.js';
import {onRequest as contact} from '../functions/api/contact.js';
const origin=process.env.PINGMEE_PREVIEW??'http://127.0.0.1:4186';
const db=new DatabaseSync(':memory:');
db.exec(readFileSync(new URL('../migrations/0001_pingmee_forms.sql',import.meta.url),'utf8'));
const env={PINGMEE_FORMS:{prepare(sql){return {bind(...args){return {async run(){db.prepare(sql).run(...args);return {success:true};}};}};}}};
let available=false;
const browser=await chromium.launch({executablePath:process.env.CHROMIUM_PATH,headless:true,args:['--no-sandbox']});
for(const width of [320,390,768,801,1440]){
 const page=await browser.newPage({viewport:{width,height:850},reducedMotion:'reduce'});
 page.setDefaultTimeout(5500);console.log("Checking",width);
 const errors=[]; page.on('pageerror',error=>errors.push(error.message));
 await page.route('**/api/*',async route=>{
  const req=route.request(),url=req.url();
  const r=await (url.endsWith('/contact')?contact:waitlist)({env:available?env:{},request:new Request(url,{method:req.method(),body:req.postData(),headers:await req.allHeaders()})});
  await route.fulfill({status:r.status,headers:Object.fromEntries(r.headers),body:await r.text()});
 });
 await page.goto(origin+'/features/');
 const nav=page.locator('.global-top');
 await page.evaluate(()=>window.scrollTo(0,600));
 assert.equal(Math.round((await nav.boundingBox()).y),0);
 assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth <= innerWidth),width);
 if(width<=800){
  const summary=page.locator('[data-nav-drawer] summary');
  await summary.click();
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
 assert.equal(await page.locator('main h1').innerText(),'One sentence. Two reminders.');
 assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth <= innerWidth),width);
 await page.getByRole('button',{name:'Try Hinglish'}).click();
 assert.ok(await page.locator('[data-split-hinglish]').isVisible());
 await page.locator('.hero-how').click();await page.waitForURL('**/#home-reminder-flow');
 assert.ok((await page.locator('#home-reminder-flow').boundingBox()).y>=60);
 await page.locator('.home-answers-list summary').last().click();
 assert.ok(await page.locator('.home-answers-list details').last().evaluate(el=>el.open));
 await page.goto(origin+'/faq/');
 await page.getByRole('searchbox').fill('airplane');
 assert.ok(await page.locator('main details.faq:visible').count()<7);
 await page.getByRole('searchbox').fill('');
 await page.getByText("How can I hear about the Android release?",{exact:true}).click();
 await page.getByRole('link',{name:'Check Android availability'}).click();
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
assert.equal(db.prepare('SELECT count(*) AS n FROM waitlist_signups').get().n,2);
assert.equal(db.prepare('SELECT count(*) AS n FROM contact_submissions').get().n,2);
await browser.close();db.close();
