import {createHash} from 'node:crypto';
import assert from 'node:assert/strict';
import {readFile,stat} from 'node:fs/promises';
import {test} from 'node:test';
const routes=['/','/pricing/','/features/','/faq/','/how-it-works/','/guide/','/family/','/offline/','/help/','/privacy/','/terms/','/refund/','/delete-account/','/about/','/contact/','/speak/','/reminders/','/planner/','/events/','/developer/','/speak/multiple-voice-reminders/','/reminders/lock-screen-alerts/','/planner/plan-around-an-appointment/','/events/yearly-birthday-reminders/','/family/delivery-status/','/offline/test-offline-reminders/'];
const read=p=>readFile('dist/'+p,'utf8');
test('all 26 routes have an independent, meaningful HTML page and canonical',async()=>{
 for(const route of routes){
  const html=await read(route.slice(1)+'index.html');
  assert.equal((html.match(/<h1[> ]/g)||[]).length,1,route);
  assert.ok(html.includes('rel="canonical" href="https://www.pingmeeapp.in'+route+'"'),route);
  assert.ok(!html.includes('src="/assets/walkthrough.js"'),route);
  for(const href of [...html.matchAll(/href="(\/[a-z][^"]*)"/g)].map(x=>x[1])){
   const p=href.split('#')[0];
   await stat('dist'+p+(p.endsWith('/')?'index.html':''));
  }
 }
});
test('legal pages, privacy and support work in HTML and no fake store link',async()=>{
 const h=await read('index.html'),p=await read('privacy/index.html'),d=await read('delete-account/index.html');
 assert.ok(p.includes('Google Sign-In')&&p.includes('Supabase'));
 assert.ok(d.includes('mailto:support@pingmeeapp.in')&&d.includes('without opening the app'));
 assert.ok(!h.includes('play.google.com'));
 assert.ok((await read('404.html')).includes('noindex'));
});
test('Cloudflare static deploy controls and no Astro',async()=>{
 const h=await read('_headers'),r=await read('_redirects'),b=await read('robots.txt');
 assert.ok(h.includes('microphone=()')&&h.includes("script-src 'self'"));
 assert.ok(r.includes('/privacy.html /privacy/ 301')&&r.includes('/index.html / 301'));
 assert.ok(b.includes('https://www.pingmeeapp.in/sitemap.xml'));
 const packageJson=JSON.parse(await readFile('package.json'));
 assert.ok(!Object.keys({...packageJson.dependencies,...packageJson.devDependencies}).some(p=>p.includes('astro')));
});
test('legal contents and public contact links are usable without JavaScript',async()=>{
 for(const route of ['privacy','terms','refund']){
  const html=await read(route+'/index.html');
  const ids=[...html.matchAll(/href="#(section-\d+)"/g)].map(x=>x[1]);
  assert.ok(ids.length>=3);
  for(const id of ids)assert.ok(html.includes('id="'+id+'"'),id);
  assert.ok(html.includes('At a glance'));
 }
 assert.ok((await read('contact/index.html')).includes('subject=PingMee%20support'));
 assert.ok((await read('help/index.html')).includes('href="/contact/"'));
});
test('feature catalog links to every substantive feature and examples explain limits',async()=>{
 const catalog=await read('features/index.html');
 for(const slug of ['speak','reminders','planner','events','offline','family']){
  assert.ok(catalog.includes('href="/'+slug+'/"'),slug);
 }
 for(const slug of ['speak','reminders','planner','events']){
  const p=await read(slug+'/index.html');
  assert.ok((p.match(/class="paper"/g)||[]).length>=(slug==='planner'?2:4),slug);
  assert.ok(p.includes('class="feature-example"'));
  const scenario = {speak:'',reminders:'#manual',planner:'#planner',events:'#events'}[slug];
  assert.ok(p.includes('href="/how-it-works/'+scenario+'"'),slug);
 }
});
test('feature pages include questions and pricing has no checkout',async()=>{
 for(const slug of ['speak','reminders','planner','events','offline','family']){
  const html=await read(slug+'/index.html');
  if(slug!=='planner')assert.ok(html.includes('Quick check')&&html.includes('id="feature-questions"'));
  else assert.match(html,/Ready to try PingMee on Android/);
  if(slug!=='planner')assert.ok((html.match(/<details /g)||[]).length>=2);
 }
 await assert.rejects(read('plans/index.html'),{code:'ENOENT'});
 assert.match(await read('features/index.html'), /PingMee is free to use/);
 for(const route of routes){const html=await read(route.slice(1)+'index.html');assert.doesNotMatch(html,/href="\/plans(?:\/|\.html|")|PingMee Plus/);}
 for(const path of ['/plans','/plans/','/plans.html','/plans/index.html']) assert.ok((await read('_redirects')).split('\n').includes(path+' /pricing/ 301'));
});

