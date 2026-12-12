import type {Page,Section} from '../schema';
import {site} from '../site';
type Copy={title:string; description:string; section:Section; intro?:string};

const copy:Record<string,Copy>={
 faq:{title:'PingMee frequently asked questions',description:'Find out how Android reminders work offline, what Family members see, and how to get release updates or delete your account.',
 section:{title:'What if I’m trying to fix a problem?',paragraphs:['If you already set a reminder and something didn’t happen as expected, start with the troubleshooting guide. It covers alerts that are silent, missing on a locked screen, or not reaching Family.'],links:[['Troubleshoot PingMee','/help/']]}},

 features:{
  title:'Reminders that fit how you plan your day',
  description:'Compare voice reminders, typed tasks, Planner, recurring events, offline alerts and shared Family reminders in PingMee for Android.',
  section:{title:'Find the right feature for the job',paragraphs:[
   'Use Speak for a thought you want to capture before it slips away. Use Add task when you already know the name and exact time or would rather not speak.',
   'Use Planner to see what’s coming up, not to duplicate a task. Use Events for a date you want to keep, such as a birthday. Use Family when someone else is responsible for the action.'
  ],links:[['Set your first Android reminder','/guide/'],['Choose between personal and Family reminders','/family/']]}
 },
 'how-it-works':{
  title:'How PingMee reminders work',
  description:'Explore five interactive sample flows for voice input, typed tasks, Planner, Family delivery and birthdays. No login or microphone needed.',
  section:{title:'Start with the walkthrough that answers your question',paragraphs:[
   'Want to know what happens after you speak? Start with Speak and follow the sample from review to alert. Want to know what another phone receives? Choose Family and compare the saved and delivered states.',
   'The walkthrough shows what each step means. To find out whether alerts work on your Android device, use the real-app test rather than the example on this page.'
  ],links:[['Open the Family walkthrough','/how-it-works/#family'],['Run a real alert test','/offline/test-offline-reminders/']]}
 },
 guide:{
  title:'Set and test your first Android reminder',
  description:'Go from first setup to a test alert: create a reminder, verify scheduling, lock your screen, and check what Android allows.',
  section:{title:'Before relying on an important reminder, run a quick test',steps:[
   'Create a personal reminder for two minutes from now. Give it a distinct name so you can tell it apart from an older test.',
   'Confirm the date, time and scheduled status. If the app says a required permission is missing, follow the settings prompt before expecting an alert.',
   'Lock the phone without turning it off. When the test is due, check separately whether you see the notification and hear the expected sound.',
   'If either is missing, use the alert guide to isolate the issue. Repeat with a new reminder after changing the setting.'
  ],links:[['Troubleshoot lock-screen alerts','/reminders/lock-screen-alerts/'],['Test an already scheduled alert offline','/offline/test-offline-reminders/']]}
 },
 family:{
  title:'Share a reminder, not your whole task list',
  description:'Set up a PingMee Family group, assign a reminder to a specific person, and understand what changes when their phone is offline.',
  section:{title:'Personal task or Family assignment?',paragraphs:[
   'Use a personal task if you are doing the shopping yourself. If someone else agreed to collect the groceries, assign just that reminder to them.',
   'Avoid putting unrelated personal details in its title or notes. For an important handoff, confirm the latest time on the recipient’s phone instead of assuming that a save on yours reached them.'
  ],links:[['Check delivery, edits and cancellations','/family/delivery-status/']]}
 },
 offline:{
  title:'What works offline in PingMee?',
  description:'Learn which personal reminders can alert without internet and why online Speak, account sync and new Family assignments need a connection.',
  section:{title:'Think about where the task needs to exist',paragraphs:[
   'A reminder you typed and scheduled on this phone can be checked here. Turning off the internet does not make it appear on a second phone.',
   'If you are switching devices, reconnect and check the actual task on the new phone before clearing or resetting the old one. Do not assume every kind of item is backed up.'
  ],links:[['Compare a connected and offline alert','/offline/test-offline-reminders/']]}
 },
 speak:{
  title:'Say the reminder. Check the time. Save it.',
  description:'Use Speak to create a voice reminder on Android, check how the app interpreted the date and time, or type the task instead.',
  section:{title:'Say a time you can verify on screen',paragraphs:[
   '“Remind me Friday morning” leaves a time to clarify. “Call the plumber Friday at 9 am” gives you a title and a time you can check against what you meant.',
   'If you say a name, an unusual place or a relative date, review the written result. Correct the existing reminder if it already saved; do not create an identical second one.'
  ],links:[['Set several reminders in one request','/speak/multiple-voice-reminders/']]}
 },
 reminders:{
  title:'Saved isn’t scheduled: check your Android alert',
  description:'Understand saved tasks, scheduled Android alarms, lock-screen notifications and spoken alerts. Find the right fix when one is missing.',
  section:{title:'What do you need at the due time?',paragraphs:[
   'If you only want the task in your list, saving it may be enough. If you expect an alert, check scheduling. If someone else needs the alert, check the recipient’s copy too.',
   'Seeing the notification and hearing a spoken announcement are different outcomes. Tell support which one was missing so they do not have to guess which setting to check.'
  ],links:[['Fix a missing popup or spoken alert','/reminders/lock-screen-alerts/']]}
 },
 planner:{
  title:'Plan your day around the reminders you already have',
  description:'Use PingMee Planner to look ahead, make space for travel and preparation, and review the changes when an appointment moves.',
  section:{title:'Give preparation its own place on the calendar',paragraphs:[
   'If a Friday appointment needs papers packed on Thursday, title the Thursday task for the action, not the appointment. When you look at Thursday, the reminder tells you what to do.',
   'If the appointment changes, review the related tasks and move only the ones affected. A preparation task you already completed does not need another alert.'
  ],links:[['Walk through an appointment and two prep tasks','/planner/plan-around-an-appointment/']]}
 },
 events:{
  title:'Keep birthdays on the calendar and prep in Tasks',
  description:'Use Events for birthdays and anniversaries. Keep one-off preparations in Tasks and confirm which dates repeat each year.',
  section:{title:'The date can stay even when the celebration moves',paragraphs:[
   'A birthday stays on its calendar date even when the party moves to the weekend. Keep the birthday in Events and the party booking in a separate task.',
   'Review the event type, repeat setting and next date. For a one-time occasion, turn off yearly repeat if it is selected.'
  ],links:[['Set up a yearly birthday reminder','/events/yearly-birthday-reminders/']]}
 },
 help:{
  title:'Fix PingMee alerts, sign-in and Family sync',
  description:'Find targeted fixes for missing notifications, silent alarms, Google sign-in errors, missing tasks and Family delivery problems.',
  section:{title:'The alert appeared, but it didn’t speak',paragraphs:[
   'If the notification arrived, start by checking the reminder’s alert mode and sound settings rather than assuming the task did not sync. If there was no visual notification either, check whether the reminder was scheduled and whether Android allows notifications.',
   'When asking for help, tell us which outcome happened: no notification, notification without sound, or sound without the expected popup. Mention whether the screen was locked.'
  ],links:[['Compare lock-screen and sound symptoms','/reminders/lock-screen-alerts/'],['Contact support without sharing private reminder details','/contact/']]}
 },
 privacy:{
  title:'Privacy Policy',
  description:'See what PingMee uses for sign-in, voice processing, reminders and Family sharing, and find the privacy and account deletion contacts.',
  section:{title:'Choose what you share',paragraphs:[
   'You can type a task instead of using online voice assistance. If a reminder contains private details, add only what the person receiving it needs to act. Sharing a particular reminder is not the same as publishing your personal task list.',
   'If you have a question about a particular item, tell support whether it came from a local reminder, a cloud feature or Family sharing. Do not send passwords, verification codes or unredacted private reminders.'
  ],links:[['Ask a privacy question','/contact/']]}
 },
 terms:{
  title:'Terms of Service',
  description:'Read the terms for PingMee accounts, reminder delivery, Family sharing, and the limitations of phone-based alerts.',
  section:{title:'Check delivery before relying on a shared reminder',paragraphs:[
   'If another person needs to act on a reminder, confirm that it reached them. A saved task on the sender’s device does not mean the recipient has seen it.',
   'Keep an independent way to track anything that cannot be missed. The website walkthrough uses sample data and does not create real alarms.'
  ]}
 },
 'delete-account':{
  title:'Delete your PingMee account and cloud data',
  description:'Request account deletion without opening the app. See what to put in the email and how cloud deletion differs from clearing this device.',
  section:{title:'If you can’t access the account email',paragraphs:[
   'Contact support and tell us that you no longer have access to the address tied to your PingMee account. Ask how to verify ownership before sending identifying information.',
   'Do not email a password or sign-in code. If you only want to clear data on this phone, use the device instructions above rather than requesting deletion of the cloud account.'
  ],links:[['Get account-deletion help','/contact/']]}
 },
 contact:{
  title:'Contact PingMee support',
  description:'Get help with Android alerts, sign-in, Family sharing, privacy or account deletion. See what to include in a support request.',
  section:{title:'Give us the smallest useful report',paragraphs:[
   'For an alert issue, include the expected time, whether the phone was powered on and locked, and whether you got a popup, sound or neither. Use a harmless test task if your reminder is private.',
   'For a Family sync issue, mention whether both phones were online and whether the recipient could see the latest time. Do not send your Family invite code.'
  ],links:[['Find an alert fix before emailing','/help/']]}
 },
 about:{
  title:'Meet PingMee, your personal reminder for Android',
  description:'Meet the Android reminder app built for quick voice capture, a clear daily schedule and sharing only the tasks you choose.',
  section:{title:'Who PingMee is for',paragraphs:[
   'It is for the moment you remember something but cannot do it yet: making a call after work, packing a form the night before, or asking someone else to collect groceries.',
   'You do not need to design a whole productivity system first. Start with one reminder, check its time, and add Planner or Family only when you need them.'
  ],links:[['Meet the developer','/developer/'],['See the first-reminder guide','/guide/']]}
 },
 plans:{
  title:'PingMee Free and planned Plus features',
  description:'Compare the core reminder features with PingMee Plus ideas for larger Family groups, shared planning and recurring assignments.',
  section:{title:'When would Plus make a difference?',paragraphs:[
   'If you mostly manage your own alerts or occasionally send one Family reminder, start with the core plan. Plus is being designed for households that have several people coordinating regular pickups, appointments or errands.',
   'The proposal is a shared weekly view and recurring Family assignments. Plus is not on sale, and no price, release date or usage limit has been announced.'
  ]}
 },
 developer:{
  title:'PingMee developer and Android app details',
  description:'Find the developer name, Android package ID and official links for PingMee support, privacy and account deletion.',
  section:{title:'Check the app or report an issue',paragraphs:[
   'Use the Android application ID '+site.androidAppId+' when you need to refer to the exact app. For troubleshooting, include your app version and Android version so the report points to the right build.'
  ],links:[['Send a support request','/contact/']]}
 },
 'speak/multiple-voice-reminders':{
  title:'One voice request, several separate reminders',
  description:'Say several tasks clearly, review what Speak interpreted, and verify that each reminder is present and scheduled before relying on it.',
  section:{title:'If two reminders share a time',paragraphs:['Say the time with each action even if it repeats: “Call Riya at 6 pm and send the form at 6 pm.” In the review, make sure they stay as two tasks if you need to complete them separately.']}
 },
 'reminders/lock-screen-alerts':{
  title:'Why your Android reminder didn’t show on the lock screen',
  description:'Separate a missed alarm from a hidden lock-screen notification or a silent spoken announcement, then test the fix on Android.',
  section:{title:'Change one setting per test',paragraphs:['If you change alarm access, lock-screen visibility and audio all at once, you will not know what fixed it. Make one change, schedule a fresh test, and note the popup and sound separately.']}
 },
 'planner/plan-around-an-appointment':{
  title:'Plan the prep and travel without moving the appointment',
  description:'Use Android Planner to separate an appointment from its prep tasks and travel alerts, then adjust only what needs to change.',
  section:{title:'Use task titles that tell you what to do',paragraphs:['“Leave for the clinic” is easier to act on at 9:45 than another entry called “Clinic appointment.” Keep the location and arrival time on the appointment, not on every preparation task.']}
 },
 'events/yearly-birthday-reminders':{
  title:'Set a birthday reminder that repeats next year',
  description:'Set a yearly birthday event, confirm the next occurrence, and keep this year’s gifts and reservations as separate one-time tasks.',
  section:{title:'Check the date again after editing',paragraphs:['If you change an event’s date or repeat setting, reopen it and verify the new next occurrence. When you only need an earlier heads-up for this year, make that a dated task rather than changing the original birthday.']}
 },
 'family/delivery-status':{
  title:'Did your Family reminder actually reach the other phone?',
  description:'Check the recipient’s copy of a PingMee reminder after sending, rescheduling or cancelling, and tell delivery apart from alarm playback.',
  section:{title:'Agree on one final version',paragraphs:['If a pickup changes from 5 pm to 6 pm, confirm the time, not just the title. The title can match while an offline phone still shows the earlier time. For urgent changes, tell the person directly instead of waiting for sync.']}
 },
 'offline/test-offline-reminders':{
  title:'Run a two-minute offline reminder test on Android',
  description:'Test one personal Android reminder online and another offline on the same phone, then check whether the alert worked as expected.',
  section:{title:'Keep the tests comparable',paragraphs:['Use the same device, app alert mode, screen lock state and sound settings for both runs. If you change modes between the tests, repeat them with matching settings before blaming the connection.']}
 },
};

