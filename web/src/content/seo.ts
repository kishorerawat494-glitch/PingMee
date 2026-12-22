import {site,brandTitle,productSummary} from './site';
import {featureGuides} from './feature-paths';
import {pages} from './pages';
import type {Section} from './schema';

const links: Record<string, readonly [searchTitle: string, breadcrumb: string]> = {
 '/pricing/':['PingMee Plans and Free Launch Pricing','Pricing'],
 '/faq/':["PingMee FAQ: Setup, Availability and Accounts",'FAQ'],
 '/features/':['Voice Reminders, Planner and Family Features','Features'],
 '/speak/':['Speak: Voice Reminders on Android','Voice reminders'],
 '/reminders/':["Android Reminder Alerts: Saved vs Scheduled",'Reminders and alerts'],
 '/planner/':['Daily Task and Reminder Planner','Planner'],
 '/events/':['Birthday, Anniversary and Event Reminders','Events'],
 '/family/':['Shared Family Reminders on Android','Family reminders'],
 '/offline/':['Offline Reminders and Alarms on Android','Offline reminders'],
 '/how-it-works/':["How PingMee Works: 5 Reminder Examples",'How it works'],
 '/guide/':["Set Up Your First Android Reminder",'Getting started'],
 '/help/':['Help With Alerts, Sync and Google Sign-In','Help'],
 '/about/':['About PingMee, Your Personal Reminder','About'],
 '/contact/':['Contact PingMee Support & Enquiries','Contact'],
 '/privacy/':['Privacy Policy: Account, Voice & Sync Data','Privacy policy'],
 '/terms/':['Terms of Service: Reminders, Alerts & Family','Terms of service'],
 '/refund/':['Refund & Cancellation Policy','Refund policy'],
 '/delete-account/':['How to Delete Your PingMee Account','Delete account'],
 '/developer/':['Developer Information and App ID','Developer'],
};