test('homepage phone preview uses the original PingMee mark and tagline',async()=>{
 const h=await read('index.html');
 const brand=h.match(/class="preview-brand"[\s\S]*?<\/span><\/div>/)?.[0];
 assert.ok(brand?.includes('src="/logos/pingmee.png"'));
 assert.ok(brand.includes('Your Personal Reminder'));
});
test('all pages offer theme preference without third-party scripts',async()=>{
 for(const route of routes){
  const html=await read(route.slice(1)+'index.html');
  const asset=html.match(/src="\/assets\/(theme\.[a-f0-9]{12}\.js)"/)?.[1];
  assert.ok(asset&&html.includes('data-theme-switch')&&html.includes('role="switch"'),route);
  assert.ok(!html.includes('src="/assets/theme.js"'),route);
  const css=html.match(/href="\/assets\/(site\.[a-f0-9]{12}\.css)"/)?.[1];
  assert.ok(css,route);
  assert.equal(css,'site.'+createHash('sha256').update(await read('assets/'+css)).digest('hex').slice(0,12)+'.css');
  assert.ok(html.includes('class="theme-moon"')&&html.includes('class="theme-sun"'),route);
  assert.ok(!html.includes('class="theme-label"'),route);
  const contents=await read('assets/'+asset);
  assert.equal(asset,'theme.'+createHash('sha256').update(contents).digest('hex').slice(0,12)+'.js');
  assert.equal((html.match(/data-theme-switch/g)??[]).length,1,route);
  assert.ok(!html.includes('data-theme-options')&&!html.includes('data-theme-reset')&&!html.includes('>Auto</button>'),route);
 }
 assert.match(await read('index.html'), /<html lang="en" data-theme="light">/);
 assert.match(await read('assets/theme.js'), /let theme = 'light'/);
 assert.doesNotMatch(await read('assets/theme.js'), /prefers-color-scheme/);
});
test('home hero has an honest readable device fallback',async()=>{
 const h=await read('index.html'), d=await read('how-it-works/index.html');
 assert.ok(h.includes('class="home-phone-fallback"')&&h.includes('Example screen'));
 assert.ok(!d.includes('class="held-photo"'));
});
test('public developer identity, support inbox and scoped crawler hint',async()=>{
 const d=await read('developer/index.html'), c=await read('contact/index.html'), b=await read('robots.txt');
 assert.ok(d.includes('Kishore Rawat')&&d.includes('com.pingmee.app')&&d.includes('support@pingmeeapp.in'));
 assert.ok(c.includes('support@pingmeeapp.in')&&c.includes('mailto:support@pingmeeapp.in'));
 for(const agent of ['Googlebot','Google-Extended','OAI-SearchBot','Claude-SearchBot','Claude-User','Google-Agent','PerplexityBot']) assert.ok(b.includes('User-agent: '+agent+'\nAllow: /'),agent);
 assert.ok(!b.includes('User-agent: ClaudeBot'));
});
test('search and share markup is unique, matches visible breadcrumbs, and excludes error pages',async()=>{
 const titles=new Set(), descriptions=new Set();
 for(const route of routes){
   const h=await read(route.slice(1)+'index.html'), title=h.match(/<title>([^<]+)<\/title>/)?.[1], desc=h.match(/<meta name="description" content="([^"]+)"/)?.[1];
   assert.ok(title&&desc, route);
   assert.ok(!titles.has(title)&&!descriptions.has(desc),route);
   titles.add(title);descriptions.add(desc);
   const raw=h.match(/<script type="application\/ld\+json">([^<]+)<\/script>/)?.[1];
   const data=JSON.parse(raw);
   if(route==='/') assert.deepEqual(data['@graph'].map(x=>x['@type']),['Person','WebSite','SoftwareApplication']);
   else{
     const breadcrumb=data['@type']==='BreadcrumbList'?data:data['@graph']?.find(x=>x['@type']==='BreadcrumbList');
     assert.ok(breadcrumb,route);
     const crumbs=breadcrumb.itemListElement;
     assert.equal(crumbs.at(-1).item,'https://www.pingmeeapp.in'+route);
     const current=h.match(/<span aria-current="page"[^>]*>([\s\S]*?)<\/span>/)?.[1];
     assert.ok(current?.replace(/<[^>]+>/g,'')===crumbs.at(-1).name,route);
     if(['/speak/','/reminders/','/planner/','/events/','/family/','/offline/'].includes(route)){
       assert.equal(crumbs[1].item,'https://www.pingmeeapp.in/features/');
       assert.equal(Boolean(data['@graph']?.some(x=>x['@type']==='FAQPage')),route!=='/planner/',route);
     }
     if(route==='/faq/'||route==='/help/') assert.ok(data['@graph']?.some(x=>x['@type']==='FAQPage'),route);
     if(route==='/guide/') assert.ok(data['@graph']?.some(x=>x['@type']==='HowTo'),route);
   }
   assert.ok(h.includes('https://www.pingmeeapp.in/media/pingmee-search-preview.jpg'),route);
   assert.ok(!h.includes('noindex'),route);
 }
 assert.ok((await stat('dist/media/pingmee-search-preview.jpg')).size<70000);
 assert.ok(!(await read('404.html')).includes('application/ld+json'));
});
test('six feature guides link to and from their parent, with correct breadcrumb order',async()=>{
 const guides=routes.filter(p=>p.split('/').length===4);
 assert.equal(guides.length,6);
 for(const route of guides){
  const parent='/'+route.split('/')[1]+'/';
  const main=await read(parent.slice(1)+'index.html');
  const child=await read(route.slice(1)+'index.html');
  assert.ok(main.includes('id="related-feature-guides"')&&main.includes('href="'+route+'"'),route);
  assert.ok(child.includes('href="'+parent+'"'),route);
  const data=JSON.parse(child.match(/<script type="application\/ld\+json">([^<]+)<\/script>/)[1]);
  const breadcrumb=data['@type']==='BreadcrumbList'?data:data['@graph']?.find(x=>x['@type']==='BreadcrumbList');
  assert.deepEqual(breadcrumb.itemListElement.map(x=>new URL(x.item).pathname),['/','/features/',parent,route],route);
  assert.ok(data['@graph']?.some(x=>x['@type']==='HowTo'),route);
 }
});

