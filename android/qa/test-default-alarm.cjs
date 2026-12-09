const assert=require('node:assert/strict'), fs=require('node:fs'),vm=require('node:vm'),path=require('node:path');
const source=process.argv[2]?path.resolve(process.argv[2]):path.resolve(__dirname,'../app/src/main');
const relative={'tasks.js':'assets_src/js/pages/tasks.js','speak.js':'assets_src/js/pages/speak.js','events.js':'assets_src/js/core/events.js','MainActivity.java':'java/com/pingmee/app/feature/home/MainActivity.java'};
const read=n=>fs.readFileSync(path.join(source,relative[n]),'utf8');
const tasks=read('tasks.js'),speak=read('speak.js'),events=read('events.js'),native=read('MainActivity.java');
const scope={db:{alarmModeSupported:true,alarmVoiceAvailable:true,alarmFullScreen:true,notifications:true},isPreview:false,esc:String,tCopy:String,rcopy:x=>x,LCopy:(s,...a)=>s.reduce((r,x,i)=>r+x+(a[i]??''),''),key:()=> '2030-01-01',days:()=> '2030-01-01',choice:()=>'',artHero:()=>'',sheetHtml:(t,h)=>scope.html=h};
vm.createContext(scope);vm.runInContext(tasks.slice(tasks.indexOf('function taskForm('),tasks.indexOf('function commitTask(')),scope);
for(const [record,expected] of [[{},true],[{date:'2030-01-01'},true],[{id:'12',alarmMode:false},false],[{id:'12',alarmMode:true},true],[{id:'12'},false],[{alarmMode:false},false]]){scope.taskForm(record);assert.equal(/id="alarmMode"[^>]*\bchecked\b/.test(scope.html),expected,JSON.stringify(record));}
assert.match(native,/if\(!event&&\(r==null\|\|data.has\("alarmMode"\)\)\)/);assert.match(native,/boolean alarm=data.optBoolean\("alarmMode",true\)/);assert.match(native,/alarmModes.add\(row.optBoolean\("alarmMode",true\)\)/);
assert.match(speak,/pendingConfirmation=\{[^\n]+alarmMode:d.alarmMode!==false/);assert.match(speak,/send\('save',\{[^\n]+alarmMode:d.alarmMode!==false/);assert.match(events,/job.rows.map\(x=>\(\{[^\n]+alarmMode:true/);assert.match(tasks,/data.alarmMode=form.elements.alarmMode.checked/);
const quick=fs.readFileSync(path.join(source,'assets_src/js/pages/quick-add.js'),'utf8');
const bundle=fs.readFileSync(path.join(source,'assets/interface.html'),'utf8').replace(/\r\n/g,'\n');
for(const [name,content] of Object.entries({tasks,speak,events,quick}))assert.ok(bundle.includes(content.replace(/\r\n/g,'\n').trim()),`Android bundle missing current ${name} source`);
assert.match(native,/case "saveVoiceBatch", "saveManualBatch" ->/);
assert.match(quick,/r.alarmMode!==false\?'checked'/);
assert.match(quick,/send\('saveManualBatch',\{rows\}\)/);
assert.match(native,/if\(alarmModes.get\(i\)\)AlarmMode.select/);
console.log('PASS: 8 additional checks for native batch routing, default alarm toggles and bundle parity');
console.log('PASS: 6 executed manual-form cases; 7 source assertions (native event guard, defaults, batch, confirmation and explicit opt-out).');
