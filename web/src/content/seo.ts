import {site} from './site';
import {featureGuides} from './feature-paths';

const links: Record<string, readonly [searchTitle: string, breadcrumb: string]> = {
 '/faq/':["PingMee FAQ: Setup, Availability and Accounts",'FAQ'],
 '/features/':['Android Reminder App Features','Features'],
 '/speak/':['Voice Reminders on Android','Voice reminders'],
 '/reminders/':["Android Reminder Alerts: Saved vs Scheduled",'Reminders and alerts'],
 '/planner/':['Daily Task and Reminder Planner','Planner'],
 '/events/':['Birthday, Anniversary and Event Reminders','Events'],
 '/family/':['Shared Family Reminders on Android','Family reminders'],
 '/offline/':['Offline Reminders and Alarms on Android','Offline reminders'],
 '/how-it-works/':["How PingMee Works: 5 Reminder Examples",'How it works'],
 '/guide/':["Set Up Your First Android Reminder",'Getting started'],
 '/plans/':['Free Plan and Planned Plus Features','Plans'],
 '/help/':['Help With Alerts, Sync and Google Sign-In','Help'],
 '/about/':['About PingMee, the Android Reminder App','About'],
 '/contact/':['Contact PingMee Support','Contact'],
 '/privacy/':['Privacy Policy','Privacy policy'],
 '/terms/':['Terms of Service','Terms of service'],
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
export const shareImage = {path:'/media/pingmee-search-preview.jpg', width:1200, height:630, alt:'PingMee, your personal reminder for Android.'} as const;
// Search intent is editorial, not a keyword meta tag. Each route owns one job.
const pageMetadata: Record<string, readonly [intent:string,description:string,socialTitle:string,socialDescription:string]> = {
 "/": ["Find a personal reminder app for Android", "Create reminders by voice or text with PingMee for Android. See what’s next in Planner, share a chosen reminder with family, and check what works offline.", "PingMee: Remember it when it matters", "Say what you need to remember, then check the time before you save."],
 "/features/": ["Compare PingMee features by job", "Compare voice reminders, typed tasks, Planner, recurring events, offline alerts and shared Family reminders in PingMee for Android.", "Find the right PingMee feature", "See what each part of PingMee does, from voice input to alerts and Family reminders."],
 "/how-it-works/": ["See the app flow before installing", "Follow five examples for voice reminders, typed tasks, appointment planning, Family delivery and yearly birthdays.", "Five ways to use PingMee", "Follow a sample reminder from the first words to the scheduled alert."],
 "/guide/": ["Set and verify the first reminder", "Go from first setup to a test alert: create a reminder, verify scheduling, lock your screen, and check what Android allows.", "Set your first PingMee reminder", "Getting started? Set one reminder and check that your phone can alert you."],
 "/family/": ["Assign a reminder to a chosen family member", "Set up a PingMee Family group, assign a reminder to a specific person, and understand what changes when their phone is offline.", "From a spoken request to a reminder", "Send someone a reminder without sharing your whole task list."],
 "/offline/": ["Know what works on this device without internet", "Learn which personal reminders can alert without internet and why online Speak, account sync and new Family assignments need a connection.", "Save a task or schedule an alert?", "Find out what your Android phone can still remind you about when it loses its connection."],
 "/speak/": ["Create or correct one spoken reminder", "Use Speak to create a voice reminder on Android, check how the app interpreted the date and time, or type the task instead.", "See what’s coming up in Planner", "Say your reminder out loud, then review the action and time before saving."],
 "/reminders/": ["Understand saved, scheduled, and alert modes", "Understand saved tasks, scheduled Android alarms, lock-screen notifications and spoken alerts. Find the right fix when one is missing.", "Remember the date, not just the errands", "Understand the difference between saving a task and scheduling an alert."],
 "/planner/": ["Review and adjust a day’s schedule", "Use PingMee Planner to look ahead, make space for travel and preparation, and review the changes when an appointment moves.", "Send a reminder to the right person", "Put the things you need to do before an appointment on your plan."],
 "/events/": ["Choose an event type and recurrence", "Use Events for birthdays and anniversaries. Keep one-off preparations in Tasks and confirm which dates repeat each year.", "What works when you go offline?", "Keep important dates and the things you need to do before them in view."],
 "/help/": ["Find the right troubleshooting route", "Find targeted fixes for missing notifications, silent alarms, Google sign-in errors, missing tasks and Family delivery problems.", "Quick answers about PingMee", "Track down why a reminder didn’t ring or why an account won’t sync."],
 "/privacy/": ["Understand the collection and use of data", "See what PingMee uses for sign-in, voice processing, reminders and Family sharing, and find the privacy and account deletion contacts.", "Core reminders and what’s planned for Plus", "Read how PingMee handles personal data and where to ask a privacy question."],
 "/terms/": ["Read the conditions of using PingMee", "Read the terms for PingMee accounts, reminder delivery, Family sharing, and the limitations of phone-based alerts.", "Find a fix for a PingMee issue", "Read the terms that apply when you use PingMee."],
 "/delete-account/": ["Request account and cloud-data deletion", "Request account deletion without opening the app. See what to put in the email and how cloud deletion differs from clearing this device.", "Why we built PingMee", "Find the steps to request deletion of a PingMee account."],
 "/contact/": ["Reach the right inbox with a useful report", "Get help with Android alerts, sign-in, Family sharing, privacy or account deletion. See what to include in a support request.", "Reach the PingMee team", "Find the right PingMee email address for support or a business enquiry."],
 "/faq/": ["Get quick answers to pre-install questions", "Answers about installing PingMee, reminder setup, Family access and account questions. Find the right guide if you need a fix.", "How PingMee handles your data", "Get quick answers about reminders, sharing and your account."],
 "/about/": ["Understand the product’s purpose", "Meet the Android reminder app built for quick voice capture, a clear daily schedule and sharing only the tasks you choose.", "Using PingMee: Terms of Service", "Why PingMee starts with a simple idea: remember the task, not another screen."],
 "/plans/": ["Compare core features and prospective Plus", "Compare the core reminder features with PingMee Plus ideas for larger Family groups, shared planning and recurring assignments.", "Request deletion of your PingMee account", "See what is currently offered and what is only being considered for Plus."],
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
 const title=path==='/'?'PingMee | Your Personal Reminder for Android':links[path][0]+' | '+site.name;
 if(!intent.trim()||!description.trim()||!socialTitle.trim()||!socialDescription.trim()||description===socialDescription||title===socialTitle) throw new Error('Incomplete or repeated metadata for '+path);
 return {intent,title,description,socialTitle,socialDescription};
}
export function crumbs(path:string) {
 if (!links[path]) return [];
 const parent=guideParents.get(path);
 return [{name:'Home',href:'/'}, ...(featurePaths.has(path)||parent?[{name:'Features',href:'/features/'}]:[]), ...(parent?[{name:links[parent][1],href:parent}]:[]),{name:links[path][1],href:path}];
}
export function structuredData(path:string) {
 if(path==='/') return {'@context':'https://schema.org','@type':'WebSite',name:site.name,url:site.origin+'/'};
 const trail=crumbs(path);
 if(!trail.length) return null;
 return {'@context':'https://schema.org','@type':'BreadcrumbList',itemListElement:trail.map((item,i)=>({'@type':'ListItem',position:i+1,name:item.name,item:site.origin+item.href}))};
}
