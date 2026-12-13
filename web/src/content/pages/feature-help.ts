import type {Page} from '../schema';
type Help = Pick<Page,'checks'|'questions'>;
export const featureHelp:Record<string,Help> = {
 speak:{
  checks:[['Requires','Microphone access and internet for Speak'],['Alternative','Type in Add task'],['Before saving','Check the task, date and AM or PM']],
  questions:[
   {title:'What if I only say “remind me later”?',paragraphs:['Give a specific time or choose one on the review screen. “Later” is not a reliable appointment time, and a reminder should not be treated as scheduled until you see when it will alert.']},
   {title:'What if it gets the name or time wrong?',paragraphs:['Correct it before saving. If you already saved it, open the reminder and edit the original rather than adding a duplicate. Double-check relative phrases like “next Friday” when the day is important.']}
  ]},
 reminders:{
  checks:[['Saved','The task exists in your list'],['Scheduled','This phone has set up the alert'],['Delivered','The recipient’s phone received the Family assignment']],
  questions:[
   {title:'What if I denied notification or alarm access?',paragraphs:['Open PingMee’s Android settings and review notification access and exact-alarm access if shown. Save a short test reminder, then check its status. A task in your list is not proof that an alert can appear.']},
   {title:'What if I change a reminder after saving it?',paragraphs:['Edit the same task, then reopen it and verify the new date and time. For Family reminders, ask the recipient to check that the updated time appears on their phone before relying on it.']}
  ]},
 planner:{
  checks:[['Start with','A day in Planner'],['Review','Task, time and whether an alert is scheduled'],['Keep separate','Prep tasks and the original appointment']],
  questions:[
   {title:'How do I plan a day without creating duplicate reminders?',paragraphs:['Open the day first and check what is already there. If the appointment exists, add only the prep step you still need, such as “Pack the forms” or “Leave by 9:45”.']},
   {title:'I changed my time zone. What should I check?',paragraphs:['Open the reminders that matter most and confirm the displayed date and time. For anything time-sensitive, check it again after you arrive instead of assuming a saved time adjusted the way you intended.']}
  ]},
 events:{
  checks:[['Use for','Birthdays, anniversaries and dated occasions'],['Choose','The occasion date and when to remind you'],['Before saving','Review repeat and next occurrence']],
  questions:[
   {title:'Can I remember an event without making everything repeat?',paragraphs:['Put the occasion itself in Events. Keep one-off prep in Tasks. For example, an annual anniversary can stay in Events while this year’s restaurant booking is a separate task.']},
   {title:'What if the next date looks wrong?',paragraphs:['Check the original event type, calendar date and repeat setting. Correct the existing event first instead of creating a second one for the same occasion.']}
  ]},
 family:{
  checks:[['Requires','An account for each person and a connection to sync'],['Check','The correct Family and recipient'],['Keep private','Personal reminders and your invite code']],
  questions:[
   {title:'What happens if the other phone is offline?',paragraphs:['A new or changed assignment cannot reach that phone until it connects. A pending change is not a guarantee that a previous alert was updated. Check the recipient’s copy once it syncs.']},
   {title:'How do I check that an edit or cancellation reached them?',paragraphs:['Ask the recipient to open their received reminders while online. Compare the title and scheduled time, or check that the cancelled reminder no longer appears in their upcoming list.']}
  ]},
 offline:{
  checks:[['Can work offline','Alerts already scheduled on this phone'],['Needs internet','Speak, sign-in, supported sync and Family delivery'],['Must be on','The phone; a locked screen is not the same as power off']],
  questions:[
   {title:'My offline test did not alert. What next?',paragraphs:['Reconnect and try a new two-minute reminder with the screen on. Check notification and alarm access if neither test works. If only the locked test fails, review the alert and lock-screen settings before relying on it.']},
   {title:'Can I check a shared reminder offline?',paragraphs:['If the assignment already arrived, you may still see its local copy. You cannot tell whether it changed or was cancelled on another device until it has had a chance to sync.']}
  ]}
};
