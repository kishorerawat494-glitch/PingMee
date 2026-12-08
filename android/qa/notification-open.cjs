const { chromium } = require('playwright');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const html = fs.readFileSync('app/src/main/assets/interface.html','utf8');
(async()=>{
  for(const width of [320,390]){
   const browser = await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
   try {
      const page = await browser.newPage({viewport:{width,height:750},timezoneId:'Asia/Kolkata'});
      const errors=[], requests=[];
      page.on('pageerror', error=>errors.push(error.message));
      await page.route('**/*',route=>route.request().url()==='https://remindai.invalid/'?route.fulfill({contentType:'text/html',body:html}):(requests.push(route.request().url()),route.abort()));
      await page.addInitScript(()=>{
        const settings={welcomeSeen:true,setupLanguageSeen:true,uiLocale:'en'};
        const task={id:'9007199254740993',title:'Call Rahul',date:'2026-12-06',time:'17:00',status:'notified',category:'Personal',priority:'medium',repeat:'none'};
        const event={id:'24',title:'Birthday dinner',date:'2026-12-10',time:'18:00',nextDate:'2026-12-10',type:'Birthday',repeat:'yearly',advanceDays:0};
        const state={tasks:[task],events:[event],checklists:[],notifications:true,exact:true,settings};
        let target=task.id;
        window.writes=[];
        window.testNotification=(id)=>{target=id;window.refreshNative();};
        window.RemindNative={
          takeAlertTarget:()=>{const id=target;target='';return id;},
          state:()=>JSON.stringify(state),
          write:(action,body)=>{writes.push(action);if(action==='settings'){state.settings=JSON.parse(body);return '';}return 'Unexpected';},
          open:()=>{},screen:()=>{},pilotEnabled:()=>false
        };
      });
      await page.goto('https://remindai.invalid/');
      assert.equal(await page.locator('#title').inputValue(),'Call Rahul');
      assert.equal(await page.locator('#phone').getAttribute('data-page'),'Tasks');
      await page.locator('[data-close]').click();
      await page.evaluate(()=>window.refreshNative());
      assert.equal(await page.locator('#sheet').isHidden(),true);
      await page.evaluate(()=>testNotification('24'));
      assert.equal(await page.locator('#eventTitle').inputValue(),'Birthday dinner');
      assert.equal(await page.locator('#phone').getAttribute('data-page'),'Events');
      await page.locator('[data-close]').click();
      await page.evaluate(()=>testNotification('99'));
      assert.equal(await page.locator('#sheet').isHidden(),true);
      assert.deepEqual(await page.evaluate(()=>writes),['settings']);
      await page.evaluate(()=>startIntro(true));await page.locator('.intro-screen').waitFor();
      await page.evaluate(()=>testNotification('24'));assert.equal(await page.locator('#eventTitle').inputValue(),'Birthday dinner');
      assert.equal(await page.locator('.intro-screen').count(),0);
      assert.deepEqual(errors,[]);assert.deepEqual(requests,[]);
      console.log(width+' px: cold reminder, warm event, one-shot routing, ignored missing record, no network or reminder writes');
      await page.close();
   }finally{await browser.close();}
  }
})().catch(e=>{console.error(e);process.exitCode=1;});
