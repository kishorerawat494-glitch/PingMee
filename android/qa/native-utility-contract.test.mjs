import test from 'node:test';
import assert from 'node:assert/strict';
import {existsSync, readFileSync} from 'node:fs';

const main=new URL('../app/src/main/',import.meta.url);
const get=path=>readFileSync(new URL(path,main),'utf8');
const base='java/com/pingmee/app/';
const auth=get(base+'feature/auth/AuthGateway.java');
const records=get(base+'feature/auth/NativeUtilityRecords.java');
const native=get(base+'ui/NativeRoot.kt');

test('native utility handoff and writes share the verified signed-in account boundary',()=>{
  assert.match(records,/uuid\(owner\).*current\.test\(owner,lease\)/);
  assert.match(auth,/allowsAccount\(owner,lease,this::localActionCurrent\)/);
  for (const name of ['readNativeUtility','writeNativeUtility']) {
    assert.match(auth,new RegExp(name+'\\([^)]*\\)\\{\\s*synchronized\\(AuthSessionGate.LOCK\\)\\{\\s*requireUtilityAccount\\(owner,lease\\)'));
  }
  assert.match(auth,/nativeUtilityHandoff\(owner,lease\);\}/);
  assert.match(auth,/throw new NativeUtilityRecords\.Access\(NativeUtilityRecords\.Failure\.HANDOFF,e\)/);
});

test('fresh verified accounts do not require a WebView handoff to use utilities',()=>{
  assert.match(auth,/archive\.isEmpty\(\)\?NativeUtilityRecords\.empty\(kind\):NativeUtilityRecords\.importRows\(kind,owner,archive,queue\)/);
  const todo=auth.split('private String currentTodos(')[1].split('private static String nativeUtilityKey(')[0];
  assert.match(todo,/requireUtilityAccount\(owner,lease\)/);
  assert.match(todo,/archive\.isEmpty\(\)\?"\[\]"/);
  assert.doesNotMatch(auth,/captureUtilityHandoff\s*\(/);
});

test('rows, queue and epoch commit together before retry for a native mutation',()=>{
  const method=auth.split('void writeNativeUtility(')[1].split('private static String utilityRowKey(')[0];
  assert.match(method,/read\(key,""\)\.equals\(expected\)/);
  assert.match(method,/store\.edit\(\)\.putString\(key,encrypt\(next\)\)/);
  assert.match(method,/edit\.putString\(outbox,encrypt\(queue\.toString\(\)\)\)/);
  assert.match(method,/\.putString\(utilityEpochKey\(owner\)/);
  assert.equal([...method.matchAll(/\.commit\(\)/g)].length,1);
  assert.ok(method.indexOf('edit.commit()')<method.indexOf('retryUtilityV2()'));
});

test('native sync preserves existing cloud wire fields and shares the durable storage queue',()=>{
  const note=get(base+'ui/data/NotesRepository.kt');
  const expenses=get(base+'ui/data/ExpensesRepository.kt');
  assert.match(note,/payload\.put\("text", row\.getString\("text"\)\)/);
  assert.match(expenses,/\.put\("cat", category\)\.put\("date", draft\.date\.toString\(\)\)/);
  assert.match(auth,/String outbox="utility-v2-"\+owner/);
  assert.match(auth,/retryUtilityV2\(\)/);
  assert.match(records,/row\.getJSONArray\("_utilityOps"\)/);
  assert.match(records,/if\(!tombstone\).*next\.put\(row\)/);
});

test('native utilities use real routes, owner-scoped stores and typed UI dates',()=>{
  for(const [route,title] of [['notes','Notes'],['expenses','Expenses'],['habits','Habits'],['focus','Focus']]){
    assert.match(native,new RegExp('composable\\("'+route+'"\\).*'+title+'Screen\\(store\\)'));
    assert.doesNotMatch(get(base+'ui/screens/'+title+'Screen.kt'),/(?:LocalDate|LocalTime|Instant)\.parse\(|ZoneId\.of\(/);
  }
  assert.match(native,/hostScope\?\.cancel\(\)/);
  assert.match(native,/focusCheck\?\.cancel\(\)/);
});

test('Compose is the sole Android UI, with no legacy assets, bridge or build switch',()=>{
  const build=readFileSync(new URL('../app/build.gradle',import.meta.url),'utf8');
  assert.doesNotMatch(build,/pingmeeNativeUi|PINGMEE_NATIVE_UI|preparePingMeeNativeAssets/);
  const mainActivity=get(base+'feature/home/MainActivity.java');
  assert.match(mainActivity,/NativeRoot\.install\(this\)/);
  assert.doesNotMatch(mainActivity,/android\.webkit|WebView|UiBridge|evaluateJavascript/);
  for (const path of ['assets/interface.html','assets_src','assets/i18n','../../../i18n']) {
    assert.equal(existsSync(new URL(path,main)),false,path);
  }
});
