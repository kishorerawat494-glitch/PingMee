const assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm'),path=require('node:path');
const local=path.join(__dirname,'quick-add.js'); const source=fs.readFileSync(fs.existsSync(local)?local:path.join(__dirname,'../app/src/main/assets_src/js/pages/quick-add.js'),'utf8');
const ctx=vm.createContext({rcopy:(en,hi)=>en});vm.runInContext(source,ctx);
const rows=Array.from({length:20},(_,i)=>({title:'Reminder '+i,date:'2099-09-18',time:'18:30',alarmMode:i!==1}));
const validate=(r,old=[])=>ctx.manualBatchValidation(r,old,0);
assert.equal(validate(rows),'');assert.equal(validate(rows.slice(0,2)),'');assert.ok(validate(rows.slice(0,1)));assert.ok(validate([...rows,{...rows[0],title:'Another'}]));assert.ok(validate([rows[0],{...rows[0],title:' REMINDER 0 '} ]));assert.ok(validate(rows,[{...rows[1],done:false}]));assert.equal(validate(rows,[{...rows[1],done:true}]),'');assert.ok(validate([rows[0],{...rows[1],title:' '} ]));assert.ok(validate([rows[0],{...rows[1],time:'99:00'}]));assert.ok(ctx.manualBatchValidation(rows,[],Date.UTC(2100,0,1)));
assert.match(source,/r.alarmMode!==false\?'checked'/);assert.match(source,/validation\|\|send\('saveManualBatch',\{rows\},form\.dataset\.actionBinding\)/);assert.match(source,/save.disabled=false/);assert.match(source,/manualBatch\(rows\)/);
console.log('PASS: 10 batch validation tests and 4 source contract checks');
