const {chromium}=require('playwright'), assert=require('node:assert/strict'), fs=require('node:fs');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox']});
 try{
  for(const [width,theme] of [[320,'light'],[390,'dark']]){
   const p=await b.newPage({viewport:{width,height:844},locale:'en-IN',timezoneId:'Asia/Kolkata'});
   p.setDefaultTimeout(4500);
   const errors=[];p.on('pageerror',e=>errors.push(e.message));
   const html=fs.readFileSync('app/src/main/assets/interface.html','utf8');
   await p.route('https://pingmee.invalid/**',r=>r.fulfill({contentType:'text/html',body:html}));
   await p.addInitScript(theme=>{
    const state={tasks:[],events:[],checklists:[],notifications:true,exact:true,alarmModeSupported:true,alarmFullScreen:true,settings:{uiLocale:'en',theme,welcomeSeen:true,setupLanguageSeen:true}};
    window.calls=[];window.rejectBatch=false;
    window.RemindNative={
     state:()=>JSON.stringify(state),accountInfo:()=>JSON.stringify({configured:true,signedIn:true,email:'example@example.test'}),screen(){},speak(){},voices(){},
     open(action){window.calls.push({action});},
     write(action,payload){
      const data=JSON.parse(payload);window.calls.push({action,data});
      if(action==='saveManualBatch'&&window.rejectBatch)return 'A reminder time has passed. Nothing saved.';
      const rows=action==='saveManualBatch'?data.rows:action==='save'?[data]:[];
      state.lastSavedAlerts=rows.map(r=>{
       const list=r.event?state.events:state.tasks,id='t-'+(state.tasks.length+state.events.length+1);
       list.push({...r,id,priority:'medium',category:'Personal',repeat:r.repeat||'none',status:'pending',done:false});return{id,status:'exact'};
      });
      return '';
     }
    };
   },theme);
   await p.goto('https://pingmee.invalid/');
   const quick=async()=>{await p.locator('#quickAddBtn').click();await p.getByRole('heading',{name:'Quick Add',exact:true}).waitFor();};
   await quick();
   assert.equal(await p.locator('.quick-tile').count(),4);
   assert.equal(await p.locator('#design-controls').count(),0);
   await p.getByRole('button',{name:/Assistant Speak or type/}).click();
   await p.locator('#voiceMic').waitFor();
   assert.ok((await p.evaluate(()=>window.calls)).some(x=>x.action.startsWith('voice')&&!x.action.includes('stop')));
   await p.locator('[data-close]').click();
   await quick();await p.getByRole('button',{name:/New reminder Choose/}).click();
   await p.locator('#title').fill('Quick single');
   await p.locator('#date').fill('2099-09-16');await p.locator('#time').fill('18:00');
   await p.getByRole('button',{name:'Save reminder',exact:true}).click();
   await p.getByText('Quick single',{exact:true}).first().waitFor();
   await p.locator('#nav [data-page="Home"]').click();await quick();
   await p.getByRole('button',{name:/New event Birthdays/}).click();
   await p.locator('#eventTitle').fill('Quick birthday');await p.locator('#eventDate').fill('2099-09-17');
   await p.getByRole('button',{name:'Save event',exact:true}).click();
   await p.getByText('Quick birthday',{exact:true}).first().waitFor();
   await p.locator('#nav [data-page="Home"]').click();await quick();
   await p.getByRole('button',{name:/Batch add Add several/}).click();
   const form=p.locator('#manualBatchForm'),rows=form.locator('fieldset');
   await p.getByRole('button',{name:'Add row'}).click();assert.equal(await rows.count(),3);
   await rows.nth(2).getByRole('button',{name:'Remove'}).click();assert.equal(await rows.count(),2);
   assert.deepEqual(await rows.locator('[name=alarmMode]').evaluateAll(els=>els.map(e=>e.checked)),[true,true]);
   await rows.nth(1).locator('[name=alarmMode]').uncheck();
   for(const [i,title] of ['Batch one','Batch two'].entries()){
    await rows.nth(i).getByRole('textbox',{name:'Task name'}).fill(title);
    await rows.nth(i).locator('[name=date]').fill('2099-09-18');
    await rows.nth(i).locator('[name=time]').fill('1'+i+':30');
   }
   await form.getByRole('button',{name:'Review'}).click();
   assert.equal(await p.locator('.manual-batch-review li').count(),2);
   assert.ok(!(await p.evaluate(()=>window.calls.some(x=>x.action==='saveManualBatch'))));
   await p.getByRole('button',{name:'Edit',exact:true}).click();
   assert.equal(await rows.nth(1).locator('[name=title]').inputValue(),'Batch two');
   assert.equal(await rows.nth(1).locator('[name=alarmMode]').isChecked(),false);
   await form.getByRole('button',{name:'Review'}).click();
   await p.evaluate(()=>window.rejectBatch=true);await p.locator('#manualBatchSave').click();
   await p.getByText('A reminder time has passed. Nothing saved.',{exact:true}).waitFor();
   await p.evaluate(()=>window.rejectBatch=false);await p.locator('#manualBatchSave').click();
   await p.getByText('Batch one',{exact:true}).first().waitFor();
   await p.getByText('Batch two',{exact:true}).first().waitFor();
   assert.deepEqual((await p.evaluate(()=>window.calls)).filter(x=>x.action==='saveManualBatch').at(-1).data.rows.map(x=>x.title),['Batch one','Batch two']);
   assert.deepEqual((await p.evaluate(()=>window.calls)).filter(x=>x.action==='saveManualBatch').at(-1).data.rows.map(x=>x.alarmMode),[true,false]);
   assert.deepEqual(errors,[]);
   console.log(width,theme,'Quick Add: voice entry, reminder, event, batch review, reject and retry');
   await p.close();
  }
 }finally{await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1});
