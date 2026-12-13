import type {Page} from '../schema';

export const capabilities: Page[] = [
 {
  slug:'speak',eyebrow:'Speak · Feature',title:'Turn what you say into a reminder.',
  description:'Use Speak to capture a reminder on Android, review the time and save it. See when to type instead.',
  intro:'Say the task and when you want to be reminded. Check how PingMee interpreted it before you save.',
  example:{label:'Try this',headline:'“Call the dentist tomorrow at 9 am.”',detail:'Review that the task says “Call the dentist” and the alert is for tomorrow at 9 am, not today.'},
  sections:[
   {title:'Use Speak when your hands are busy',steps:['Open Speak and allow microphone access if Android asks. Wait until it is listening.','Say the action and the date or time. Give the missing detail if the app asks for it.','Review the result, especially AM vs PM, then save. Check that an alert is scheduled if you need one.']},
   {title:'Use text when voice isn’t an option',paragraphs:['Online voice assistance needs a connection. If you’re offline, in a noisy place or don’t want to grant microphone access, open Add task and type the reminder instead.']},
   {title:'Voice input is not the alarm voice',paragraphs:['Speak listens while you use the feature. A spoken announcement, when available on the phone, is a separate alert. The web walkthrough neither records sound nor schedules a real alarm.'],links:[['How alerts work','/reminders/'],['How voice data is handled','/privacy/']]}
  ],actions:[['Try the sample Speak flow','/how-it-works/'],['Set your first reminder','/guide/']]
 },
 {
  slug:'reminders',eyebrow:'Tasks & reminders · Feature',title:'Know what will alert, not just what saved.',
  description:'See the difference between saving a task, scheduling an Android alert and syncing a Family reminder.',
  intro:'A task can be saved even if Android blocks its alert. Check whether the reminder is scheduled before relying on it.',
  example:{label:'A useful first test',headline:'Set a reminder two minutes from now.',detail:'Confirm the alert is scheduled, lock your screen and wait. Try again offline to see what your own phone allows.'},
  sections:[
   {title:'Save a task and check its alert',steps:['Create a task with Speak or Add task.','Check the date and time on the review screen.','Save, then check that the alert is scheduled. If Android asks for access, follow the prompt and retest.']},
   {title:'A notification and a spoken alert are different',paragraphs:['A notification shows the reminder on your phone. A spoken alert, when available, reads it aloud. Lock-screen presentation and alert playback depend on your Android settings and the options available on your device.']},
   {title:'What can work without internet',paragraphs:['An alert already scheduled on a powered-on phone can work without internet. A new Family reminder, or an edit sent from another phone, still needs a connection to arrive.'],links:[['Offline checklist','/offline/'],['Family delivery','/family/']]}
  ],actions:[['Try a sample reminder','/how-it-works/#manual'],['Troubleshoot an alert','/help/']]
 },
 {
  slug:'planner',eyebrow:'Planner · Feature',title:'See Friday before it happens.',
  description:'Use Planner to look ahead at Android reminders and prepare for the day without moving the original appointment.',
  intro:'Open a day to see the reminders scheduled for it. Add prep tasks separately so the appointment itself stays at the right time.',
  example:{label:'Plan around one appointment',headline:'Appointment at 10:30 am Friday.',detail:'Add “Pack the documents” for Thursday evening and “Leave home” for Friday at 9:45 am. The appointment still stays at 10:30.'},
  sections:[
   {title:'Look ahead, then open the item you need',steps:['Open Planner and select the day you want to check.','Open an item to review what it’s for and when it’s due.','If plans change, open the relevant reminder and check the updated time. Review any separate prep reminders too.']},
   {title:'Choose the right place to add something',paragraphs:['Use a task for something you need to do, Planner to see what’s coming up, and Events for dated occasions such as birthdays or anniversaries.'],links:[['Tasks and alerts','/reminders/'],['Birthdays and other events','/events/']]},
   {title:'When a task isn’t where you expected it',paragraphs:['Check the date and time on the original phone first. If you are looking on a different phone, check the account and whether the item has synced before clearing data on the first phone.'],links:[['Troubleshoot sync','/help/']]}
  ],actions:[['See Planner in action','/how-it-works/#planner'],['Read the setup guide','/guide/']]
 },
 {
  slug:'events',eyebrow:'Events · Feature',title:'Keep important dates separate from errands.',
  description:'Use PingMee Events for birthdays, anniversaries and other occasions, and review when you want to be reminded.',
  intro:'Use Events for occasions tied to a date. Keep the preparation in Tasks so you can change it without changing the event.',
  example:{label:'One date, two different needs',headline:'Taylor’s birthday is on 14 March.',detail:'Keep the birthday in Events. Add “Order the cake” as a separate task a few days earlier.'},
  sections:[
   {title:'Choose the occasion, then check the date',steps:['Open Events and add an occasion.','Choose the type, such as Birthday or Anniversary, and enter the name and date.','Check the reminder time and repeat setting before saving. For an annual occasion, make sure the next occurrence is what you expect.']},
   {title:'A birthday is not an anniversary',paragraphs:['Keep the category specific so it remains easy to recognise later. For a one-time outing or ceremony, check that you haven’t turned on yearly repetition by mistake.']},
   {title:'Keep prep out of the event title',paragraphs:['“Order the cake” and “Pick up the gift” can have their own deadlines. Put those in Tasks and review their dates in Planner.'],links:[['See how Planner works','/planner/'],['Check reminder alerts','/reminders/']]}
  ],actions:[['See Events in action','/how-it-works/#events'],['See all features','/features/']]
 }
];
