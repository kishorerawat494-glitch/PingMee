const {chromium}=require('playwright'),assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
 try{
  const p=await b.newPage({viewport:{width:390,height:850}});
  const html=fs.readFileSync('app/src/main/assets/interface.html','utf8'), errors=[];
  p.on('pageerror',e=>errors.push(e.message));
  await p.route('https://remindai.invalid/**',r=>r.fulfill({contentType:'text/html',body:html}));
  await p.addInitScript(()=>{
   const signedIn=!location.search.includes('guest');
   const state={tasks:[],events:[],checklists:[],notifications:true,exact:true,offlineRelease:true,alarmModeSupported:true,settings:{theme:'light',uiLocale:'en',welcomeSeen:true}};
   window.bridgeCalls=[];
   window.RemindNative={state:()=>JSON.stringify(state),accountInfo:()=>JSON.stringify({configured:true,signedIn,email:signedIn?'demo@example.invalid':''}),screen(){},open(){},voices(){},
    liveEnabled:()=>true,liveStart:(kind,target)=>{bridgeCalls.push(['start',kind,target]);window.nativeLiveEvent('listening','','Ready');},
    liveStop:()=>bridgeCalls.push(['stop'])};
  });
  await p.goto('https://remindai.invalid/');
  await p.evaluate(()=>openSheet(()=>assistant(false)));
  await p.locator('#cloudTalk').click();
  assert.equal(await p.evaluate(()=>bridgeCalls.filter(c=>c[0]==='start').length),0);
  await p.locator('#liveStart').click();
  assert.deepEqual(await p.evaluate(()=>bridgeCalls.at(-1)),['start','talk','']);
  await p.evaluate(()=>nativeLiveEvent('text','output','Test output'));
  await p.getByText('Test output').waitFor();
  await p.locator('#liveStop').click();
  await p.locator('#liveLanguage').selectOption('hi');
  await p.locator('#liveStart').click();
  assert.deepEqual(await p.evaluate(()=>bridgeCalls.at(-1)),['start','interpret','hi']);
  await p.locator('#sheet [data-close]').click();
  assert.deepEqual(await p.evaluate(()=>bridgeCalls.at(-1)),['stop']);
  await p.goto('https://remindai.invalid/?guest');
  await p.evaluate(()=>openSheet(()=>assistant(false)));
  await p.locator('#cloudTalk').click();
  await p.locator('#liveStart').click();
  assert.equal(await p.evaluate(()=>bridgeCalls.filter(c=>c[0]==='start').length),0);
  assert.deepEqual(errors,[]);
  console.log('PASS: Live opt-in, same-screen target language, both native paths, stop, signed-out guard');
 }finally{await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
