const {chromium}=require('playwright'),assert=require('node:assert/strict'),fs=require('node:fs'),path=require('node:path');
(async()=>{
 const browser=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox']});
 const html=fs.readFileSync(path.join(__dirname,'../app/src/main/assets/interface.html'),'utf8');
 try{
 for(const [w,theme] of [[320,'light'],[360,'dark'],[390,'light'],[480,'dark'],[768,'light']]){
  const p=await browser.newPage({viewport:{width:w,height:820}}),errors=[];
  p.setDefaultTimeout(5000);p.on('pageerror',e=>errors.push(e.message));
  await p.route('https://remindai.invalid/**',r=>r.fulfill({contentType:'text/html',body:html}));
  await p.addInitScript(theme=>{
   const owner='11111111-1111-4111-8111-111111111111',binding='fixture-binding';
   const row={id:'r',task_key:'t',title:'A long family reminder that should wrap across multiple lines on a small-screen phone',direction:'received',status:'active',delivery:'scheduled',due_at:'2099-06-04T12:30:00Z',time_zone:'UTC'};
   const state={actionBinding:'lease',tasks:[],events:[],checklists:[],notifications:true,exact:true,offlineRelease:false,alarmModeSupported:true,reminderOwnerVerified:owner,profileDetails:{_binding:binding,name:'Aarav Sharma',country:'IN'},settings:{theme,uiLocale:'en',welcomeSeen:true}};
   window.identity={owner,binding,signedIn:true};window.calls=[];
   window.RemindNative={state:()=>JSON.stringify(state),accountInfo:()=>JSON.stringify({configured:true,signedIn:identity.signedIn,googleEnabled:true,email:'aarav@example.test',profileBinding:identity.binding,accountActionBinding:identity.binding}),screen(){},open(){},voices(){},utilityOwner:()=>identity.signedIn?identity.owner:'guest',utilitySessionLeaseV3:()=>'lease',familyConfigured:()=>true,familySessionBinding:()=>identity.binding,profilePhotoAvailable:()=>true,
    profilePhoto(tag,operation,owner,binding){if(operation==='pick')window.photoCallback={tag,owner,binding};else queueMicrotask(()=>window.profilePhotoResult(tag,owner,binding,'',null));},
    familyCall(tag,action,args){window.calls.push([action,JSON.parse(args)]);const data={
     list_groups:[{id:'33333333-3333-4333-8333-333333333333',label:'A very long family name to check responsive cards on a narrow screen',owner:true}],
     list_tasks:[row,{...row,id:'s',direction:'sent',title:'Sent reminder'}],members:[{id:'m',display_name:'Long name for family member',can_assign_to_me:true,i_can_assign:true}],code:{ok:true,token:'N2JK637Q'},join_code:{ok:true}
    }[action];queueMicrotask(()=>window.familyResult(tag,{data},null));}
   };
  },theme);
  const fit=async selector=>p.locator(selector).evaluateAll(els=>els.every(el=>{const r=el.getBoundingClientRect();return r.width>0&&r.left>=-1&&r.right<=innerWidth+1&&el.scrollWidth<=el.clientWidth+2;}));
  await p.goto('https://remindai.invalid/');
  await p.locator('#settingsBtn').click();await p.locator('#openEmailAccount').click();await p.locator('#chooseProfilePhoto').waitFor().catch(async e=>{console.log(errors,await p.evaluate(()=>[authState(),db.profileDetails,profilePhotoIdentity(),document.querySelector("#panel").innerText.slice(0,700)]));throw e});
  await p.locator('#manageName').fill('Unsaved name');await p.locator('#chooseProfilePhoto').click();
  await p.evaluate(()=>{const {tag,owner,binding}=window.photoCallback;window.profilePhotoResult(tag,owner,binding,'data:image/jpeg;base64,AA==',null);});
  await p.locator('#removeProfilePhoto').waitFor();assert.equal(await p.locator('#manageName').inputValue(),'Unsaved name');assert.equal(await p.locator('#settingsBtn img').count(),1);
  await p.locator('#removeProfilePhoto').click();await p.waitForFunction(()=>!document.querySelector('#settingsBtn img'));assert.equal(await p.locator('#manageName').inputValue(),'Unsaved name');
  await p.locator('#authFlowBack').click();await p.locator('#openFamily').click();
  await p.locator('.family-group-row').waitFor();assert(await fit('.family-group-row,.family-card'));
  await p.getByRole('button',{name:'Sent',exact:true}).click();await p.getByText('Sent reminder',{exact:true}).waitFor();
  await p.locator('.family-group-row').click();await p.locator('#selectedFamilyCode').waitFor();
  assert(await fit('.family-code-card,.family-card'));
  assert.equal(await p.locator('#selectedFamilyCode').inputValue(),'N2JK637Q');
  await p.getByRole('button',{name:'Back to Family',exact:true}).click();await p.getByRole('button',{name:'Back to My Profile',exact:true}).click();
  await p.locator('#profileSettingsToggle').click();await p.locator('#openRegionalSettings').click();
  await p.locator('#wsHour').waitFor();assert.equal(await p.locator('#wsHour').inputValue(),'12');
  await p.locator('#wsHour').selectOption('24');await p.locator('#wsLocaleForm button[type=submit]').click();assert.equal(await p.evaluate(()=>timeLabel('17:00')),'17:00');
  await p.getByRole('button',{name:'Close',exact:true}).click();
  await p.evaluate(()=>{window.identity.signedIn=false;go('Profile');});
  await p.locator('#openEmailAccount').click();await p.locator('#continueGoogle').waitFor();await p.locator('#openAuthEmail').click();
  await p.locator('#emailAccountForm').waitFor();assert.equal(await p.locator('#continueGoogle').count(),0);
  assert.deepEqual(errors,[]);await p.close();console.log('PASS native bridge UI mock:',w,theme);
 }
 }finally{await browser.close()}
})().catch(e=>{console.error(e);process.exitCode=1});