test('product pages avoid Demo or Preview labels and preserve old walkthrough links',async()=>{
 const sitemap=await read('sitemap.xml'), redirects=await read('_redirects');
 assert.ok(sitemap.includes('/how-it-works/</loc>')&&!sitemap.includes('/demo/</loc>'));
 for(const path of ['/demo','/demo/','/demo.html','/demo/index.html'])assert.ok(redirects.split('\n').includes(path+' /how-it-works/ 301'),path);
 for(const route of routes.filter(path=>path!=='/pricing/')){
  const html=await read(route.slice(1)+'index.html');
  const text=html.replace(/<script[^>]*>[\s\S]*?<\/script>/gi,'').replace(/<[^>]+>/g,' ');
  assert.doesNotMatch(text.replace('Interactive preview:', ''),/\b(?:demo|preview)\b/i,route);
  assert.doesNotMatch(html,/(?:href|content)="[^"]*\/demo\/(?:#|")/i,route);
  for(const [,desc] of html.matchAll(/(?:name="description"|property="og:title"|property="og:description") content="([^"]*)"/gi))assert.doesNotMatch(desc,/\b(?:demo|preview)\b/i,route);
 }
 const js=await read('assets/walkthrough.js');
 assert.doesNotMatch(js,/PINGMEE DEMO|Illustrated product preview/i);
});

test('homepage leads with the exact brand tagline and every detail page has a distinct opening',async()=>{
 const home=await read('index.html');
 assert.match(home,/<h1[^>]*><span[^>]*>One sentence\.<\/span> <em[^>]*>Two reminders\.<\/em><\/h1>/);
 assert.ok(home.includes('Your Personal Reminder'));
 assert.ok(home.includes('<title>PingMee - Your Personal Reminder</title>'));
 const leads=new Set();
 for(const route of routes.filter(r=>r!=='/')){
  const html=await read(route.slice(1)+'index.html');
  const lead=html.match(/<p class="lead"[^>]*>([\s\S]*?)<\/p>/)?.[1].replace(/<[^>]*>/g,'');
  assert.ok(lead&&lead.length>45&&!leads.has(lead),route);
  leads.add(lead);
 }
 assert.equal(leads.size,routes.length-1);
});

test('trust pages show the support email without a decoder and use the same deletion target',async()=>{
 const email='support@pingmeeapp.in';
 const checks=['/','/privacy/','/developer/','/contact/','/delete-account/'];
 for(const route of checks){
  const p=await read(route.slice(1)+'index.html');
  assert.ok(p.includes(email),route);
  assert.ok(p.includes('<!--email_off-->'),route);
 }
 const p=await read('privacy/index.html'),d=await read('delete-account/index.html'),t=await read('terms/index.html'),h=await read('index.html');
 for(const s of [p,d])assert.ok(s.includes('7 calendar days of confirming account ownership'));
 for(const label of ['Kishore Rawat','Children’s privacy','Grievance Officer','How long we keep data','Security'])assert.ok(p.includes(label),label);
 for(const label of ['Kishore Rawat','Ending use and closing your account','Responsibility for alerts','Applicable law and consumer rights'])assert.ok(t.includes(label),label);
 const r=await read('refund/index.html');
 for(const label of ['Current free availability','Cancellation procedure','Refunds and unexpected charges'])assert.ok(r.includes(label),label);
 assert.ok(!h.includes('Coming soon to Google Play.')&&!h.includes('home-trust')&&h.includes('data-motion-story')&&h.includes('/faq/'));
 assert.ok(!(await read('contact/index.html')).includes('being set up'));
});

test('homepage leads to one walkthrough and then real reminder situations',async()=>{
 const html=await read('index.html');
 assert.match(html,/class="home-guide-link hero-how" href="#home-reminder-flow"><span[^>]*>See how it works/);
 assert.ok(html.indexOf('id="home-reminder-flow"')<html.indexOf('id="home-first-reminder"'));
 assert.ok(html.indexOf('id="home-use-cases"')<html.indexOf('id="home-first-reminder"'));
 for(const href of ['/speak/','/planner/','/family/','/offline/']){
  assert.ok(html.slice(html.indexOf('class="feature-grid home-use-cases"')).includes('href="'+href+'"'),href);
 }
});

test('homepage feature examples are distinct and show the notice or status',async()=>{
 const html=await read('index.html');
 assert.equal((html.match(/data-use-case=/g)??[]).length,4);
 for(const example of ['Remind me to call Dad tomorrow at nine.','9:45 am','Evening medicine · 8:00 PM','Scheduled on this phone']){
  assert.ok(html.includes(example),example);
 }
});

test('all public routes share one footer and expose only the support address',async()=>{
 for(const route of routes){
  const html=await read(route.slice(1)+'index.html');
  assert.equal((html.match(/<footer class="footer site-footer">/g)??[]).length,1,route);
  assert.ok(!html.includes('@gmail.com')&&!html.includes('%40gmail.com'),route);
  const footer=html.slice(html.indexOf('<footer'),html.indexOf('</footer>'));
  for(const part of ['mailto:support@pingmeeapp.in','/help/','/privacy/','/terms/','/refund/','/delete-account/']){
   assert.ok(footer.includes(part),route+' '+part);
  }
 }
});

test('branded addresses appear by purpose without revealing the forwarding inbox',async()=>{
 const contact=await read('contact/index.html'), developer=await read('developer/index.html');
 for(const k of ['support','business','enquiry']){
  assert.ok(contact.includes('mailto:'+k+'@pingmeeapp.in'),k);
 }
 assert.ok(developer.includes('mailto:admin@pingmeeapp.in'));
 assert.ok(developer.includes('Website administration'));
 for(const k of ['business','enquiry','admin'])assert.ok(!(await read('index.html')).includes(k+'@pingmeeapp.in'));
});

test('all public walkthrough links work without scripts and social copy is distinct',async()=>{
 const guide=await read('how-it-works/index.html');
 for(const id of ['speak','manual','planner','family','events']){
  assert.ok(guide.includes('id="'+id+'"')&&guide.includes('href="#'+id+'"'),id);
 }
 assert.ok(!guide.includes('id="demo-root"'));
 for(const route of routes){
  const html=await read(route.slice(1)+'index.html');
  const search=html.match(/name="description" content="([^"]+)"/)?.[1];
  const social=html.match(/property="og:description" content="([^"]+)"/)?.[1];
  assert.ok(search&&social&&search!==social,route);
  assert.ok(html.includes('<main id="main" tabindex="-1">'),route);
  assert.doesNotMatch(html,/Call Maa|₹650/,route);
 }
});