const guideSearchTitles: Record<string,string> = {
 "/speak/multiple-voice-reminders/":"Create Multiple Voice Reminders in One Request",
 "/reminders/lock-screen-alerts/":"Fix Android Reminders Missing on the Lock Screen",
 "/planner/plan-around-an-appointment/":"Set Prep and Travel Reminders for an Appointment",
 "/events/yearly-birthday-reminders/":"Set a Yearly Birthday Reminder on Android",
 "/family/delivery-status/":"Check Family Reminder Delivery Status",
 "/offline/test-offline-reminders/":"Test Offline Reminder Alerts on Android",
};
const guideParents = new Map<string, string>();
for(const guide of featureGuides){
 const path='/'+guide.parent+'/'+guide.child+'/';
 links[path]=[guideSearchTitles[path]??guide.label,guide.label];
 guideParents.set(path,'/'+guide.parent+'/');
}
const featurePaths = new Set(['/speak/','/reminders/','/planner/','/events/','/family/','/offline/']);
export const shareImage = {path:'/media/pingmee-search-preview.jpg', width:1200, height:630, alt:'PingMee, your personal reminder. Speak or type, plan ahead, and share reminders.'} as const;
// Search intent is editorial, not a keyword meta tag. Each route owns one job.
const pageMetadata: Record<string, readonly [intent:string,description:string,socialTitle:string,socialDescription:string]> = {
 "/pricing/": ["Compare PingMee plans and launch access","Compare proposed PingMee plans for individuals and families. See launch access, member limits and billing cycle previews.","Compare PingMee plans","See how upcoming plans and shared family benefits will work."],
 "/": ["Find a personal reminder app", productSummary, brandTitle + " App", "Say two things at once, then check the time for each reminder. Try the example without signing in."],
 "/features/": ["Compare PingMee features by job", "Explore PingMee’s voice and typed reminders, Planner, recurring events, offline alerts and shared Family reminders.", "Find the right PingMee feature", "See what each part of PingMee does, from voice input to alerts and Family reminders."],
 "/how-it-works/": ["See the app flow before installing", "Follow five examples for voice reminders, typed tasks, appointment planning, Family delivery and yearly birthdays.", "Five ways to use PingMee", "Follow a sample reminder from the first words to the scheduled alert."],
 "/guide/": ["Set and verify the first reminder", "Go from first setup to a test alert: create a reminder, verify scheduling, lock your screen, and check what Android allows.", "Set your first PingMee reminder", "Getting started? Set one reminder and check that your phone can alert you."],
 "/family/": ["Assign a reminder to a chosen family member", "Set up a PingMee Family group, assign a reminder to a specific person, and understand what changes when their phone is offline.", "Send a reminder to the right person", "Send someone a reminder without sharing your whole task list."],
 "/offline/": ["Know what works on this device without internet", "Learn which personal reminders can alert without internet and why online Speak, account sync and new Family assignments need a connection.", "What works when you go offline?", "Find out what your Android phone can still remind you about when it loses its connection."],
 "/speak/": ["Create or correct one spoken reminder", "Use Speak to create a voice reminder on Android, check how the app interpreted the date and time, or type the task instead.", "From a spoken request to a reminder", "Say your reminder out loud, then review the action and time before saving."],
 "/reminders/": ["Understand saved, scheduled, and alert modes", "Understand saved tasks, scheduled Android alarms, lock-screen notifications and spoken alerts. Find the right fix when one is missing.", "Save a task or schedule an alert?", "Understand the difference between saving a task and scheduling an alert."],
 "/planner/": ["Review and adjust a day’s schedule", "Use PingMee Planner to look ahead, make space for travel and preparation, and review the changes when an appointment moves.", "See what’s coming up in Planner", "Put the things you need to do before an appointment on your plan."],
 "/events/": ["Choose an event type and recurrence", "Use PingMee Events for birthdays, anniversaries and one-time occasions. Check which dates repeat and keep preparation tasks separate.", "Birthday, anniversary and one-time reminders", "Keep important dates in Events and use Tasks for the things you need to do before them."],
 "/help/": ["Find the right troubleshooting route", "Find targeted fixes for missing notifications, silent alarms, Google sign-in errors, missing tasks and Family delivery problems.", "Find a fix for a PingMee issue", "Track down why a reminder didn’t ring or why an account won’t sync."],
 "/privacy/": ["Understand the collection and use of data", "See what PingMee uses for sign-in, voice processing, reminders and Family sharing, and find the privacy and account deletion contacts.", "How PingMee handles your data", "Read how PingMee handles personal data and where to ask a privacy question."],
 "/terms/": ["Read the conditions of using PingMee", "Read the terms for PingMee accounts, reminder delivery, Family sharing, and the limitations of phone-based alerts.", "Using PingMee: Terms of Service", "Read the terms that apply when you use PingMee."],
 "/refund/": ["Understand free access and get help with an unexpected charge", "PingMee is free to use today. Find out what to check if you see an unexpected charge and where to send a billing question.", "PingMee Refund and Cancellation Policy", "Read about current free access and get help with billing questions."],
 "/delete-account/": ["Request account and cloud-data deletion", "Request account deletion without opening the app. See what to put in the email and how cloud deletion differs from clearing this device.", "Request deletion of your PingMee account", "Find the steps to request deletion of a PingMee account."],
 "/contact/": ["Reach the right inbox with a useful report", "Get help with Android alerts, sign-in, Family sharing, privacy or account deletion. See what to include in a support request.", "Reach the PingMee team", "Find the right PingMee email address for support or a business enquiry."],
 "/faq/": ["Get quick answers to pre-install questions", "Answers about installing PingMee, reminder setup, Family access and account questions. Find the right guide if you need a fix.", "Quick answers about PingMee", "Get quick answers about reminders, sharing and your account."],
 "/about/": ["Understand the product’s purpose", "Meet PingMee, a personal reminder app for quick voice capture, a clear daily schedule and sharing only the reminders you choose.", "Why we built PingMee", "Why PingMee starts with a simple idea: remember the task, not another screen."],
 "/developer/": ["Verify the developer and Android app ID", "Find the developer name, Android package ID and official links for PingMee support, privacy and account deletion.", "Identify the official PingMee app", "Find out who develops PingMee and where to send an app enquiry."],
 "/speak/multiple-voice-reminders/": ["Split and recover several tasks from one voice request", "Say several tasks clearly, review what Speak interpreted, and verify that each reminder is present and scheduled before relying on it.", "Say two things and save them separately", "Say two things you need to do, then check the time for each one."],
 "/reminders/lock-screen-alerts/": ["Diagnose missing lock-screen notifications and sound", "Separate a missed alarm from a hidden lock-screen notification or a silent spoken announcement, then test the fix on Android.", "Why didn’t the reminder show when locked?", "Check whether a missing alert was scheduled, shown or played."],
 "/planner/plan-around-an-appointment/": ["Plan preparation and travel around a fixed appointment", "Use Android Planner to separate an appointment from its prep tasks and travel alerts, then adjust only what needs to change.", "Give yourself time to get there", "Set reminders to get ready and leave on time without moving your appointment."],
 "/events/yearly-birthday-reminders/": ["Set up and verify annual birthday repetition", "Set a yearly birthday event, confirm the next occurrence, and keep this year’s gifts and reservations as separate one-time tasks.", "Keep a birthday on next year’s calendar", "Set a birthday reminder to repeat each year and keep one-off prep separate."],
 "/family/delivery-status/": ["Verify a sent, changed, or cancelled assignment", "Check the recipient’s copy of a PingMee reminder after sending, rescheduling or cancelling, and tell delivery apart from alarm playback.", "Has the other phone received your change?", "See what a Family delivery status tells you, and what it doesn’t."],
 "/offline/test-offline-reminders/": ["Compare connected and offline alerts on one device", "Test one personal Android reminder online and another offline on the same phone, then check whether the alert worked as expected.", "Will your reminder alert without internet?", "Try a scheduled reminder on the same phone with and without internet."],
};
export function metadataFor(path:string){
 const entry=pageMetadata[path];
 if(!entry|| (path!=='/'&&!links[path])) throw new Error('Missing search metadata for '+path);
 const [intent,description,socialTitle,socialDescription]=entry;
 const title=path==='/'?brandTitle:links[path][0]+' | '+site.name;
 if(!intent.trim()||!description.trim()||!socialTitle.trim()||!socialDescription.trim()||description===socialDescription||title===socialTitle) throw new Error('Incomplete or repeated metadata for '+path);
 return {intent,title,description,socialTitle,socialDescription};
}
export function crumbs(path:string) {
 if (!links[path]) return [];
 const parent=guideParents.get(path);
 return [{name:'Home',href:'/'}, ...(featurePaths.has(path)||parent?[{name:'Features',href:'/features/'}]:[]), ...(parent?[{name:links[parent][1],href:parent}]:[]),{name:links[path][1],href:path}];
}
function sectionText(s:Section){
 return [...(s.paragraphs??[]),...(s.bullets??[]),...(s.steps??[])].join(' ').trim();
}
function faqSchema(sections:Section[]){
 return {'@type':'FAQPage',mainEntity:sections.map(s=>({'@type':'Question',name:s.title,acceptedAnswer:{'@type':'Answer',text:sectionText(s)}})).filter(q=>q.acceptedAnswer.text)};
}
const publisher={
 '@type':'Person',
 '@id':site.origin+'/developer/#publisher',
 name:site.developer,
 url:site.origin+'/developer/',
};

