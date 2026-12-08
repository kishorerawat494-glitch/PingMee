const {chromium}=require('playwright'),a=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
const browser=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox']});
try{
 const p=await browser.newPage({viewport:{width:390,height:844},locale:'en-IN',timezoneId:'Asia/Kolkata'});
 p.setDefaultTimeout(3500);
 const html=fs.readFileSync('app/src/main/assets/interface.html','utf8'), errors=[];
 await p.route('https://pingmee.invalid/**',r=>r.fulfill({contentType:'text/html',body:html}));
 p.on('pageerror',e=>errors.push(e.message));
 await p.addInitScript(()=>{
  const date=new Date(Date.now()+86400000).toISOString().slice(0,10);
  const task={id:'1',cloudId:'a2056ed3-b06f-4361-a106-52c056f96e64',title:'Go to the market',date,time:'18:00',priority:'medium',category:'Personal',status:'pending',done:false};
  const state={tasks:[task],events:[],checklists:[],notifications:true,exact:true,settings:{uiLocale:'en',theme:location.search.includes('dark')?'dark':'light',setupLanguageSeen:true,welcomeSeen:true}};
  window.noteWrites=[];window.RemindNative={state:()=>JSON.stringify(state),accountInfo:()=>JSON.stringify({configured:true,signedIn:true,accountKey:'1f8d70d9-293a-4426-b37b-9dc8ceb727e1',email:'demo@example.test'}),screen(){},open(){},speak(){},utilitySync(op,payload){noteWrites.push([op,JSON.parse(payload)]);}};
 });
 for(const theme of ['light','dark']){
  await p.goto('https://pingmee.invalid/?'+theme);
  await p.evaluate(()=>{localStorage.clear();openSheet(openNotesTool)});
  await p.getByRole('button',{name:'Start a shopping list'}).click();
  a.equal(await p.locator('#quickNoteTitle').inputValue(),'Shopping list');
  await p.locator('.quick-item-text').fill('Rice');
  await p.locator('#quickNoteAddItem').click();await p.locator('.quick-item-text').nth(1).fill('Milk');
  await p.locator('#quickNotePinned').check();await p.locator('#quickNoteEditor button[type=submit]').click();
  await p.locator('#newPlainNote').click();
  await p.locator('#quickNoteTitle').fill('Weekend ideas');
  await p.locator('#quickNoteBody').fill('Pick a walking route.');
  await p.locator('#quickNoteEditor button[type=submit]').click();
  await p.locator('[data-note-filter=checklist]').click();
  a.equal(await p.getByText('Weekend ideas',{exact:true}).count(),0);
  await p.locator('#featureNoteSearch').fill('milk');
  await p.getByText('Milk',{exact:true}).waitFor();
  await p.getByRole('checkbox',{name:'Milk'}).check();
  await p.getByText('Checklist · 1 of 2 done',{exact:true}).waitFor();
  await p.locator('[data-note-filter=all]').click();await p.locator('#featureNoteSearch').fill('');
  const list=p.locator('.qn-card').filter({hasText:'Shopping list'});
  await list.getByRole('button',{name:'Remind me'}).click();
  a.equal(await p.locator('#quickNoteLink').isDisabled(),true);
  await p.locator('#quickNoteTask').selectOption({index:1});
  await p.getByRole('button',{name:'Link to task'}).click();
  await list.getByText('Go to the market',{exact:true}).waitFor();
  await p.setViewportSize({width:320,height:768});
  a.ok(await p.locator('.qn-screen').evaluate(e=>e.scrollWidth<=e.clientWidth+1));
  await p.setViewportSize({width:390,height:844});
  if(process.env.SHOTS)await p.locator('#phone').screenshot({path:process.env.SHOTS+'/Quick-Notes-'+theme+'.png',animations:'disabled',caret:'hide'});
  await list.getByRole('button',{name:'Reminder options'}).click();
  if(process.env.SHOTS&&theme==='light')await p.locator('#phone').screenshot({path:process.env.SHOTS+'/Quick-Notes-Link.png',animations:'disabled',caret:'hide'});
  await p.getByRole('button',{name:'Unlink',exact:true}).click();
  a.equal(await list.getByText('Go to the market',{exact:true}).count(),0);
  await list.getByRole('button',{name:'Remind me'}).click();
  await p.getByRole('button',{name:'Create reminder'}).click();
  await p.getByRole('button',{name:'Save reminder'}).waitFor();
  a.equal(await p.locator('[name=title]').inputValue(),'Shopping list');
  const ops=await p.evaluate(()=>noteWrites.filter(([op])=>op==='save_quick_note'));
  const rows=ops.map(([,d])=>d).filter(d=>d.title==='Shopping list');
  a.ok(rows.some(row=>row.reminder_id==='a2056ed3-b06f-4361-a106-52c056f96e64'));
  a.equal(new Set(rows.map(row=>row.id)).size,1);
 }
 a.deepEqual(errors,[]);
 console.log('PASS: Notes and checklist creation, item checkbox, search/filter/pin, link/unlink, reminder creation entry, stable note ID, 320px and both themes.');
}finally{await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1});
