const {chromium}=require('playwright'),assert=require('node:assert/strict'),{pathToFileURL}=require('node:url'),path=require('node:path');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
 try{
  const p=await b.newPage({viewport:{width:390,height:790}}),errors=[];
  p.setDefaultTimeout(4000);p.on('pageerror',e=>errors.push(e.message));
  await p.goto(pathToFileURL(path.resolve(process.argv[2])).href);
  const paint=async (selectors,bg)=>{
   const computed=await p.evaluate(sels=>sels.map(s=>{const e=document.querySelector(s);if(!e)throw Error('Missing '+s);const c=getComputedStyle(e);return [s,c.backgroundColor,c.backgroundImage];}),selectors);
   for (const [s,color,gradient] of computed){assert.equal(color,bg,s);assert.equal(gradient,'none',s);}
  };
  const intro=['#sheet','#panel','.journey-v2'];
  await paint(intro,'rgb(252, 249, 253)');
  await p.locator('[data-intro=skip]').click();
  for(const [theme,bg] of [['light','rgb(252, 249, 253)'],['dark','rgb(48, 40, 61)']]){
   await p.locator('#settingsBtn').click();await p.locator('.profile-footer [data-page=Settings]').click();await p.locator('[data-theme='+theme+']').click();
   for(const page of ['Home','Tasks','Plan','Events','Settings','Profile','Notifications','Briefing','Voice','Language']){
    await p.evaluate(page=>go(page),page);
    await paint(['#phone','.phonebar','#screen'],bg);
    await paint(['#nav'],'rgba(0, 0, 0, 0)');
   }
   await p.evaluate(()=>go('Home'));await p.locator('#addBtn').click();
   await paint(['#sheet[data-screen=speak] #panel'],bg);
   await p.locator('#panel [data-close]').click();await p.locator('#previewTour').click();
   await paint(intro,bg);await p.locator('[data-intro=skip]').click();
  }
  assert.deepEqual(errors,[]);console.log('Same solid light/dark canvas on ten pages, header, nav, Speak and onboarding.');
 }finally{await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
