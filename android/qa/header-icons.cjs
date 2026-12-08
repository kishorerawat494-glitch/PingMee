const {chromium}=require('playwright'),assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
 try{
  const p=await b.newPage({viewport:{width:390,height:770}});
  const errors=[];p.on('pageerror',e=>errors.push(e.message));
  const html=fs.readFileSync('app/src/main/assets/interface.html','utf8');
  await p.route('https://remindai.invalid/**',r=>r.fulfill({contentType:'text/html',body:html}));
  await p.addInitScript(()=>{
   const q=new URL(location.href).searchParams;
   window.RemindNative={state:()=>JSON.stringify({tasks:[],events:[],checklists:[],notifications:true,exact:true,profileDetails:q.has('name')?{name:'Sample Profile'}:{},settings:{uiLocale:'en',theme:q.get('theme'),welcomeSeen:true}}),screen:()=>{},open:()=>{},accountInfo:()=>JSON.stringify({signedIn:true})};
  });
  const flat=async(sel,button=true)=>{
   const box=await p.locator(sel).evaluate(e=>{const c=getComputedStyle(e),r=e.getBoundingClientRect();return [c.backgroundColor,c.boxShadow,c.borderTopWidth,r.width,r.height]});
   assert.deepEqual(box.slice(0,3),['rgba(0, 0, 0, 0)','none','0px']);
   if(button)assert.deepEqual(box.slice(3),[44,44]);
  };
  for(const [width,theme,hasName] of [[390,'light',false],[390,'dark',false],[320,'light',true],[320,'dark',true]]){
   await p.setViewportSize({width,height:770});await p.goto('https://remindai.invalid/?theme='+theme+(hasName?'&name=1':''));
   await flat('#notificationsBtn');await flat('#settingsBtn');await flat('#settingsBtn .top-avatar',false);
   if(hasName)assert.equal(await p.locator('.top-avatar').innerText(),'SP');
   if(width===390&&process.env.SHOTS) await p.locator('.phonebar').screenshot({path:process.env.SHOTS+'/PingMee_Header_'+theme+'.png'});
   await p.locator('#notificationsBtn').click();assert.equal(await p.locator('#phone').getAttribute('data-page'),'Notifications');await flat('#notificationsBtn');
   await p.locator('#settingsBtn').click();assert.equal(await p.locator('#phone').getAttribute('data-page'),'Profile');await flat('#settingsBtn .top-avatar',false);
  }
  assert.deepEqual(errors,[]);
  console.log('Light/dark headers: bare icons and initials, transparent active and idle states, 44px hit areas, intact routes at 320/390px.');
 }finally{await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
