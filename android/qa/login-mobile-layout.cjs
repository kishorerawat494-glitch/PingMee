const { chromium } = require('playwright'), assert = require('node:assert/strict'), fs = require('node:fs'), path = require('node:path');
(async () => {
 const html = fs.readFileSync(path.join(__dirname, '../app/src/main/assets/interface.html'), 'utf8');
 assert(!html.includes('Preview: use 123456'));
 const browser = await chromium.launch({ executablePath: process.env.CHROME, args: ['--no-sandbox'] });
 try {
  for (const [width, theme, google] of [[320,'light',false],[360,'dark',true],[390,'light',true],[430,'dark',false],[768,'light',false]]) {
   const p = await browser.newPage({viewport:{width,height:640}}), errors=[];
   p.setDefaultTimeout(6000); p.on('pageerror', e => errors.push(e.message));
   await p.route('**/*', route => route.request().url().startsWith('https://remindai.invalid/') ? route.fulfill({contentType:'text/html',body:html}) : route.abort());
   await p.addInitScript(({theme,google})=>{
    const state={tasks:[],events:[],checklists:[],settings:{theme,welcomeSeen:true,uiLocale:'en'},notifications:true,exact:true};
    window.calls=[];
    window.RemindNative={
     state:()=>JSON.stringify(state), accountInfo:()=>JSON.stringify({configured:true,signedIn:false,googleEnabled:google}),
     screen(){},open(){},voices(){},write(kind,data){if(kind==="settings")state.settings=JSON.parse(data);return "";},
     emailAccount(mode,email,password){window.calls.push([mode,email,password.length]);queueMicrotask(()=>window.accountResult('Check your email to confirm, then sign in.'));},
     signupCode(action,email,code){window.calls.push([action,email,code]);queueMicrotask(()=>window.accountResult(action==='resend'?'If your email is awaiting confirmation, a new message is on its way.':'That code is invalid or expired. Check it or request a new one.'));}
    };
   },{theme,google});
   await p.goto('https://remindai.invalid/');
   await p.locator('#openEmailAccount').click();
   assert.equal(await p.locator('#continueGoogle').count(),google?1:0);
   if (google) await p.locator('#openAuthEmail').click();
   const fit = async sel => assert(await p.locator(sel).evaluateAll(nodes => nodes.length>0 && nodes.every(n=>{const r=n.getBoundingClientRect();return getComputedStyle(n).appearance==='none'&&r.height>=43.9&&r.left>=-1&&r.right<=innerWidth+1;})));
   await fit('#otpOpen,#accountSwitch');
   await p.locator('#accountEmail').fill('user@example.test');
   await p.locator('#accountSwitch').click();
   assert.equal(await p.locator('#accountEmail').inputValue(),'user@example.test');
   assert.equal(await p.locator('#accountPassword').getAttribute('autocomplete'),'new-password');
   await p.locator('#accountPassword').fill('test-password');
   await p.locator('#emailAccountForm button[type=submit]').click();
   await p.locator('#otpCode').waitFor();
   assert.equal(await p.locator('#otpCode').getAttribute('autocomplete'),'one-time-code');
   assert.equal(await p.locator('#otpCode').getAttribute('inputmode'),'numeric');
   await fit('#otpResend,#otpBack');
   await p.locator('#otpResend').click();
   assert.match(await p.locator('#accountFeedback').innerText(),/wait a minute/i);
   await p.evaluate(()=>{otpResendAfter=0;});
   await p.locator('#otpResend').click();
   await p.locator('#accountFeedback').filter({hasText:/on its way/i}).waitFor();
   await p.locator('#otpCode').fill('077777');
   await p.locator('#signupCodeForm button[type=submit]').click();
   await p.locator('#accountFeedback').filter({hasText:/invalid or expired/i}).waitFor();
   await p.locator('#otpBack').click();
   await p.locator('#otpOpen').click();
   assert.equal(await p.locator('#otpEmail').inputValue(),'user@example.test');
   assert.deepEqual(await p.evaluate(()=>window.calls),[['signup','user@example.test',13],['resend','user@example.test',''],['verify','user@example.test','077777']]);
   assert.deepEqual(errors,[]);
   await p.close();
   console.log('Verified bundled Android auth controls:',width,theme,'Google',google);
  }
 } finally { await browser.close(); }
})().catch(e=>{console.error(e);process.exitCode=1;});
