const {chromium}=require('playwright'), assert=require('node:assert/strict'),fs=require('node:fs'),path=require('node:path');
(async()=>{
 const browser=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox']});
 const html=fs.readFileSync(path.join(__dirname,'../app/src/main/assets/interface.html'),'utf8');
 for(const [width,theme] of [[320,'light'],[360,'dark'],[390,'light'],[430,'dark'],[768,'light']]){
  const p=await browser.newPage({viewport:{width,height:820}}),errors=[];
  p.setDefaultTimeout(4500);p.on('pageerror',e=>errors.push(e.message));
  await p.route('https://remindai.invalid/**',r=>r.fulfill({contentType:'text/html',body:html}));
  await p.addInitScript(theme=>{
   const owner='11111111-1111-4111-8111-111111111111',binding='fixture-binding';
   const row={id:'r',task_key:'t',title:'A family reminder that should wrap on a small screen',direction:'received',status:'active',delivery:'scheduled',due_at:'2099-06-04T12:30:00Z',time_zone:'UTC'};
   const state={actionBinding:'lease',tasks:[],events:[],checklists:[],notifications:true,exact:true,offlineRelease:false,alarmModeSupported:true,reminderOwnerVerified:owner,profileDetails:{_binding:binding,name:'Aarav Sharma',country:'IN'},settings:{theme,uiLocale:'en',welcomeSeen:true}};
   const g1={id:'33333333-3333-4333-8333-333333333331',label:'Sharma family',owner:true},g2={...g1,id:'33333333-3333-4333-8333-333333333332'};
   window.RemindNative={state:()=>JSON.stringify(state),accountInfo:()=>JSON.stringify({configured:true,signedIn:true,googleEnabled:true,email:'aarav@example.test',profileBinding:binding,accountActionBinding:binding}),screen(){},open(){},voices(){},utilityOwner:()=>owner,utilitySessionLeaseV3:()=>'lease',familyConfigured:()=>true,familySessionBinding:()=>binding,familyPushStatus:()=>'registered',
    familyCall(tag,action,args){const request=JSON.parse(args);const data={
     list_groups:[g1,g1,g2],list_tasks:[row,{...row,id:'s',direction:'sent',title:'Sent reminder'}],members:[{id:'m',display_name:'Family member',can_assign_to_me:true,i_can_assign:true}],
     code:{ok:true,token:request.group_id===g1.id?'N2JK637Q':'P8WX73GH'}
    }[action];queueMicrotask(()=>window.familyResult(tag,{data},null));}
   };
  },theme);
  await p.goto('https://remindai.invalid/');
  await p.locator('#settingsBtn').click();await p.locator('#openFamily').click();await p.locator('.family-group-row').nth(1).waitFor();
  const panel=await p.locator('#panel').boundingBox(),sheet=await p.locator('#sheet').boundingBox();
  assert(Math.abs(panel.height-sheet.height)<2&&Math.abs(panel.y-sheet.y)<2);
  assert.equal(await p.locator('.family-group-row').count(),2);
  assert.equal(await p.getByText('Group 1 of 2',{exact:true}).count(),1);
  assert.equal(await p.getByText('Group 2 of 2',{exact:true}).count(),1);
  assert(await p.locator('.family-group-row,.family-group-cta,.family-inbox-switch button,.family-refresh-icon').evaluateAll(es=>es.every(el=>getComputedStyle(el).appearance==='none'&&el.getBoundingClientRect().height>=43.9&&el.getBoundingClientRect().right<=innerWidth+1)));
  await p.getByRole('button',{name:/Sent/}).click();await p.getByText('Sent reminder',{exact:true}).waitFor();
  await p.getByRole('button',{name:/Received/}).click();await p.getByText(/A family reminder that should wrap/).waitFor();
  await p.getByText('Family notifications',{exact:true}).click();assert(await p.locator('.family-alerts').evaluate(el=>el.open));
  for(const [i,token] of ['N2JK637Q','P8WX73GH'].entries()){
   await p.locator('.family-group-row').nth(i).click();await p.locator('#selectedFamilyCode').waitFor();
   assert.equal(await p.locator('#selectedFamilyCode').inputValue(),token);
   await p.getByRole('button',{name:'Back to Family',exact:true}).click();
  }
  await p.getByRole('button',{name:'Back to My Profile',exact:true}).click();
  await p.locator('#openFamily').waitFor();assert.deepEqual(errors,[]);
  await p.close();console.log('Verified bundled Android Family view:',width,theme);
 }
 await browser.close();
})().catch(e=>{console.error(e);process.exit(1)});
