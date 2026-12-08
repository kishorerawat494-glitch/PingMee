const {chromium}=require('playwright'),assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
try{
 const p=await b.newPage({viewport:{width:390,height:820},hasTouch:true}),errors=[];
 p.on('pageerror',e=>errors.push(e.message));
 const html=fs.readFileSync('app/src/main/assets/interface.html','utf8');
 await p.route('https://remindai.invalid/**',r=>r.fulfill({contentType:'text/html',body:html}));
 await p.addInitScript(()=>{
 const theme=new URL(location.href).searchParams.get('theme')||'light';
 window.RemindNative={state:()=>JSON.stringify({tasks:[],events:[],checklists:[],notifications:true,exact:true,settings:{welcomeSeen:true,uiLocale:'en',theme}}),screen:()=>{},open:()=>{},accountInfo:()=>'{"signedIn":true}',supportsVoiceSession:()=>true};
 });
 for(const [width,height,theme] of [[320,490,'light'],[390,820,'light'],[360,640,'dark']]){
  await p.setViewportSize({width,height});await p.goto('https://remindai.invalid/?theme='+theme);
  await p.locator('#addBtn').tap();
  await p.evaluate(()=>orbPhase('listening','Listening…'));
  assert.ok(await p.locator('#nav').isHidden());
  const geometry=await p.evaluate(()=>{
   const rect=q=>document.querySelector(q).getBoundingClientRect(),f=rect('#orbStage .orb-frame'),s=rect('#micStatus'),a=rect('#voiceCancel'),c=rect('#cancelRecording'),form=rect('#commandForm');
   return [s.bottom<=f.top-6, f.bottom<=Math.min(a.top,c.top)-6,Math.max(a.bottom,c.bottom)<=form.top,form.bottom<=innerHeight];
  });
  assert.deepEqual(geometry,[true,true,true,true],width+'x'+height);
  if(theme==='light'&&width===390&&process.env.SHOT)await p.screenshot({path:process.env.SHOT});
  await p.locator('#cancelRecording').tap();
  assert.ok(await p.locator('#addBtn').isVisible());
 }
 assert.deepEqual(errors,[]);console.log('Separate status, bounded animation, action row and composer on three viewports; dock returns when recording stops.');
}finally{await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