test('every searchable route has its own search intent and matching social tags', async()=>{
 const {metadataFor}=await import('../src/content/seo.ts');
 const fields=['intent','title','description','socialTitle','socialDescription'];
 const seen=Object.fromEntries(fields.map(f=>[f,new Set()]));
 for(const route of routes){
  const h=await read(route.slice(1)+'index.html');
  const meta=metadataFor(route);
  for(const field of fields){assert.ok(meta[field].trim()&&!seen[field].has(meta[field]),route+' '+field);seen[field].add(meta[field]);}
  assert.ok(meta.description.length<=175,route+' description');
  for(const field of ['title','description','url','image']){
    const og=h.match(new RegExp('property="og:'+field+'" content="([^"]+)"'))?.[1];
    assert.ok(og,route+' '+field);
    if(field==='url')assert.equal(og,'https://www.pingmeeapp.in'+route);
    else assert.ok(h.includes('name="twitter:'+field+'" content="'+og+'"'),route+' '+field);
  }
  assert.doesNotMatch(h,/<meta name="keywords"/);
 }
});
test('product overview links to owned procedures instead of duplicating them',async()=>{
 const home=await read('index.html'), offline=await read('offline/index.html'), testGuide=await read('offline/test-offline-reminders/index.html');
 assert.doesNotMatch(home,/Find the right next step/);
 assert.ok(!offline.includes('Try a two-minute check')&&offline.includes('href="/offline/test-offline-reminders/"'));
 assert.match(testGuide,/Establish a baseline while connected/);
 const family=await read('family/index.html'), delivery=await read('family/delivery-status/index.html');
 assert.ok(!family.includes('Check a new assignment on two phones')&&family.includes('/family/delivery-status/'));
 assert.match(delivery,/Check a new assignment on two phones/);
});

