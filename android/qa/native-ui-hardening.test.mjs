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

test('Speak failures show a compact status and do not render listening visuals', () => {
  const speak = read('LiveVoiceSheet.kt');
  assert.match(speak, /if \(live && voice\.failed\) \{\s*SpeakConnectionNotice\(/);
  assert.match(speak, /else if \(live\) \{[\s\S]*?SpeakOrb\(colors, if \(voice\.micActive\) voice\.amplitude else 0f\)/);
  assert.match(speak, /if \(voice\.micActive\) SpeakWave\(/);
  assert.match(speak, /IconButton\(onClick = model::closeVoice\)/);
  assert.match(speak, /if \(voice\.failed\) \{\s*Icon\(Icons\.Filled\.Refresh/);
});

test('Tasks and Planner cache list derivation and use known zones; the bottom-bar Speak action has a vector', () => {
  assert.match(read('HomeScreen.kt'), /remember\(state\?\.tasks,route,local,zone\)/);
  const root = read('../NativeRoot.kt');
  assert.match(root, /ApprovedBottomBar\(route=backgroundRoute,dark=prefs\.dark,open=model::openRoute,speak=model::openVoice\)/);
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
  const cover = media.split('internal fun FamilyCover(')[1].split('internal fun FamilyAvatar(')[0];
  assert.match(cover, /it\.width\.toFloat\(\) \/ it\.height/);
  assert.match(cover, /contentScale = ContentScale\.Fit/);
  assert.doesNotMatch(cover, /ContentScale\.Crop/);
  assert.match(media, /R\.string\.pm_family_photo/);
  assert.match(root, /families\.value\.selected\?\.takeIf \{ it\.id == group\.id && it\.owned \}/);
  assert.match(root, /_data\.value\?\.scope != pick\.scope/);
  assert.match(gateway, /"\/cover\.webp"/);
  assert.match(gateway, /"authenticated\/"\+bucket/);
  assert.match(gateway, /"\/avatar\.jpg"/);
  assert.match(normalize, /Bitmap\.CompressFormat\.WEBP_LOSSY/);
});

test('Bottom navigation has fluid transitions, custom glyphs and existing tab routes', () => {
  const root = read('../NativeRoot.kt');
  assert.match(root, /enterTransition = \{ fadeIn\(tween/);
  assert.match(root, /exitTransition = \{ fadeOut\(tween/);
  assert.match(root, /animateColorAsState/);
  assert.match(root, /nav\.currentDestination\?\.route != destination/);
  for (const [name, glyph] of [
    ['today', 'pm_nav_home_outline'], ['tasks', 'pm_nav_tasks_approved'],
    ['speak', 'ic_pingmee_mic'], ['planner', 'pm_nav_planner_approved'], ['events', 'pm_nav_events_approved']
  ]) assert.match(root, new RegExp('Triple\\("' + name + '", R\\.string\\.\\w+, R\\.drawable\\.' + glyph + '\\)'));
});

test('Speak starts from the bottom bar after consent and keeps first-use opt-in in the sheet', () => {
  const root = read('../NativeRoot.kt');
  const sheet = read('LiveVoiceSheet.kt');
  const activity = read('../../feature/home/MainActivity.java');
  const settings = read('SettingsScreen.kt');
  assert.match(root, /fun openVoice\(\) \{[\s\S]*?showVoice\.value = true\s+if \(_data\.value\?\.signedIn == true && host\?\.nativeLiveConsent\(\) == true\) listen\(\)/);
  assert.match(sheet, /onClick = model::enableVoiceAndListen/);
  assert.match(root, /nativeVoicePreferences\(true, prefs\.value\.style\)\s+if \(h\.nativeLiveConsent\(\)\) listen\(\)/);
  assert.match(activity, /optBoolean\("liveReminderAudio",false\)/);
  assert.match(activity, /requestPermissions\(new String\[\]\{Manifest\.permission\.RECORD_AUDIO\}/);
  assert.match(root, /LiveVoiceState\.Stage\.INTERRUPTED, LiveVoiceState\.Stage\.PLANNING -> true/);
  assert.match(sheet, /voice orb pulse/);
  assert.doesNotMatch(settings, /"Aoede"|"Charon"|"Gemini/);
});

test('Family photos fade on receipt but unchanged refreshes retain the same bitmap', () => {
  const media = read('FamilyMediaUi.kt');
  const family = read('FamilyScreen.kt');
  assert.match(media, /digest\.contentEquals\(previous\.digest\)\) previous/);
  assert.match(media, /key\(scope, group, member\)/);
  assert.match(media, /LaunchedEffect\(bitmap\) \{\s*opacity\.animateTo\(1f, tween\(durationMillis = 240/);
  assert.match(media, /familyPhotoFade\(bitmap\), contentScale = ContentScale\.Fit/);
  assert.match(media, /if \(canEdit\) IconButton\(onClick = edit, enabled = !busy\)/);
  assert.match(family, /pm_members[\s\S]*?fontFamily=homeTitle/);
  assert.match(family, /onClick=\{model\.familyCode\(group,false\)\}/);
});

test('Approved Family detail places real group name, uncropped cover, invite and members in order', () => {
  const screen = read('FamilyScreen.kt');
  const detail = screen.slice(screen.indexOf('Text(group.label,Modifier.weight(1f)'));
  assert.match(detail, /Text\(group\.label[\s\S]*FamilyCover\(cover,palette,group\.owned,photoBusy\)[\s\S]*item\(key = "family-invite"\) \{\s*Button\([\s\S]*item\(key = "family-code"\)[\s\S]*pm_members/);
  assert.doesNotMatch(detail, /The Rawat Family/);
  const media = read('FamilyMediaUi.kt');
  assert.match(media, /pm_family_photo\), Modifier\.weight[\s\S]*pm_family_photo_change[\s\S]*ContentScale\.Fit/);
});

test('Home opens a dismissible Utilities dialog with background-only blur and real module routes', () => {
  const root = read('../NativeRoot.kt');
  const panel = read('UtilitiesScreen.kt');
  assert.match(read('ApprovedHomeScreen.kt'), /onClick=\{model\.openRoute\("utilities"\)\}/);
  assert.match(root, /utilitiesVisible && Build\.VERSION\.SDK_INT >= Build\.VERSION_CODES\.S\)\s*Modifier\.blur\(12\.dp\)/);
  assert.match(root, /dialog\("utilities", dialogProperties = DialogProperties\(\s*dismissOnBackPress = true, dismissOnClickOutside = true/);
  assert.match(root, /nav\.currentDestination\?\.route == "utilities" && nav\.popBackStack\(\)[\s\S]*?nav\.navigate\(toolRoute\)/);
  assert.match(panel, /testTag\("pingmee:utilities:dialog"\)/);
  assert.match(panel, /entries\.take\(4\)\.chunked\(2\)/);
  assert.match(panel, /UtilityTile\(entries\.last\(\), palette, horizontal = true/);
  for (const route of ['todos', 'notes', 'expenses', 'habits', 'focus']) assert.match(panel, new RegExp('Entry\\("' + route + '"'));
});
