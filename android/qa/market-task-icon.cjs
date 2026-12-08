const {chromium}=require('playwright'),assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
 try{
  const p=await b.newPage();
  const html=fs.readFileSync('app/src/main/assets/interface.html','utf8');
  await p.route('https://remindai.invalid/**',r=>r.fulfill({contentType:'text/html',body:html}));
  await p.addInitScript(()=>{window.RemindNative={state:()=>JSON.stringify({tasks:[],events:[],checklists:[],settings:{uiLocale:'en',welcomeSeen:true},offlineRelease:true}),screen:()=>{},open:()=>{},accountInfo:()=>'{}'};});
  await p.goto('https://remindai.invalid/');
  for(const title of ['Market','Market jaana','go to the market','Bazaar jana','बाज़ार जाना','बाजार जाना','मार्केट से सामान लाना']){
   const match=await p.evaluate(title=>taskIcon({title,category:'Personal'}),title);
   assert.match(match,/data-icon-key="shopping".*data:image\/webp;base64,/);
  }
  for(const title of ['Stock market update','Market research','Supermarket analytics']){
   assert.notEqual(await p.evaluate(title=>selectTaskIcon({title,category:'Work'}),title),'shopping');
  }
  console.log('Market/Bazaar shopping icon works across English, Hinglish and Hindi; stock/research tasks are not misclassified.');
 }finally{await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
