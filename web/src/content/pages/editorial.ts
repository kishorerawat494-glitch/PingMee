import type {Page,Section} from '../schema';
import {site} from '../site';
type Copy={title:string; section?:Section; intro?:string};

const copy:Record<string,Copy>={
 faq:{title:'PingMee frequently asked questions',
 section:{title:'What if I’m trying to fix a problem?',paragraphs:['If you already set a reminder and something didn’t happen as expected, start with the troubleshooting guide. It covers alerts that are silent, missing on a locked screen, or not reaching Family.'],links:[['Troubleshoot PingMee','/help/']]}},

 features:{
  title:'Reminders that fit how you plan your day',
  section:{title:'Find the right feature for the job',paragraphs:[
   'Start with Reminders if the phone needs to notify you at a specific time. Keep a task untimed if you only need to remember it the next time you look at your list.',
   'If you’d rather see what tapping through the app looks like, open How it works. The feature pages above answer what each part of PingMee is for.'
  ],links:[['Follow one reminder through the app','/how-it-works/']]}
 },
 'how-it-works':{title:'How PingMee reminders work'},
 guide:{
  title:'Set and test your first Android reminder',
  section:{title:'Before relying on an important reminder, run a quick test',steps:[
   'Create a personal reminder for two minutes from now. Give it a distinct name so you can tell it apart from an older test.',
   'Confirm the date, time and scheduled status. If the app says a required permission is missing, follow the settings prompt before expecting an alert.',
   'Lock the phone without turning it off. When the test is due, check separately whether you see the notification and hear the expected sound.',
   'If either is missing, use the alert guide to isolate the issue. Repeat with a new reminder after changing the setting.'
  ],links:[['Troubleshoot lock-screen alerts','/reminders/lock-screen-alerts/'],['Test an already scheduled alert offline','/offline/test-offline-reminders/']]}
 },
 family:{
  title:'Share a reminder, not your whole task list',
  section:{title:'Personal task or Family assignment?',paragraphs:[
   'If you’re picking up the groceries, keep it personal. If you’re handing the pickup off, share just the action, time and details the other person needs.',
   'If the pickup time changes, use the delivery guide to check the updated time on the other phone.'
  ],links:[['Check delivery, edits and cancellations','/family/delivery-status/']]}
 },
 offline:{
  title:'What works offline in PingMee?',
  section:{title:'Think about where the task needs to exist',paragraphs:[
   'A reminder you typed and scheduled on this phone can be checked here. Turning off the internet does not make it appear on a second phone.',
   'If you are switching devices, reconnect and check the actual task on the new phone before clearing or resetting the old one. Do not assume every kind of item is backed up.'
  ],links:[['Compare a connected and offline alert','/offline/test-offline-reminders/']]}
 },
 speak:{
  title:'Say the reminder. Check the time. Save it.',
  section:{title:'Say a time you can verify on screen',paragraphs:[
   '“Remind me Friday morning” leaves a time to clarify. “Call the plumber Friday at 9 am” gives you a title and a time you can check against what you meant.',
   'If you say a name, an unusual place or a relative date, review the written result. Correct the existing reminder if it already saved; do not create an identical second one.'
  ],links:[['Set several reminders in one request','/speak/multiple-voice-reminders/']]}
 },
 reminders:{
  title:'Saved isn’t scheduled: check your Android alert',
  section:{title:'What do you need at the due time?',paragraphs:[
   'Leave “Sort the photos” without a time if there’s no deadline. For “Put the bins out by 8 pm,” schedule the alert and check its status.',
   'If the task is time-sensitive, test the same alert mode with a harmless task first. The lock-screen guide separates missing notifications from missing audio.'
  ],links:[['Fix a missing popup or spoken alert','/reminders/lock-screen-alerts/']]}
 },
 planner:{
  title:'Plan your day around the reminders you already have',
  section:{title:'Review a busy day without moving everything',paragraphs:[
   'Scan the day before adding something new. If two items are due at once, decide which one has a fixed time and which you can do earlier.',
   'If you’re planning around an appointment, give the preparation and travel their own times. The guide below takes one appointment through a change of plans.'
  ],links:[['Walk through an appointment and two prep tasks','/planner/plan-around-an-appointment/']]}
 },
 events:{
  title:'Keep birthdays on the calendar and prep in Tasks',
  section:{title:'Choose what should come back next year',paragraphs:[
   'A birthday or anniversary is a good candidate to repeat. A dinner booking is tied to this year’s date and time; keep it as a one-off.',
   'If it’s the reminder rather than the occasion that needs to move, edit the reminder or add a separate preparation task. Keep the event tied to the date it marks.'
  ],links:[['Set up a yearly birthday reminder','/events/yearly-birthday-reminders/']]}
 },
 help:{
  title:'Fix PingMee alerts, sign-in and Family sync',
  section:{title:'The alert appeared, but it didn’t speak',paragraphs:[
   'If the notification arrived, start by checking the reminder’s alert mode and sound settings rather than assuming the task did not sync. If there was no visual notification either, check whether the reminder was scheduled and whether Android allows notifications.',
   'When asking for help, tell us which outcome happened: no notification, notification without sound, or sound without the expected popup. Mention whether the screen was locked.'
  ],links:[['Compare lock-screen and sound symptoms','/reminders/lock-screen-alerts/'],['Contact support without sharing private reminder details','/contact/']]}
 },
 privacy:{
  title:'Privacy Policy',
  section:{title:'Choose what you share',paragraphs:[
   'You can type a task instead of using online voice assistance. If a reminder contains private details, add only what the person receiving it needs to act. Sharing a particular reminder is not the same as publishing your personal task list.',
   'If you have a question about a particular item, tell support whether it came from a local reminder, a cloud feature or Family sharing. Do not send passwords, verification codes or unredacted private reminders.'
  ],links:[['Ask a privacy question','/contact/']]}
 },
 terms:{
  title:'Terms of Service',
  section:{title:'Check delivery before relying on a shared reminder',paragraphs:[
   'If another person needs to act on a reminder, confirm that it reached them. A saved task on the sender’s device does not mean the recipient has seen it.',
   'Keep an independent way to track anything that cannot be missed. The website walkthrough uses sample data and does not create real alarms.'
  ]}
 },
 'delete-account':{
  title:'Delete your PingMee account and cloud data',
  section:{title:'If you can’t access the account email',paragraphs:[
   'Contact support and tell us that you no longer have access to the address tied to your PingMee account. Ask how to verify ownership before sending identifying information.',
   'Do not email a password or sign-in code. If you only want to clear data on this phone, use the device instructions above rather than requesting deletion of the cloud account.'
  ],links:[['Get account-deletion help','/contact/']]}
 },
 contact:{
  title:'Contact PingMee support',
  section:{title:'Give us the smallest useful report',paragraphs:[
   'For an alert issue, include the expected time, whether the phone was powered on and locked, and whether you got a popup, sound or neither. Use a harmless test task if your reminder is private.',
   'For a Family sync issue, mention whether both phones were online and whether the recipient could see the latest time. Do not send your Family invite code.'
  ],links:[['Find an alert fix before emailing','/help/']]}
 },
 about:{
  title:'Meet PingMee, your personal reminder for Android'
 },
 plans:{
  title:'PingMee Free and planned Plus features',
  section:{title:'When would Plus make a difference?',paragraphs:[
   'If you mostly manage your own alerts or occasionally send one Family reminder, start with the core plan. Plus is being designed for households that have several people coordinating regular pickups, appointments or errands.',
   'The proposal is a shared weekly view and recurring Family assignments. Plus is not on sale, and no price, release date or usage limit has been announced.'
  ]}
 },
 developer:{
  title:'PingMee developer and Android app details',
  section:{title:'Check the app or report an issue',paragraphs:[
   'Use the Android application ID '+site.androidAppId+' when you need to refer to the exact app. For troubleshooting, include your app version and Android version so the report points to the right build.'
  ],links:[['Send a support request','/contact/']]}
 },
 'speak/multiple-voice-reminders':{
  title:'One voice request, several separate reminders',
  section:{title:'If two reminders share a time',paragraphs:['Say the time with each action even if it repeats: “Call Jordan at 6 pm and send the form at 6 pm.” In the review, make sure they stay as two tasks if you need to complete them separately.']}
 },
 'reminders/lock-screen-alerts':{
  title:'Why your Android reminder didn’t show on the lock screen',
  section:{title:'Change one setting per test',paragraphs:['If you change alarm access, lock-screen visibility and audio all at once, you will not know what fixed it. Make one change, schedule a fresh test, and note the popup and sound separately.']}
 },
 'planner/plan-around-an-appointment':{
  title:'Plan the prep and travel without moving the appointment',
  section:{title:'Use task titles that tell you what to do',paragraphs:['“Leave for the clinic” is easier to act on at 9:45 than another entry called “Clinic appointment.” Keep the location and arrival time on the appointment, not on every preparation task.']}
 },
 'events/yearly-birthday-reminders':{
  title:'Set a birthday reminder that repeats next year'
 },
 'family/delivery-status':{
  title:'Did your Family reminder actually reach the other phone?'
 },
 'offline/test-offline-reminders':{
  title:'Run a two-minute offline reminder test on Android'
 },
};

