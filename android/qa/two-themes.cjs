const {chromium}=require('playwright'),assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
try{
const p=await b.newPage({viewport:{width:390,height:760},colorScheme:'dark'});
const html=fs.readFileSync('app/src/main/assets/interface.html','utf8');
await p.route('https://remindai.invalid/**',r=>r.fulfill({contentType:'text/html',body:html}));
await p.addInitScript(()=>{
window.themeState={tasks:[],events:[],checklists:[],notifications:true,exact:true,offlineRelease:true,systemDark:true,settings:{welcomeSeen:true,uiLocale:'en',theme:'system'}};
window.RemindNative={state:()=>JSON.stringify(themeState),write:(a,b)=>{if(a==='settings')themeState.settings=JSON.parse(b);return '';},screen(){},open(){},accountInfo:()=>JSON.stringify({signedIn:false})};
});
await p.goto('https://remindai.invalid/');
const phone=p.locator('#phone');
assert.equal(await phone.getAttribute('data-dark'),'false');
await p.locator('#settingsBtn').click();await p.locator('#profileSettingsToggle').click();
assert.deepEqual(await p.locator('.theme-choices button').allTextContents(),['Light','Dark']);
assert.equal(await p.locator('[data-theme=light]').getAttribute('aria-pressed'),'true');
await p.locator('[data-theme=dark]').click();
assert.equal(await phone.getAttribute('data-dark'),'true');
assert.equal(await p.evaluate(()=>themeState.settings.theme),'dark');
const colors=await phone.evaluate(e=>['--canvas','--surface','--ink','--muted'].map(k=>getComputedStyle(e).getPropertyValue(k).trim()));
assert.deepEqual(colors,['#393145','#4b4058','#fff8ff','#e0d3ea']);
const lum=s=>{let rgb=s.slice(1).match(/../g).map(v=>parseInt(v,16)/255).map(x=>x<=0.04045?x/12.92:((x+.055)/1.055)**2.4);return .2126*rgb[0]+.7152*rgb[1]+.0722*rgb[2]};
assert.ok((lum(colors[2])+.05)/(lum(colors[1])+.05)>4.5);
assert.ok((lum(colors[3])+.05)/(lum(colors[1])+.05)>4.5);
if(process.env.SHOT) await p.screenshot({path:process.env.SHOT});
await p.locator('[data-theme=light]').click();assert.equal(await phone.getAttribute('data-dark'),'false');
console.log('Only two themes; old System falls back to Light; both text contrast checks pass.');
}finally{await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