export function structuredData(path:string) {
 if(path==='/'){
  const url=site.origin+'/';
  const app=url+'#app';
  // Only the built Android version is represented; this is not a store offer.
  return {'@context':'https://schema.org','@graph':[
    publisher,
    {'@type':'WebSite','@id':url+'#website',name:site.name,alternateName:brandTitle,url,publisher:{'@id':publisher['@id']},about:{'@id':app}},
    {'@type':'SoftwareApplication','@id':app,name:site.name,alternateName:brandTitle,url,description:productSummary,applicationCategory:'ProductivityApplication',operatingSystem:'Android',image:site.origin+site.logo,publisher:{'@id':publisher['@id']}},
  ]};
 }
 const trail=crumbs(path);
 if(!trail.length) return null;
 const breadcrumb={'@type':'BreadcrumbList',itemListElement:trail.map((item,i)=>({'@type':'ListItem',position:i+1,name:item.name,item:site.origin+item.href}))};
 const page=pages.find(p=>'/'+p.slug+'/'===path);
 const extras:Record<string,unknown>[]=[];
 if(page?.type==='faq'&&page.sections?.length){
  extras.push(faqSchema(page.sections));
 }else if(page?.questions?.length){
  extras.push(faqSchema(page.questions));
 }
 if(page&&(path==='/guide/'||guideParents.has(path))){
  const steps=(page.sections??[]).flatMap(s=>s.steps?.length?s.steps.map(step=>({'@type':'HowToStep',name:s.title,text:step})):[{'@type':'HowToStep',name:s.title,text:sectionText(s)}]).filter(st=>st.text);
  if(steps.length) extras.push({'@type':'HowTo',name:page.title,description:page.description,step:steps});
 }
 if(path==='/contact/'){
  extras.push({'@type':'ContactPage',url:site.origin+path,name:page?.title??'Contact PingMee'});
 }else if(path==='/developer/'){
   extras.push({'@type':'ProfilePage',url:site.origin+path,mainEntity:publisher});
 }
 if(!extras.length) return {'@context':'https://schema.org',...breadcrumb};
 return {'@context':'https://schema.org','@graph':[breadcrumb,...extras]};
}