test('homepage has a platform-neutral brand and only the real Android platform',async()=>{
 const home=await read('index.html');
 assert.match(home,/<title>PingMee - Your Personal Reminder<\/title>/);
 assert.match(home,/class="lead"[^>]*>Send the invoice in the morning/);
 assert.match(home,/sizes="512x512"/);
 const nodes=JSON.parse(home.match(/<script type="application\/ld\+json">([^<]+)<\/script>/)[1])['@graph'];
 const app=nodes.find(n=>n['@type']==='SoftwareApplication');
 assert.equal(app.operatingSystem,'Android');
 assert.ok(!app.offers&&!app.aggregateRating&&!app.downloadUrl);
 const faq=await read('faq/index.html');
 assert.match(faq,/There is no iOS version available today\./);
});

test('sitemap lists all 25 searchable canonical URLs',async()=>{
 const origin='https://www.pingmeeapp.in';
 const urls=[...(await read('sitemap.xml')).matchAll(/<loc>([^<]+)<\/loc>/g)].map(m=>m[1]);
 const expected=routes.filter(path=>path!=='/developer/').map(path=>origin+path).sort();
 assert.deepEqual([...urls].sort(),expected);
 assert.match(await read('developer/index.html'),/<h1>/);
 assert.match(await read('index.html'),/href="\/developer\/"/);
});

