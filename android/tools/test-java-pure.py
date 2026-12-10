#!/usr/bin/env python3
"""Compile existing platform-independent smoke tests using Java 17 language/API level.
Legacy test package names are adapted in a temporary directory only.
This does not compile the Android application or Firebase dependencies.
"""
from pathlib import Path
import argparse, os, re, subprocess, tempfile, sys
root=Path(__file__).resolve().parents[1]
java=root/'app/src/main/java'
qa=root/'qa'
classes=['AlarmCopyRules','AlarmDeliveryPolicy','BackupSnapshotPolicy','FamilyDeliveryPolicy','PlanRules','MarketDefaults','SmartPlanner','SpeechLocaleRules','ReminderAlertText','ProfilePhotoSizing','Ws08SchedulePolicy','ReminderWireRules','LocaleRules','AccountEvent','LiveTokenRequest','ExpenseValues','ProfilePhotoUri','VoiceBatchRules','ReminderOrder']
legacy={'AlarmCopySmoke':'com.pingmee.app.feature.reminder.alarm','GlobalMarketSmoke':'com.pingmee.app.feature.reminder.data','MarketSmoke':'com.pingmee.app.feature.reminder.data','RulesSmoke':'com.pingmee.app.feature.reminder.data','SpeechLocaleSmoke':'com.pingmee.app.feature.voice'}
tests=['AlarmCopySmoke','AlarmDeliveryPolicySmoke','BackupSnapshotPolicyTest','FamilyDeliveryPolicySmoke','FamilyDeliveryPolicyTest','GlobalMarketSmoke','MarketSmoke','RecurrenceSmoke','RulesSmoke','SpeechLocaleSmoke','ReminderAlertTextSmoke','ProfilePhotoSizingCheck','NativeReschedulePolicySmoke','NativeCompatibilitySmoke',
       'ExpenseValuesSmoke','LiveHardeningSmoke','ProfilePhotoUriSmoke','ReminderOverlapSmoke']
parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument('--json-jar',type=Path,help='Pinned org.json:json:20250107 dependency for structured voice and utility handoff smoke tests.')
args=parser.parse_args()
json_cases={
    'StructuredVoicePlanSmoke': {'StructuredVoicePlan','VoiceToolLedger','SmartPlanner','ReminderWireRules','ReminderOrder'},
    'UtilityHandoffSmoke': {'UtilityHandoff'},
}
if args.json_jar:
    if not args.json_jar.is_file(): parser.error('--json-jar does not exist')
    tests.extend(json_cases)
else:
    print('NOT RUN StructuredVoicePlanSmoke and UtilityHandoffSmoke: pass --json-jar with the pinned org.json dependency.')
failed=0
for name in tests:
    with tempfile.TemporaryDirectory() as tmp:
        source=(qa/f'{"SpeechLocaleSmoke" if name=="ReminderAlertTextSmoke" else name}.java').read_text()
        if name=='SpeechLocaleSmoke':
            # Original legacy fixture spans two packages after the refactor.
            source=source.split('  long due=')[0]+'  System.out.println("Speech locale assertions passed.");\n }\n}\n'
        elif name=='ReminderAlertTextSmoke':
            source='package com.pingmee.app.feature.reminder.alarm;\nimport java.time.*;\nimport java.util.*;\npublic class ReminderAlertTextSmoke {public static void main(String[] args) {\n  long due='+source.split('  long due=',1)[1]
        if name in legacy:
            source=source.replace('package com.remindai.mvp;',f'package {legacy[name]};',1)
        f=Path(tmp)/f'{name}.java'; f.write_text(source)
        # Compile only classes actually referenced by the fixture or each other.
        refs=set(re.findall(r'\b(?:'+ '|'.join(classes) +r')\b',source))
        if 'Ws08SchedulePolicy' in refs:refs.add('PlanRules')
        if 'ExpenseValues' in refs:refs.add('ReminderWireRules')
        if 'VoiceBatchRules' in refs:refs.add('ReminderOrder')
        if 'PlanRules' in refs:refs.add('ReminderWireRules')
        refs.update(json_cases.get(name, set()))
        src=[str(next(java.rglob(c+'.java'))) for c in sorted(refs)]
        deps=[str(args.json_jar.resolve())] if name in json_cases else []
        p=subprocess.run(['javac','--release','17','-encoding','UTF-8','-cp',os.pathsep.join([tmp,*deps]),'-d',tmp,*src,str(f)],capture_output=True,text=True)
        if not p.returncode:
            package=re.search(r'^package ([\w.]+);',source,re.M)
            p=subprocess.run(['java','-cp',os.pathsep.join([tmp,*deps]),(package.group(1)+'.' if package else '')+name],capture_output=True,text=True)
        status='PASS' if not p.returncode else 'FAIL'; failed+=bool(p.returncode)
        print(f'{status} {name}: {(p.stdout+p.stderr).strip()}',flush=True)
print(f'Pure Java suites: {len(tests)-failed}/{len(tests)} passed.')
sys.exit(bool(failed))
