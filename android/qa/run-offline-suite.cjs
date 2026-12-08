/* Run from the source root: CHROME=/path/to/chrome node qa/run-offline-suite.cjs.
 * Browser fixtures test the WebView UI and its native bridge payloads, not Android delivery.
 * Historical onboarding/account/legacy preview tests are intentionally separate.
 */
const {spawnSync}=require('node:child_process');
const path=require('node:path');
if(!process.env.CHROME){
 console.error('Set CHROME to the Chromium executable used by the QA fixtures.');
 process.exit(2);
}
const cases=[
 'offline-release','first-run-alert-default','first-run-journey',
 'voice-alarm-scheduling','alarm-mode','alarm-voice','voice-alert-status','voice-batch','voice-events',
 'spoken-session','hinglish-transcript','regional-voice','voice-language-fixes','listening-spacing',
 'notification-open','profile-details','feedback-settings','two-themes','header-icons',
 'light-nav-indicator','dark-icons','mic-dock','planner-refresh','tasks-layout',
];
let failures=0;
for(const test of cases){
 const result=spawnSync(process.execPath,[path.join(__dirname,test+'.cjs')],{
  cwd:path.resolve(__dirname,'..'),stdio:'inherit',env:process.env,timeout:30_000,
 });
 if(result.status!==0){failures++;console.error(test+': failed',result.error||result.signal||result.status);}
}
console.log(`Offline browser suite: ${cases.length-failures}/${cases.length} passed.`);
process.exitCode=failures?1:0;