// Use a different starting point for each reader’s task, not one sales template.
const openings:Record<string,string>={
 faq:'Can it remind you offline? Does your family see the rest of your list? Start here for short answers about using PingMee on Android.',
 features:'Think about the reminder you need right now. Is it something you want to say before you forget, a date that comes around every year, or a task someone else agreed to do? Start there.',
 'how-it-works':'Start with a small task, like calling someone tomorrow. Follow it from spoken words to a reminder you can check, then see how the steps change when you’re planning for someone else. The examples don’t create real alerts.',
 guide:'First time using PingMee? This check takes you from creating a task to finding out what appears on your locked screen.',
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
 'speak/multiple-voice-reminders':'You have two things in mind, not one: call Jordan tomorrow and pay the bill on Friday. Give each its own time, then make sure Speak leaves you with two separate reminders.',
 'reminders/lock-screen-alerts':'Your reminder is in Tasks, but the screen stayed dark. Start by checking whether the alert was scheduled. Then test what the phone shows and what it plays as two separate things.',
 'planner/plan-around-an-appointment':'The appointment moves to noon. Should packing the papers move too? Not necessarily. Keeping those tasks separate makes it easier to change only what needs changing.',
 'events/yearly-birthday-reminders':'You want to remember the birthday again next year, not order the same cake again. Set the date as a repeating event and the cake order as a one-time task.',
 'family/delivery-status':'A delivery status answers whether a reminder reached the other phone. It does not tell you whether the person read it or the alert sounded.',
 'offline/test-offline-reminders':'Before leaving home, set two harmless reminders on the same phone. Try one connected and one offline. Keep the other settings the same so you can see what the connection really changes.',
};

// Keep the overview concise and send procedures to the page that owns them.
const sectionSelection: Record<string, readonly number[]> = {
 features:[], 'how-it-works':[], guide:[], family:[0,1], offline:[0,1],
 'events/yearly-birthday-reminders':[0,1,2],
};
const useEditorialSection = new Set([
 'faq','features','guide','family','offline','speak','reminders','planner','events',
 'help','privacy','terms','delete-account','contact','plans','developer',
 'speak/multiple-voice-reminders','reminders/lock-screen-alerts','planner/plan-around-an-appointment'
]);

export function applyEditorial(page:Page):Page{
 const edit=copy[page.slug];
 if(!edit||!openings[page.slug]) throw new Error('Missing page-specific opening for '+page.slug);
 const existing=page.sections??[];
 const selection=sectionSelection[page.slug];
 const remaining=selection?selection.map(i=>existing[i]):[...existing];
 if(useEditorialSection.has(page.slug)) {
  if(!edit.section) throw new Error('Missing editorial section for '+page.slug);
  remaining.push(edit.section);
 }
 return {...page,title:edit.title,intro:openings[page.slug],sections:remaining};
}
