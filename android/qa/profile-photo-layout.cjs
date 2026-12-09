const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');

(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu']});
 try{
  const html=fs.readFileSync(process.env.PROFILE_PHOTO_HTML||path.resolve(__dirname,'../app/src/main/assets/interface.html'),'utf8');
  const p=await b.newPage({viewport:{width:320,height:740},locale:'en-IN'});p.setDefaultTimeout(4000);
  const errors=[];
  p.on('pageerror',e=>errors.push(e.message));
  await p.route('**/*',route=>route.request().url()==='https://profile-test.invalid/'?route.fulfill({contentType:'text/html',body:html}):route.abort());
  await p.addInitScript(()=>{
   let owner='11111111-1111-4111-8111-111111111111',binding='synthetic-binding-a';
   const contact='test-user-with-very-long-email-to-exercise-wrapping@example.test';
   const jpeg=(width,height)=>{
    const c=document.createElement('canvas');c.width=width;c.height=height;
    const ctx=c.getContext('2d');ctx.fillStyle='#8768d0';ctx.fillRect(0,0,width,height);
    ctx.fillStyle='#ffe9d7';ctx.fillRect(0,0,width/3,height/2);
    return c.toDataURL('image/jpeg');
   };
   let saved=jpeg(2400,400),next=jpeg(92,512),picks=0;
   window.RemindNative={
    state:()=>JSON.stringify({actionBinding:owner+':'+binding,tasks:[],events:[],checklists:[],notifications:true,profileTimeZone:'Asia/Kolkata',
      profileDetails:{_binding:binding,name:'Account Photo Test',country:'IN'},settings:{welcomeSeen:true,setupLanguageSeen:true,uiLocale:'en',theme:'light'}}),
    accountInfo:()=>JSON.stringify({configured:true,signedIn:true,email:contact,profileBinding:binding,accountActionBinding:binding,googleEnabled:true}),
    utilityOwner:()=>owner, utilitySessionLeaseV3:()=>owner+':'+binding, familySessionBinding:()=>binding,
    profilePhotoAvailable:()=>true,screen:()=>{},open:()=>{},
    profilePhoto(tag,action,o,bind){
      let value=saved,error=null;
      if(action==='pick'){
       picks++;
       if(picks<=2){error=picks===1?'photo_too_large':'invalid_photo';value=null;}
       else{saved=next;value=saved;}
      }
      if(action==='remove'){saved='';value=saved;}
      setTimeout(()=>window.profilePhotoResult(tag,o,bind,value,error),10);
    }
   };
  });
  await p.goto('https://profile-test.invalid/');
  const check=async(selector,max)=>{
   const img=p.locator(selector);
   await img.waitFor();
   await img.evaluate(e=>e.decode());
   const geometry=await img.evaluate(e=>{
    const r=e.getBoundingClientRect(),a=e.parentElement.getBoundingClientRect(),cs=getComputedStyle(e);
    return {w:r.width,h:r.height,x:r.left,y:r.top,aw:a.width,ah:a.height,ax:a.left,ay:a.top,fit:cs.objectFit,
      natural:e.naturalWidth,parentOverflow:getComputedStyle(e.parentElement).overflow};
   });
   assert(geometry.natural>=92,JSON.stringify(geometry));
   assert(geometry.w>0&&geometry.w<=max&&geometry.h>0&&geometry.h<=max,JSON.stringify(geometry));
   assert(geometry.x>=geometry.ax-1&&geometry.y>=geometry.ay-1,JSON.stringify(geometry));
   assert(geometry.x+geometry.w<=geometry.ax+geometry.aw+1&&geometry.y+geometry.h<=geometry.ay+geometry.ah+1,JSON.stringify(geometry));
   assert.equal(geometry.fit,'cover');assert.equal(geometry.parentOverflow,'hidden');
  };
  await check('.top-avatar img',52);
  await p.locator('#settingsBtn').click();
  await check('.profile-account-identity img',64);
  await p.locator('#openEmailAccount').click();
  const accountImg='.account-signed-badge img';
  for(const width of [320,360,390,480]){
   await p.setViewportSize({width,height:740});
   await check(accountImg,48);
   const boxes=await p.evaluate(()=>{
    const rect=s=>document.querySelector(s).getBoundingClientRect();
    return {imgRight:rect('.account-signed-badge img').right,metaLeft:rect('.account-signed-meta').left,
     imgBottom:rect('.account-signed-badge img').bottom,photoTop:rect('.account-photo').top};
   });
   assert(boxes.imgRight<=boxes.metaLeft+1&&boxes.imgBottom<boxes.photoTop,JSON.stringify(boxes));
  }
  await p.locator('#manageName').fill('Unsaved draft');
  assert.equal(await p.getByText(/resizes automatically/).count(),1);
  const oldPhoto=await p.locator(accountImg).getAttribute('src');
  for(const msg of ['Choose a photo under 20 MB.','Could not read this photo. Try another JPG, PNG or WebP.']){
   await p.locator('#chooseProfilePhoto').click();
   await p.getByText(msg,{exact:true}).waitFor();
   assert.equal(await p.locator(accountImg).getAttribute('src'),oldPhoto);
   assert.equal(await p.locator('#manageName').inputValue(),'Unsaved draft');
  }
  await p.locator('#chooseProfilePhoto').click();
  await p.getByText('Photo saved.',{exact:true}).waitFor();
  await check(accountImg,48);
  assert.equal(await p.locator('#manageName').inputValue(),'Unsaved draft');
  await p.locator('#removeProfilePhoto').click();
  await p.getByText('Photo removed.',{exact:true}).waitFor();
  assert.equal(await p.locator(accountImg).count(),0);
  assert.equal(await p.locator('.top-avatar img').count(),0);
  assert.equal(await p.getByRole('button',{name:'Upload photo'}).count(),1);
  assert.deepEqual(errors,[]);
  console.log('PASS: live Account HTML with synthetic wide/portrait uploads, 4 screen widths, 3 avatar placements, resize feedback, validation failures preserve existing photo and draft, remove and initials.');
 }finally{await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