test('Home shows a parent medicine example, with no sync badge',async()=>{const h=await read('index.html');const card=h.match(/data-use-case="family"[\s\S]*?<\/article>/)?.[0];assert.match(card,/Evening medicine · 8:00 PM/);assert.match(card,/Recipient: Dad/);assert.doesNotMatch(card,/Pending sync|Feed the cat/);});

test('public routes offer a focused next step and link only to canonical pricing',async()=>{for(const route of routes.slice(1)){const h=await read(route.slice(1)+'index.html');assert.match(h,route==='/pricing/'?/class="pricing-contact"/:/class="next-path"/,route);assert.doesNotMatch(h,/PingMee Plus|href="\/plans\//,route);}});

test('all pages share navigation and each noncanonical slashless route redirects',async()=>{
 const redirects=(await read('_redirects')).split('\n');
 for(const route of routes){
   const html=await read(route.slice(1)+'index.html');
   assert.match(html,/<nav class="global-desktop-nav" aria-label="Main navigation"[^>]*>[\s\S]*Features<\/a> <a[^>]*>How it works<\/a> <a[^>]*>Guide<\/a> <a[^>]*>Help<\/a> <a[^>]*>Pricing<\/a><\/nav>/);
   if(route!=='/')assert.ok(redirects.includes(route.slice(0,-1)+' '+route+' 301'),route);
 }
});
test('homepage example is readable without JavaScript and makes no live alarm claim',async()=>{
 const home=await read('index.html');
 assert.match(home,/data-split-example/);
 assert.match(home,/Send the invoice/);
 assert.match(home,/Pay the Wi-Fi bill/);
 assert.match(home,/doesn’t use your microphone or set real alarms/);
 assert.doesNotMatch(home,/Phone Alarm Ready|Confirm &amp; Arm Both|Zero forgotten promises/);
});

test('only the home route loads a fingerprinted motion entry with readable fallback',async()=>{
 const home=await read('index.html');
 const motion=home.match(/src="(\/assets\/home-motion-[A-Za-z0-9_-]+\.js)"/)?.[1];
 assert.ok(motion,'hashed entry missing');
 assert.ok((await read(motion.slice(1))).length>0);
 assert.equal((home.match(/data-motion-beat=/g)??[]).length,3);
 for(const path of ['/features/','/privacy/','/terms/','/refund/','/delete-account/']){
  const html=await read(path.slice(1)+'index.html');
  assert.ok(!html.includes(motion),path);
  assert.ok(!html.includes('data-motion-story'),path);
 }
 const refund=await read('refund/index.html');
 assert.ok(!refund.includes('5–7 business days'));
 assert.ok(refund.includes('Cancelling a renewal does not automatically request a refund.'));
});

test('one header and footer are rendered across every page and 404', async()=>{
 const home=await read('index.html');
 const header=html=>html.match(/<header class="top global-top">[\s\S]*?<\/header>/)?.[0].replaceAll(' aria-current="page"','');
 const footer=html=>html.match(/<footer class="footer site-footer">[\s\S]*?<\/footer>/)?.[0];
 assert.ok(header(home)&&footer(home));
 for(const path of [...routes.map(route=>route.slice(1)+'index.html'),'404.html']){
   const html=await read(path);
   assert.ok((html.match(/<header class="top global-top">/g)??[]).length===1,path);
   assert.equal(header(html),header(home),path);
   assert.equal(footer(html),footer(home),path);
 }
 for(const label of ['Product','Support','Company &amp; privacy','Features','How it works','Family','Offline alerts','Help center','Setup guide','FAQ','Contact support','About PingMee','Developer','Privacy Policy','Terms of Use','Refund Policy','Delete account']) assert.ok(footer(home).includes(label),label);
});
test('conversion links, product help, contact and FAQ share stable targets', async()=>{
 const h=await read('index.html');
 assert.match(h,/id="early-access"/);
 assert.match(h,/action="\/api\/waitlist"/);
 assert.match(h,/Free for Android · Works in English &amp; Hindi · Personal tasks stay private/);
 assert.equal((h.slice(h.indexOf('id="home-answers-title"'),h.indexOf('id="home-first-reminder"')).match(/<details>/g)??[]).length,4);
 for(const slug of ['features','planner']){
  const main=(await read(slug+'/index.html')).match(/<main[\s\S]+?<\/main>/)[0];
  assert.equal((main.match(/href="\/help\/"/g)??[]).length,1,slug);
  assert.match(main,/Ready to try PingMee on Android/);
  assert.ok(main.indexOf('product-launch-band')<main.indexOf('Where to go next'));
 }
 assert.match(await read('features/index.html'),/English &amp; Hinglish voice input/);
 assert.match(await read('faq/index.html'),/href="\/#early-access"/);
 assert.match(await read('faq/index.html'),/data-faq-search/);
 assert.match(await read('contact/index.html'),/action="\/api\/contact"/);
});

test('locale dictionaries have parity, English default and Hindi preference',async()=>{
 const {SUPPORTED_LOCALES,getDictionary,resolveInitialLocale,message}=await import('../src/i18n/registry.ts');
 assert.deepEqual(SUPPORTED_LOCALES.map(x=>x.code),['en','hi']);
 assert.equal(resolveInitialLocale(),'en');
 assert.equal(resolveInitialLocale('hi-IN'),'hi');
 assert.equal(resolveInitialLocale('xx'),'en');
 const en=getDictionary('en'),hi=getDictionary('hi');
 assert.deepEqual(Object.keys(en).sort(),Object.keys(hi).sort());
 assert.doesNotMatch(Object.values(en).join(' '),/\p{Script=Devanagari}/u);
 assert.match(hi.homeTitleA,/\p{Script=Devanagari}/u);
 assert.match(message('memberCap',{count:10},'hi'),/10/);
 const html=await read('index.html');
 assert.equal((html.match(/data-locale-switch/g)||[]).length,1);
 assert.doesNotMatch(html,/Try Hinglish|Kal subah|data-split-hinglish/);
 assert.match(html,/site-client-[\w-]+\.js/);
});
test('billing catalog validates cycles and derives seats, amounts and savings from the payload',async()=>{
 const {fallbackCatalog,billingCycles,parseCatalog,priceFor,savings,formatPrice}=await import('../src/billing/catalog.ts');
 const make=(billing_cycle,duration_months,amount_minor)=>({price_id:billing_cycle,plan_id:'mega',billing_cycle,duration_months,amount_minor,currency:'INR'});
 assert.equal(fallbackCatalog.enforcement_enabled,false);
 assert.equal(fallbackCatalog.plans.length,4);
 assert.deepEqual(Object.keys(fallbackCatalog.prices),billingCycles);
 assert.ok(billingCycles.every(key=>fallbackCatalog.prices[key].length===0));
 const data=structuredClone(fallbackCatalog);
 data.plans.find(x=>x.plan_id==='mega').max_members=10;
 data.prices={monthly:[make('monthly',1,10000)],semi_annual:[make('semi_annual',6,51000)],annual:[make('annual',12,90000)]};
 const parsed=parseCatalog(data);
 assert.equal(parsed.plans.find(x=>x.plan_id==='mega').max_members,10);
 assert.equal(savings(parsed,priceFor(parsed,'mega','monthly')),0);
 assert.equal(savings(parsed,priceFor(parsed,'mega','semi_annual')),15);
 assert.equal(savings(parsed,priceFor(parsed,'mega','annual')),25);
 assert.match(formatPrice(priceFor(parsed,'mega','monthly'),'en-IN'),/₹100\.00/);
 data.prices.annual[0].duration_months=1;
 assert.equal(parseCatalog(data),null);
});
test('catalog uses only validated public configuration and safely falls back offline',async()=>{
 const {readPublicConfig}=await import('../src/billing/config.ts');
 const {loadCatalog}=await import('../src/billing/client.ts');
 const {fallbackCatalog}=await import('../src/billing/catalog.ts');
 const cfg={VITE_SUPABASE_URL:'https://catalog.example.test',VITE_SUPABASE_PUBLISHABLE_KEY:'sb_publishable_test'};
 assert.equal(readPublicConfig({...cfg,VITE_SUPABASE_PUBLISHABLE_KEY:'sb_secret_test'}),null);
 assert.equal(readPublicConfig({...cfg,VITE_SUPABASE_PUBLISHABLE_KEY:'xyz.'+Buffer.from(JSON.stringify({role:'service_role'})).toString('base64url')+'.xyz'}),null);
 assert.equal(readPublicConfig({...cfg,VITE_SUPABASE_URL:'https://catalog.example.test/path'}),null);
 assert.equal(readPublicConfig({...cfg,VITE_SUPABASE_URL:'http://catalog.example.test'}),null);
 assert.equal(readPublicConfig({...cfg,VITE_SUPABASE_URL:'https://catalog.example.test;foo'} )?.origin,undefined);
 assert.equal(await loadCatalog(null,async()=>{throw Error('must not fetch');}),fallbackCatalog);
 const data=structuredClone(fallbackCatalog);data.free_launch_mode=false;
 const result=await loadCatalog(readPublicConfig(cfg),async(url,opts)=>{
  assert.equal(url,'https://catalog.example.test/rest/v1/rpc/pingmee_get_billing_catalog_v1');
  assert.equal(opts.headers.apikey,'sb_publishable_test');
  assert.equal(opts.headers.Authorization,undefined);
  assert.equal(opts.method,'POST');
  return Response.json(data);
 });
 assert.equal(result.free_launch_mode,false);
 assert.equal(await loadCatalog(readPublicConfig(cfg),async()=>{throw Error('offline');}),fallbackCatalog);
});
test('static pricing page has four upcoming tiers, only real price values, and no payment',async()=>{
 const html=await read('pricing/index.html');
 assert.match(html,/All features are free for everyone at launch/);
 for(const id of ['starter_free','individual','family','mega'])assert.match(html,new RegExp('data-plan="'+id+'"'));
 assert.match(html,/Up to 15 members, including the owner/);
 assert.equal((html.match(/Price not announced/g)||[]).length,3);
 assert.doesNotMatch(html,/Buy now|Subscribe now|₹0/);
 assert.match(await read('index.html'),/href="\/pricing\/"[^>]*>Pricing/);
});