// Use a different starting point for each reader’s task, not one sales template.
const openings:Record<string,string>={
 faq:'Can it remind you offline? Does your family see the rest of your list? Start here for short answers about using PingMee on Android.',
 features:'Think about the reminder you need right now. Is it something you want to say before you forget, a date that comes around every year, or a task someone else agreed to do? Start there.',
 'how-it-works':'Start with a small task, like calling someone tomorrow. Follow it from spoken words to a reminder you can check, then see how the steps change when you’re planning for someone else. The examples don’t create real alerts.',
 guide:'Before trusting an important reminder, set a harmless one for two minutes from now. You’ll see what saving looks like and what your Android phone actually does when the screen is locked.',
 family:'You’re picking up the groceries, but someone else is collecting the kids. Use a personal reminder for your errand and send the pickup to the person who agreed to do it. Your own list stays separate.',
 offline:'If you’re heading somewhere with poor reception, check which reminders are already scheduled on your phone. That’s different from creating a voice reminder online or expecting a new assignment to arrive.',
 speak:'You remember to call the dentist just as you’re heading out the door. Say what you need and when, then glance at the result before saving. Type it instead if speaking isn’t convenient.',
 reminders:'You saved a task and expect your phone to ring at 8. Is an alert actually scheduled? Check that first, then decide whether you need a notification, spoken audio, or both.',
 planner:'Your Friday appointment is at 10:30, but you still need to pack the papers and leave on time. Give the lead-up its own tasks and keep the appointment where it belongs.',
 events:'The birthday stays on the same date even when this year’s party moves. Keep the occasion in Events and the jobs that go with it, like ordering a cake, in Tasks.',
 help:'Start with what you saw: nothing on the lock screen, a notification with no sound, a sign-in error, or a reminder missing on another phone. The right fix depends on what failed.',
 privacy:'You can use PingMee to remember things without sharing every item with your family. This policy explains what stays on your phone, what an online feature needs, and how to ask us about your data.',
 terms:'These terms explain your responsibilities when using PingMee and what your Android phone needs for alerts. For anything you cannot afford to miss, keep a separate reminder or backup.',
 'delete-account':'You don’t need to reinstall PingMee to request deletion. Use the email below, write from the address tied to your account, and keep your password and verification codes to yourself.',
 contact:'You don’t need to write a long report. Tell us what you expected to happen, what actually happened, and which phone and app version you used.',
 about:'PingMee is for the thoughts that show up at the wrong time: a call you need to make after work, the form you have to pack tonight, or an errand you agreed to share.',
 plans:'If you only need to remember your own day, start with the core features. If your household has regular handoffs to coordinate, see what we’re considering for Plus. It isn’t on sale.',
 developer:'Need to identify the app, reach the developer, or ask about your account? This page lists the Android package ID and the right links so you can go straight to what you need.',
 'speak/multiple-voice-reminders':'You have two things in mind, not one: call Riya tomorrow and pay the bill on Friday. Give each its own time, then make sure Speak leaves you with two separate reminders.',
 'reminders/lock-screen-alerts':'Your reminder is in Tasks, but the screen stayed dark. Start by checking whether the alert was scheduled. Then test what the phone shows and what it plays as two separate things.',
 'planner/plan-around-an-appointment':'The appointment moves to noon. Should packing the papers move too? Not necessarily. Keeping those tasks separate makes it easier to change only what needs changing.',
 'events/yearly-birthday-reminders':'You want to remember the birthday again next year, not order the same cake again. Set the date as a repeating event and the cake order as a one-time task.',
 'family/delivery-status':'You moved a pickup from 5 to 6. The title didn’t change, but the time did. Check the time on the other phone before assuming the edit reached the person doing the pickup.',
 'offline/test-offline-reminders':'Before leaving home, set two harmless reminders on the same phone. Try one connected and one offline. Keep the other settings the same so you can see what the connection really changes.',
};

export function applyEditorial(page:Page):Page{
 const edit=copy[page.slug];
 if(!edit||!openings[page.slug]) throw new Error('Missing page-specific SEO copy for '+page.slug);
 const {section,...fields}=edit;
 return {...page,...fields,intro:openings[page.slug],sections:[...(page.sections??[]),section]};
}
