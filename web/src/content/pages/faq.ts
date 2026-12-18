import type {Page} from '../schema';
import {launch} from '../site';

export const faq:Page = {
 slug:'faq',type:'faq',eyebrow:'Common questions',title:'PingMee frequently asked questions',
 description:'Answers about offline Android reminders, Family sharing, release updates, account privacy and deletion.',
 intro:'Start with the question you have before making your first reminder.',
 sections:[
  {title:'Is PingMee free to use?',paragraphs:['Yes. PingMee is free to use.']},
  {title:'Can I type a reminder instead of speaking?',paragraphs:['Yes. Use Add task and enter the task and time yourself. You can do this without using Speak or giving the website microphone access.'],links:[['Set your first reminder','/guide/']]},
  {title:'Can my phone remind me without internet?',paragraphs:['An already scheduled personal alert can work offline, including in airplane mode, when the phone is powered on and Android allows alert delivery. Online voice input, cloud sync and new Family assignments need a connection.'],links:[['Check what works offline','/offline/']]},
  {title:'Does Family sharing give everyone my task list?',paragraphs:['No. You choose which reminder to share. A recipient needs to connect to receive a newly shared or updated assignment.'],links:[['Learn how Family reminders work','/family/']]},
  {title:'Can I request account deletion without the app?',paragraphs:['Yes. Write from the email address tied to your PingMee account and follow the ownership confirmation instructions. Do not send passwords or sign-in codes.'],links:[['Request account and cloud-data deletion','/delete-account/']]},
  {title:'Is PingMee available on iPhone?',paragraphs:['The current build is for Android. There is no iOS version available today.']},
  {title:'How can I hear about the Android release?',paragraphs:['Use the homepage to get the app or join the launch waitlist.'],links:[[launch.label,launch.href]]}
 ]
};
