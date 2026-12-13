import {featureGuides} from '../feature-paths';
import type {Page} from '../schema';

const guides: Omit<Page,'slug'|'title'|'description'>[] = [
 {
  eyebrow:'Speak guide',
  intro:'If your version of Speak returns several tasks from one request, review them one by one. One correctly understood task does not mean the rest have been saved or scheduled.',
  example:{label:'Try a clear instruction',headline:'“Call Jordan tomorrow at 9 am, and pay the electricity bill Friday at 6 pm.”',detail:'Look for two separate tasks. Each should have the right action, date and time.'},
  sections:[
   {title:'Give each action its own time',steps:['State the first action and when you want its reminder.','State the second action with its own day and time. Avoid making the app guess which time belongs to which action.','Review the resulting tasks. Resolve any missing time or incorrect name before saving.']},
   {title:'If part of the request is missing',paragraphs:['Open Tasks and check what was actually saved. Create only the missing task rather than repeating the whole request. If the app merged the actions or your version accepts one at a time, use a separate voice request or Add task.']},
   {title:'Check the alert separately',paragraphs:['Review the scheduled status of each reminder you need. A task can be present in Tasks even if Android access is blocking its alert.'],links:[['Understand saved versus scheduled','/reminders/']]}
  ],actions:[['Back to Speak','/speak/']]
 },
 {
  eyebrow:'Reminders guide',
  intro:'If your task is in the list but did not appear on the lock screen, check scheduling, notification visibility and sound separately. This helps narrow down the problem without changing unrelated settings.',
  sections:[
   {title:'If neither a popup nor sound appeared',steps:['Open the task and check its due date and time.','Confirm it was scheduled rather than only saved. If PingMee shows that alarm access is missing, open the settings it points to.','Create a new two-minute reminder. Test once with the screen on, then again with it locked.']},
   {title:'If you heard it but saw no popup',paragraphs:['Check whether Android allows PingMee notifications on the lock screen and whether notification content is hidden. A notification on the lock screen is not the same as the optional full-screen alert. Menu names and options can vary by phone.']},
   {title:'If the notification arrived silently',paragraphs:['Check the reminder’s alert mode, sound volume and whether the phone was silenced. If you expected spoken words rather than a tone, check that announcements are enabled and that the phone can play its configured voice.']},
   {title:'When you need an alert you can rely on',paragraphs:['Confirm the result using a fresh test at the intended time. Do not treat an alert that did not fire as scheduled just because the task saved. A powered-off phone cannot display the alert.']}
  ],actions:[['Back to Reminders','/reminders/'],['Test without internet','/offline/test-offline-reminders/']]
 },
 {
  eyebrow:'Planner guide',
  intro:'Keep the appointment as one entry, then add only the things you need to do before or after it. If the appointment moves, edit the original and review the dependent tasks.',
  example:{label:'A Friday appointment',headline:'Appointment Friday at 10:30 am',detail:'Thursday 8:00 pm: pack the papers. Friday 9:45 am: leave home. These are separate reminders, not three copies of the appointment.'},
  sections:[
   {title:'Start with the date that cannot move',steps:['Open Friday in Planner and check if the appointment is already listed. Add it only if it is missing.','Add prep to the day you actually need to do it. A Thursday task belongs on Thursday even if it supports Friday.','Give travel time its own task if you want an alert before you leave.']},
   {title:'When plans change',paragraphs:['If the appointment moves to noon, edit the appointment once. Then review the leave-home reminder: you might move it later but leave the Thursday preparation in place. Check the new times before relying on the alerts.']},
   {title:'Which item belongs where?',paragraphs:['Use Planner to review your days, Tasks for individual actions, and Events for occasions such as birthdays. You do not need to recreate an existing reminder merely to find it on another day.']}
  ],actions:[['Back to Planner','/planner/'],['See Planner in action','/how-it-works/#planner']]
 },
 {
  eyebrow:'Events guide',
  intro:'The birthday is a date you want to keep each year. Ordering a cake or booking dinner is a task you may only need once. Keeping them separate prevents this year’s errands from repeating.',
  example:{label:'A 14 March birthday',headline:'Birthday on 14 March; order the cake on 11 March',detail:'Add the birthday as an Event. Make the cake order a separate one-time task.'},
  sections:[
   {title:'Save the birthday and check the next date',steps:['In Events, choose Birthday and enter the person’s name and date.','Check the yearly repeat setting and the time of the reminder.','Review the next occurrence it shows. If the date already passed, check the next year rather than creating another event.']},
   {title:'Keep one-time party plans separate',paragraphs:['Use Tasks for buying a card, ordering the cake or picking up a gift. If you move the party from Saturday to Sunday, edit those tasks instead of changing the birthday itself.']},
   {title:'Use the right event type',paragraphs:['Choose Anniversary for an anniversary rather than putting it under Birthday. For a one-off gathering, check that yearly repeat is not enabled. If a date or future occurrence looks wrong, correct the existing entry.']}
  ],actions:[['Back to Events','/events/'],['See how Planner handles prep','/planner/plan-around-an-appointment/']]
 },
 {
  eyebrow:'Family guide',
  intro:'A reminder can be saved on your phone before it reaches the recipient. For an important assignment, check the recipient and time on the other phone. Delivery is not proof that the recipient has seen the reminder or that its alarm will fire.',
  sections:[
   {title:'Check a new assignment on two phones',steps:['On your phone, confirm the correct Family, recipient, date and time.','Ask the recipient to connect and open their received reminders.','Compare the title and time. If theirs is missing, check that both accounts belong to the same Family and are online.']},
   {title:'When you change the time',paragraphs:['Edit the original assignment instead of creating another one. Ask the recipient to check the updated time after their phone syncs. Until you confirm the update, do not assume the earlier copy or alert was replaced.']},
   {title:'When you cancel',paragraphs:['Ask the recipient to check that the old assignment is no longer upcoming once their phone connects. If it is still there, tell them directly not to follow the old reminder while you check the connection.']},
   {title:'When it has arrived but did not ring',paragraphs:['That is an alert issue on the recipient’s phone, not necessarily a delivery issue. Use a short test on that phone to check notification and alarm access.'],links:[['Check alert settings','/reminders/lock-screen-alerts/']]}
  ],actions:[['Back to Family','/family/'],['See Family reminders in action','/how-it-works/#family']]
 },
 {
  eyebrow:'Offline guide',
  intro:'Test your own phone before relying on an offline reminder. The best check changes only the connection: first confirm a personal alert can work online, then try the same kind of alert offline.',
  sections:[
   {title:'Establish a baseline while connected',steps:['Type a personal reminder for two minutes from now. Do not use a Family assignment for this check.','Confirm that the reminder is scheduled. Lock the phone and check whether it alerts on time.','If the baseline fails, fix the notification or alarm issue before trying the offline test.'],links:[['Troubleshoot the baseline alert','/reminders/lock-screen-alerts/']]},
   {title:'Run the same test without internet',steps:['Schedule a fresh personal reminder and keep the same alert mode.','Turn off Wi-Fi and mobile data. Leave the phone powered on and lock the screen.','Check the result when the reminder is due. Turn the connection back on after the test.']},
   {title:'Read the result correctly',paragraphs:['If both alerts work, you have verified this kind of local reminder on this phone. It does not verify online voice or new Family assignments. If neither works, check the phone’s alert settings. If only the offline run fails, record which task, alert mode and Android version you used before contacting support.']},
   {title:'What to verify after reconnecting',paragraphs:['If a task needs to reach another device, verify it on that device once it syncs. A successful offline alarm on the original phone is not proof that cloud sync or Family delivery worked.']}
  ],actions:[['Back to Offline reminders','/offline/'],['Contact support','/contact/']]
 }
];
export const featureGuidePages:Page[] = featureGuides.map((g,i)=>({
 ...guides[i],slug:g.parent+'/'+g.child,title:g.label,description:g.description,contents:true
}));
