import assert from 'node:assert/strict';
import {chromium} from 'playwright';
import {handleForm} from '../server/forms.mjs';
const preview=new URL(process.env.PINGMEE_PREVIEW??'http://127.0.0.1:4186');
assert.ok(['http:','https:'].includes(preview.protocol)&&['127.0.0.1','localhost','[::1]'].includes(preview.hostname),
 'Only run launch-browser against a local preview.');
const origin=preview.origin;
// Never send browser test submissions to a live endpoint.
const project='https://mock-pingmee-forms.invalid';
const env={SUPABASE_URL:project,SUPABASE_SERVICE_ROLE_KEY:'sb_secret_mock'};
const waitlistRows=new Map();
const contactRows=[];
const mockedSupabase=async (url,request)=>{
 assert.equal(request.method,'POST');
 assert.equal(request.headers.apikey,env.SUPABASE_SERVICE_ROLE_KEY);
 assert.equal(request.headers.Authorization,undefined);
 const payload=JSON.parse(request.body);
 if(url===project+'/rest/v1/rpc/pingmee_web_join_waitlist'){
  const created=!waitlistRows.has(payload.p_email);
  if(created) waitlistRows.set(payload.p_email,payload);
  return Response.json({created});
 }
 assert.equal(url,project+'/rest/v1/rpc/pingmee_web_record_contact');
 contactRows.push(payload);
 return Response.json({created:true});
};
let available=false;
const browser=await chromium.launch({executablePath:process.env.CHROMIUM_PATH,headless:true,args:['--no-sandbox']});
for(const width of [320,390,768,801,1440]){
 const page=await browser.newPage({viewport:{width,height:850},reducedMotion:'reduce',serviceWorkers:'block'});
 page.setDefaultTimeout(5500);console.log("Checking",width);
 const errors=[]; page.on('pageerror',error=>errors.push(error.message));
 await page.route('**/*',route=>new URL(route.request().url()).origin===origin?route.continue():route.abort());
 await page.route('**/api/*',async route=>{
  const req=route.request(),url=req.url();
  if(new URL(url).origin!==origin) return route.abort();
  const path=new URL(url).pathname;
  assert.ok(path==='/api/contact'||path==='/api/waitlist',path);
  const r=await handleForm({env:available?env:{},request:new Request(url,{method:req.method(),body:req.postData(),headers:await req.allHeaders()})},path.split('/').at(-1),mockedSupabase);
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
  const links=page.locator('nav[aria-label="Mobile navigation"] a');
  assert.equal(await links.count(),5);
  assert.ok(await links.filter({hasText:'Pricing'}).isVisible());
  assert.equal(await nav.locator('.mobile-launch').getAttribute('href'),'/#early-access');
  await page.keyboard.press('Escape');assert.equal(await page.locator('[data-nav-drawer]').evaluate(el=>el.open),false);
  await summary.click();await nav.locator('.mobile-launch').click();
 }else{
  assert.ok(await nav.locator('.header-launch').isVisible());
  const links=nav.locator('.global-desktop-nav a');
  assert.equal(await links.count(),5);
  assert.ok(await links.filter({hasText:'Pricing'}).isVisible());
  await nav.locator('.header-launch').click();
 }
 await page.waitForURL('**/#early-access');
 assert.equal(await page.locator('main h1').innerText(),'One sentence. Two reminders.');
 assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth <= innerWidth),width);
 await page.getByRole('button',{name:'Edit the example times'}).click();
 assert.ok(await page.getByLabel('Invoice time').isVisible());
 assert.ok(await page.getByLabel('Wi-Fi bill time').isVisible());
 if(width===390){
  await page.locator('[data-locale-switch]').selectOption('hi');
  await page.locator('html[lang="hi"][dir="ltr"]').waitFor();
  assert.notEqual(await page.locator('main h1').innerText(),'One sentence. Two reminders.');
  await page.reload();
  await page.locator('html[lang="hi"][dir="ltr"]').waitFor();
  await page.locator('[data-locale-switch]').selectOption('en');
  await page.locator('html[lang="en"][dir="ltr"]').waitFor();
 }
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
assert.deepEqual([...waitlistRows.keys()],['example+390@example.org','example+1440@example.org']);
assert.deepEqual(contactRows.map(row=>[row.p_email,row.p_topic]),[
 ['example+390@example.org','support'],
 ['example+1440@example.org','support'],
]);
await browser.close();
