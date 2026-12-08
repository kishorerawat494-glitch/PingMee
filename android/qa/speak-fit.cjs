const {chromium}=require('playwright'),assert=require('node:assert/strict'),{pathToFileURL}=require('node:url'),path=require('node:path');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
 try{
 const p=await b.newPage({viewport:{width:450,height:787}});p.setDefaultTimeout(4000);
 await p.goto(pathToFileURL(path.resolve(process.argv[2])).href);
 await p.locator('[data-intro=skip]').click();await p.locator('#addBtn').click();
 for(const [width,height] of [[450,787],[390,670],[320,610],[320,488]]){
  await p.setViewportSize({width,height});
  const fit=await p.evaluate(()=>{
   const r=id=>document.getElementById(id).getBoundingClientRect(),phone=r('phone'),profile=r('settingsBtn'),sheet=r('sheet'),mic=r('addBtn'),form=r('commandForm');
   const header=document.querySelector('.phonebar').getBoundingClientRect();
   return [profile.right<=Math.min(phone.right,header.right)-5,profile.top>=header.top,mic.top>=sheet.bottom-1,form.bottom<=mic.top+1,form.right<=phone.right];
  });
  assert.deepEqual(fit,[true,true,true,true,true],width+'x'+height);
  if(width===450&&process.env.SHOTS)await p.screenshot({path:process.env.SHOTS+'/Preview-Speak-Fit.png'});
 }
 console.log('Profile button and Speak orb clear of clipping; composer does not cover dock at 4 viewport sizes.');
 }finally{await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
