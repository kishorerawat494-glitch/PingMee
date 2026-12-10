import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const screens = new URL('../app/src/main/java/com/pingmee/app/ui/screens/', import.meta.url);
const read = name => readFileSync(new URL(name, screens), 'utf8');

test('native task, Family and voice editing all use the same Material 3 pickers', () => {
  for (const file of ['TaskEditorSheet.kt', 'FamilyScreen.kt', 'LiveVoiceSheet.kt']) {
    const source = read(file);
    assert.match(source, /ReminderDateTimePicker\s*\(/, file);
    assert.doesNotMatch(source, /Local(Date|Time)\.parse|Instant\.parse|pm_date_yyyy_mm_dd|pm_time_hh_mm/, file);
    assert.doesNotMatch(source, /rememberDatePickerState|rememberTimePickerState/, file);
  }
  const picker = read('ReminderDateTimePicker.kt');
  assert.match(picker, /DatePickerDialog\(/);
  assert.match(picker, /TimePicker\(clock\)/);
  assert.match(picker, /DateFormat\.is24HourFormat\(context\)/);
  assert.match(picker, /ZoneOffset\.UTC/);
});

test('malformed remote Family schedules use localized state without interpreting raw timezone strings', () => {
  const family = read('FamilyScreen.kt');
  assert.match(family, /due\s*!=\s*null\s*&&\s*zone\s*!=\s*null/);
  assert.match(family, /pm_family_time_unavailable/);
  assert.doesNotMatch(family, /ZoneId\.of\(/);
});

test('Speak offers explicit online Retry and no alternate offline/device or typed parser', () => {
  const speak = read('LiveVoiceSheet.kt');
  assert.match(speak, /voice\.failed.*R\.string\.pm_retry/);
  assert.match(speak, /onClick\s*=\s*model::listen/);
  assert.doesNotMatch(speak, /nativeOfflineListen|SmartPlanner|prepareText|pm_type_instead|pm_use_device_voice|model\.listen\(false\)/);
});

test('Tasks and Planner cache list derivation and use known zones; the bottom-bar Speak action has a vector', () => {
  assert.match(read('HomeScreen.kt'), /remember\(state\?\.tasks,route,local,zone\)/);
  const root = read('../NativeRoot.kt');
  assert.match(root, /ApprovedBottomBar\(route,prefs\.dark,model::openRoute,model::openVoice\)/);
  assert.match(root, /painterResource\(R\.drawable\.ic_pingmee_mic\)/);
  assert.match(read('PlannerScreen.kt'), /remember\(data\?\.tasks,tab,todayByZone\)/);
  assert.doesNotMatch(read('PlannerScreen.kt'), /ZoneId\.of\(/);
  assert.doesNotMatch(read('RescheduleScreen.kt'), /ZoneId\.of\(/);
  const icon = readFileSync(new URL('../app/src/main/res/drawable/ic_pingmee_mic.xml', import.meta.url), 'utf8');
  assert.match(icon, /<vector[\s\S]*<path[\s\S]*android:pathData=/);
});

test('profile decoder uses keyed background production and bounded MIME-checked decoding', () => {
  const account = read('AccountControls.kt');
  assert.match(account, /key\(image\)/);
  assert.match(account, /withContext\(Dispatchers\.Default\)\{decodeProfileImage\(image\)\}/);
  assert.match(account, /ProfilePhotoUri\.decode\(uri\)/);
  assert.match(account, /inJustDecodeBounds\s*=\s*true/);
  assert.match(account, /outMimeType\s*!=\s*source\.mime\(\)/);
});

test('Events has a dedicated route with independent birthday and event sections and safe draft defaults', () => {
  const events = read('EventsScreen.kt');
  const editor = read('TaskEditorSheet.kt');
  assert.match(read('../NativeRoot.kt'), /composable\("events"\)\{EventsScreen\(state,prefs\.dark,model\)\}/);
  assert.match(events, /visible\.filter\s*\{\s*it\.birthday\s*\}/);
  assert.match(events, /visible\.filterNot\s*\{\s*it\.birthday\s*\}/);
  for (const kind of ['All', 'Birthdays', 'Anniversaries', 'Other', 'Past']) {
    assert.match(events, new RegExp('\\b' + kind + '\\(R\\.string\\.'));
  }
  assert.match(events, /repeat\s*=\s*EventDefaults\.repeatFor\(kind\)/);
  assert.match(events, /model\.beginEditor\(TaskEditor\(row\.task\)\)/);
  assert.match(editor, /if\(d\.eventType!=kind\)d=d\.copy\(eventType=kind,\s*repeat=EventDefaults\.repeatAfterKindChange\(kind,d\.repeat,d\.existing!=null\)/);
  assert.doesNotMatch(events, /ZoneId\.of|LocalDate\.parse|Instant\.parse/);
});

test('Profile shares an account-scoped avatar and preserves auth and photo confirmations', () => {
  const profile = read('SettingsScreen.kt');
  const photos = read('AccountControls.kt');
  const root = read('../NativeRoot.kt');
  assert.match(root, /observeProfilePhoto\(state\?\.takeIf\{it\.signedIn\}\?\.scope,model\)/);
  assert.match(photos, /isProfilePhotoScope\(scope\)/);
  assert.match(profile, /ProfileAvatar\(account\?\.email\.orEmpty\(\)/);
  assert.match(read('ApprovedHomeScreen.kt'), /ProfileAvatar\(data\?\.takeIf\{it\.signedIn\}/);
  assert.match(profile, /model\.profilePhoto\("pick", user\.scope\)/);
  assert.match(profile, /confirm = ProfileConfirm\.DeleteAccount/);
  assert.match(profile, /ProfileConfirm\.DeleteAccount -> account\?\.let \{ model\.deletion\(true, it\.scope\)/);
  assert.match(profile, /if \(message\.awaitingCode\) \{[\s\S]*pm_email_verification_code/);
  assert.match(profile, /model\.auth\(if \(isCreating\) "signup" else "signin"/);
});

test('Family Photo uses a private owner-gated WebP cover and distinct member avatars', () => {
  const family = read('FamilyScreen.kt');
  const media = read('FamilyMediaUi.kt');
  const root = read('../NativeRoot.kt');
  const gateway = read('../../feature/family/data/FamilyGateway.java');
  const normalize = read('../../feature/profile/ProfilePhoto.java');
  assert.match(family, /FamilyCover\(cover,palette,group\.owned,photoBusy\)/);
  assert.match(family, /picker\.launch\(arrayOf\("image\/\*"\)\)/);
  assert.match(family, /rememberFamilyImage\(scope,group\.id,m\.id,state\.mediaRevision,model\)/);
  assert.match(media, /aspectRatio\(16f \/ 9f\)/);
  assert.match(media, /R\.string\.pm_family_photo/);
  assert.match(root, /families\.value\.selected\?\.takeIf \{ it\.id == group\.id && it\.owned \}/);
  assert.match(root, /_data\.value\?\.scope != pick\.scope/);
  assert.match(gateway, /"\/cover\.webp"/);
  assert.match(gateway, /"authenticated\/"\+bucket/);
  assert.match(gateway, /"\/avatar\.jpg"/);
  assert.match(normalize, /Bitmap\.CompressFormat\.WEBP_LOSSY/);
});
