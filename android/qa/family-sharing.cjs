const {chromium}=require('playwright'), assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
 try{
  const p=await b.newPage({viewport:{width:390,height:850}});
  const html=fs.readFileSync('app/src/main/assets/interface.html','utf8'), errors=[];
  p.on('pageerror',e=>errors.push(e.message));
  await p.route('https://remindai.invalid/**',r=>r.fulfill({contentType:'text/html',body:html}));
  await p.addInitScript(()=>{
   const theme=new URL(location.href).searchParams.get('theme')||'light';
   const state={tasks:[],events:[],checklists:[],notifications:true,exact:true,offlineRelease:true,alarmModeSupported:true,settings:{theme,uiLocale:'en',welcomeSeen:true}};
   window.calls=[]; let done=false;
   window.RemindNative={state:()=>JSON.stringify(state),accountInfo:()=>JSON.stringify({configured:true,signedIn:true,email:'maya@example.test'}),screen(){},open(){},voices(){},familyConfigured:()=>true,
    familyCall(tag,action,args){calls.push([action,JSON.parse(args)]); let data;
     switch(action){
      case 'list_groups':data=[{id:'group',label:'Our family',owner:true}];break;
      case 'list_tasks':data=[{id:'task',task_key:'safe',title:'Pick up groceries',notes:'Bring milk',kind:'reminder',direction:'received',due_at:'2099-06-04T12:30:00Z',time_zone:'Asia/Kolkata',status:done?'done':'active',delivery:'sync_pending'}];break;
      case 'task_info':data={set_by:'Kishore',kind:'reminder'};break;
      case 'done':done=true;data={ok:true};break;
      case 'members':data=[{id:'rahul',display_name:'Rahul',can_assign_to_me:true,i_can_assign:true}];break;
      case 'assign':data={id:'assigned'};break;
      default:data={ok:true};
     }
     setTimeout(()=>window.familyResult(tag,{data},null),10);
    }};
  });
  for(const theme of ['light','dark']){
   await p.goto('https://remindai.invalid/?theme='+theme);
   await p.locator('#settingsBtn').click();
   await p.locator('#openFamily').click();
   const card=p.locator('.family-card');
   await card.getByText('Pick up groceries').waitFor();
   assert.match(await card.innerText(),/Bring milk/);assert.doesNotMatch(await card.innerText(),/Kishore|Set by|Sync pending/);
   assert.equal(await p.evaluate(()=>calls.some(([a])=>a==='task_info')),false);
   await card.getByRole('button',{name:'Task info'}).click();
   await p.getByText('Set by Kishore').waitFor();
   await p.getByRole('button',{name:'Done',exact:true}).click();
   await p.getByText('No tasks assigned to you.').waitFor();
   assert.deepEqual(await p.evaluate(()=>calls.find(([a])=>a==='done')[1]),{id:'task',task_key:'safe'});
   await p.getByRole('button',{name:'Our family'}).click();
   await p.getByRole('button',{name:'Assign a reminder'}).click();
   await p.locator('#familyTitle').fill('Call me back');
   await p.locator('#familyDue').fill('2099-12-06T18:30');
   await p.locator('#familyNotes').fill('After work');
   await p.locator('#familyForm').getByRole('button',{name:'Assign a reminder'}).click();
   await p.getByText('No tasks assigned to you.').waitFor();
   const assign=await p.evaluate(()=>calls.find(([a])=>a==='assign')[1]);
   assert.equal(assign.title,'Call me back');assert.equal(assign.member_id,'rahul');assert.match(assign.due_at,/Z$/);assert.equal(assign.notes,'After work');
  }
  assert.deepEqual(errors,[]);
  console.log('PASS: both themes; sender name stays out of cards; Task info, Done, and assignment flow.');
 }finally{await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
