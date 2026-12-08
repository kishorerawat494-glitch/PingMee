const assert = require('node:assert/strict');
const fs = require('node:fs');
const {chromium} = require('playwright');
const lum = c => {
  const [r,g,b]=c.slice(1).match(/../g).map(x=>parseInt(x,16)/255).map(s=>s<=.04045?s/12.92:((s+.055)/1.055)**2.4);
  return r*.2126+g*.7152+b*.0722;
};
(async()=>{
  const browser=await chromium.launch({executablePath:process.env.CHROME,headless:true,args:['--no-sandbox','--disable-gpu']});
  try {
    for(const width of [320,390,430]) {
      const page=await browser.newPage({viewport:{width,height:844},hasTouch:true});
      const errors=[];
      page.on('pageerror',e=>errors.push(e.message));
      const html=fs.readFileSync('app/src/main/assets/interface.html','utf8');
      await page.route('https://pingmee-ui.invalid/**',r=>r.fulfill({contentType:'text/html',body:html}));
      await page.addInitScript(()=>{
        window.readyAuth=false;
        const state={tasks:[],events:[],checklists:[],notifications:true,exact:true,offlineRelease:true,settings:{welcomeSeen:true,uiLocale:'en',theme:'light'}};
        window.RemindNative={state:()=>JSON.stringify(state),write:(a,b)=>{if(a==='settings')state.settings=JSON.parse(b);return '';},screen(){},open(){},accountInfo:()=>JSON.stringify({configured:window.readyAuth,signedIn:false})};
      });
      await page.goto('https://pingmee-ui.invalid/');
      await page.locator('#settingsBtn').click();
      const login=page.locator('#openEmailAccount');
      assert.equal(await login.count(),1);
      assert.equal(await login.isDisabled(),true);
      assert.match(await page.locator('.profile-account-copy').innerText(),/Login is not available/);
      const light=await page.evaluate(()=>{
        let e=document.querySelector('#phone'),c=getComputedStyle(e), toggle=document.querySelector('#themeToggle'),t=getComputedStyle(toggle);
        return {canvas:c.getPropertyValue('--canvas').trim(),ink:c.getPropertyValue('--ink').trim(),muted:c.getPropertyValue('--muted').trim(),card:c.getPropertyValue('--art-card').trim(),
          body:getComputedStyle(document.querySelector('#screen')).backgroundColor, bg:t.backgroundColor, shadow:t.boxShadow, hit:toggle.getBoundingClientRect().width, overflow:e.scrollWidth>e.clientWidth};
      });
      assert.equal(light.canvas,'#f1ebf6');assert.equal(light.body,'rgb(241, 235, 246)');
      assert.equal(light.bg,'rgba(0, 0, 0, 0)');assert.equal(light.shadow,'none');
      assert.ok(light.hit>=44);assert.equal(light.overflow,false);
      for(const fg of [light.ink,light.muted])for(const bg of [light.canvas,light.card]) assert.ok((lum(bg)+.05)/(lum(fg)+.05)>4.5);
      await page.locator('#themeToggle').tap();
      await page.waitForFunction(()=>document.querySelector('#phone').dataset.dark==='true');
      assert.equal(await page.locator('#themeToggle').getAttribute('aria-pressed'),'true');
      assert.equal(await page.locator('#themeToggle').evaluate(e=>getComputedStyle(e).boxShadow),'none');
      await page.evaluate(()=>window.readyAuth=true);
      await page.locator('#themeToggle').tap();
      await page.waitForFunction(()=>document.querySelector('#phone').dataset.dark==='false');
      assert.equal(await login.isEnabled(),true);
      await login.click();
      assert.equal(await page.locator('#emailAccountScreen').isVisible(),true);
      assert.equal(await page.locator('#emailAccountScreen input[type=email]').count(),1);
      assert.deepEqual(errors,[]);
      await page.close();
    }
    console.log('Profile login, theme toggle, contrast and layout passed at 320/390/430 px.');
  } finally {await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
