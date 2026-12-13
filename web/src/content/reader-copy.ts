import type {Link,Page,Section} from './schema';

type ReaderCopy = {
 title:string; intro:string;
 example?:NonNullable<Page['example']>;
 sections?:Record<string,Section>;
 quick?:readonly [label:string,link:Link][];
};

export const readerCopy:Record<string,ReaderCopy>={
 features:{
  title:'What are you trying not to forget?',
  intro:'Pick the thing on your mind. Something to do today belongs in Tasks. A date you want to keep belongs in Events. If someone else agreed to do it, share that one reminder.',
  sections:{'Find the right feature for the job':{title:'Do you need a list or an alert?',paragraphs:['“Sort the photos” can wait on a list. “Put the bins out by eight” needs a time. Start with that difference rather than setting an alarm for everything.'],links:[['See how tasks and alerts differ','/reminders/']]}},
 },
 'how-it-works':{
  title:'What happens after you say “Remind me”?',
  intro:'Start with the call to Alex. Then try the example that looks more like your day: typing a task, getting ready for an appointment, sharing a reminder or keeping a birthday on the calendar. These examples never set a real alert.',
 },
 guide:{
  title:'Set a reminder you won’t mind missing.',
  intro:'Your first test doesn’t have to be for something important. Set one called “Test reminder” for two minutes from now. Then lock your phone and see what it actually shows and plays.',
  sections:{'Before relying on an important reminder, run a quick test':{title:'One test, two things to watch for',steps:['Save “Test reminder” for two minutes from now and check that an alert is scheduled.','If PingMee flags a missing Android permission, read what that permission changes before enabling it.','Lock your phone, but leave it powered on. When the time comes, check whether you see a notification and whether you hear the expected sound.','If one is missing, change one setting and schedule a fresh test.'],links:[['If the lock screen stayed blank','/reminders/lock-screen-alerts/'],['If you want to test without internet','/offline/test-offline-reminders/']]}},
 },
 speak:{
  title:'Say it before the thought slips away.',
  intro:'The kettle’s boiling and you remember the plumber. Say “Call the plumber Friday at 9 in the morning.” Look at the name and time PingMee picked up before you save. If you can’t speak where you are, type the same reminder.',
  example:{label:'What you say vs. what you keep',headline:'Call the plumber · Friday, 9:00 AM',detail:'“Friday morning” may leave a time to clarify. If 9 is what you mean, put 9 in the request and check that it says AM.'},
  sections:{'Say a time you can verify on screen':{title:'If it heard the wrong thing',paragraphs:['Correct the name or the time before saving. If the reminder already exists, edit that item instead of making a second copy.'],links:[['Try two reminders in one request','/speak/multiple-voice-reminders/']]}},
 },
 reminders:{
  title:'Does it need doing, or does it need an alarm?',
  intro:'“Sort the photos” can sit on your list until you have time. “Put the bins out by eight” is different. Give that one a time and check that your phone is set to alert you.',
  example:{label:'Two jobs, two kinds of reminder',headline:'Sort the photos sometime. Put the bins out at 8.',detail:'An untimed task gives you something to come back to. A scheduled alert is for something your phone should bring to your attention.'},
  sections:{'What do you need at the due time?':{title:'Your task is there. Is an alert scheduled?',paragraphs:['Open the task and check its alert status. If it isn’t scheduled, look for a missing permission or a reminder without a time. Don’t wait until the real deadline to find out.'],links:[['If notifications or sound are missing','/reminders/lock-screen-alerts/']]}},
 },
 planner:{
  title:'The meeting is at ten. When will you get ready?',
  intro:'By the time the client call starts, you want the numbers in front of you. Put a reminder to review them at 9:45 and keep the meeting at 10. Now you can move the prep without moving the meeting.',
  example:{label:'A morning in Planner',headline:'9:45 AM · Review the numbers. 10:00 AM · Client call.',detail:'If you need more time to prepare, bring the first reminder forward. The call can stay where it is.'},
  sections:{'Review a busy day without moving everything':{title:'If two things land at the same time',paragraphs:['Open the day in Planner. Keep the fixed appointment where it is and move the task you can do earlier. Review related prep reminders separately if the appointment itself moves.'],links:[['Walk through a day when an appointment moves','/planner/plan-around-an-appointment/']]}},
 },
 events:{
  title:'Their birthday stays put. This year’s plans don’t.',
  intro:'If the birthday is on the 16th and the party moves to Saturday, you shouldn’t have to change both. Keep the date in Events and set separate tasks for the cake, gift or reservation.',
  example:{label:'What should repeat?',headline:'The birthday, not the cake order.',detail:'Check that the birthday repeats yearly. Keep this year’s preparation as its own reminder.'},
  sections:{'Choose what should come back next year':{title:'A date to keep, a job to finish',paragraphs:['Use a repeating event for an occasion you want to remember next year. Keep this year’s booking as a one-off. If the booking moves, change only the booking or its reminder.'],links:[['Set up a yearly birthday reminder','/events/yearly-birthday-reminders/']]}},
 },
 family:{
  title:'A little help when you can’t be there.',
  intro:'You’re still at work at eight, but Dad asked you to remind him about his evening medicine. Send the reminder for the time you agreed on. Once it syncs, Dad can see it on his phone. The rest of your list stays private.',
  example:{label:'What Dad receives',headline:'Evening medicine · 8:00 PM',detail:'Send only what Dad needs. Leave private details out of the title, especially if his notifications can appear on the lock screen.'},
  sections:{'Send an assignment':{title:'Make an important day easier on everyone',paragraphs:['On graduation day, your sister has offered to pick up your grandparents. Send her “Pick up Mum and Dad at 3:30.” Keep the reminders for your own jobs on your list. Now she has the one thing she agreed to do, at the time she needs it.']},'Personal task or Family assignment?':{title:'If the time changes, check their copy too',paragraphs:['Ask the person to check the new time on their phone. If they’re offline, they may still see the previous time until they reconnect. For something that can’t wait, call or message them directly.'],links:[['Check a shared reminder after changing it','/family/delivery-status/']]}},
 },
 offline:{
  title:'No signal? Here’s what your phone can still do.',
  intro:'You set a reminder to pack up at 9:30 before heading to the cabin. If the alert is already scheduled on this phone and Android allows it, losing Wi-Fi doesn’t stop it. New Family reminders still need a connection to arrive.',
  example:{label:'Before you leave',headline:'Pack up the cabin · 9:30 AM',detail:'Check that the alert is scheduled on the phone you’ll take. A different phone won’t gain a copy while it’s offline.'},
  sections:{'Think about where the task needs to exist':{title:'Already on this phone, or still on its way?',paragraphs:['An already scheduled reminder uses your phone’s alert settings. Sign-in, online voice and a new Family update need internet. If you’re changing phones, reconnect and check the new one before clearing the old one.'],links:[['Compare the same phone online and offline','/offline/test-offline-reminders/']]}},
 },
 'speak/multiple-voice-reminders':{
  title:'Two things on your mind? Give each its own time.',
  intro:'Try “Call Jordan tomorrow at six, and pay the bill Friday at nine.” Before you save, check that there are two reminders and that each one kept the right day, time and AM or PM.',
 },
 'reminders/lock-screen-alerts':{
  title:'The screen stayed dark. Find out why.',
  intro:'First check whether an alert was scheduled. Then try a fresh reminder with your phone locked. What you see and what you hear can point to different settings.',
  quick:[['No alert was scheduled',['Check the saved task','/reminders/']],['Audio played but nothing showed',['Review your setup','/guide/']]],
 },
 'planner/plan-around-an-appointment':{
  title:'Your appointment moved. What else needs to move?',
  intro:'If the clinic pushes your appointment to noon, leaving home at 9:45 probably no longer makes sense. Packing your papers the night before still might. Change the entries that depend on the new time, not the whole plan.',
 },
 'events/yearly-birthday-reminders':{
  title:'Remember the birthday next year, too.',
  intro:'Add the birthday once and check that it repeats yearly. Put “order the cake” in a separate task, so it doesn’t quietly come back next year with the date.',
 },
 'family/delivery-status':{
  title:'“Did it show up on your phone?”',
  intro:'That’s the useful question after a Family handoff. Check the recipient’s copy after sending, changing or cancelling a reminder. Delivery shows it reached their phone, not that they read it or heard the alert.',
 },
 'offline/test-offline-reminders':{
  title:'Try one alert online and one with no signal.',
  intro:'Use the same phone and keep its notification settings the same. Let one test reminder ring while connected. Then schedule a fresh local reminder, go offline, and see whether the second one still appears.',
 },
 help:{
  title:'Something didn’t go as expected?',
  intro:'Pick what happened. A reminder that stayed silent, a failed sign-in and a Family task missing on another phone need different checks. You don’t have to start over.',
  quick:[['The phone didn’t alert',['Check the lock-screen alert','/reminders/lock-screen-alerts/']],['Someone didn’t get my reminder',['Check Family delivery','/family/delivery-status/']],['I can’t access my account',['Get help with your account','/contact/']]],
 },
 faq:{
  title:'Before you set your first reminder',
  intro:'Can it alert without internet? Does your family see your other tasks? These are the things worth knowing before you make PingMee part of your day.',
 },
 contact:{
  title:'Tell us what happened. A few details will do.',
  intro:'Start with what you expected and what the phone did instead. A short example is enough. Leave out passwords, codes and anything you don’t want us to see.',
  sections:{'Give us the smallest useful report':{title:'What to include in your message',bullets:['Alerts: the expected time, whether the phone was locked, and whether you got a notification, sound, or neither.','Family: whether both phones were online and whether the other person saw the new time. Keep the invite code private.','If you know them, include your app version and Android version. You don’t need to share the text of a private reminder.'],links:[['See if there’s a quick fix first','/help/']]}},
 },
 privacy:{
  title:'Privacy Policy',
  intro:'Know what stays on your device, what online features need, and what another person receives when you share a reminder. The policy also explains how to ask about your data or request deletion.',
 },
 terms:{
  title:'Terms of Service',
  intro:'What you agree to when you use PingMee, what affects whether an alert arrives, and how to stop using the app or close your account.',
 },
 'delete-account':{
  title:'Delete your PingMee account and cloud data',
  intro:'You can start here even if you uninstalled the app. Send the request from your PingMee account email if you can. If you can’t access that inbox, contact support for the next step instead.',
 },
 about:{
  title:'Why PingMee starts with one small reminder',
  intro:'You shouldn’t need a whole new routine to remember one call. PingMee starts with one thing you need to do and a time that makes sense. Use a voice reminder when typing is awkward, or type it if that’s easier.',
 },
 developer:{
  title:'Who makes PingMee, and where to get help',
  intro:'PingMee is developed by Kishore Rawat. This page is for identifying the Android app, reaching the developer, or finding the right contact when something isn’t working.',
 },
};

export function writeForReader(page:Page):Page {
 const c=readerCopy[page.slug];if(!c)return page;
 return {...page,title:c.title,intro:c.intro,example:c.example??page.example,sections:page.sections?.map(s=>c.sections?.[s.title]??s)};
}
