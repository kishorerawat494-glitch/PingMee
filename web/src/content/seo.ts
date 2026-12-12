import {site} from './site';
import {featureGuides} from './feature-paths';

const links: Record<string, readonly [searchTitle: string, breadcrumb: string]> = {
 '/faq/':['PingMee FAQ: Android Reminders, Family and Privacy','FAQ'],
 '/features/':['Android Reminder App Features','Features'],
 '/speak/':['Voice Reminders on Android','Voice reminders'],
 '/reminders/':['Scheduled Reminders and Alarm Alerts on Android','Reminders and alerts'],
 '/planner/':['Daily Task and Reminder Planner','Planner'],
 '/events/':['Birthday, Anniversary and Event Reminders','Events'],
 '/family/':['Shared Family Reminders on Android','Family reminders'],
 '/offline/':['Offline Reminders and Alarms on Android','Offline reminders'],
 '/how-it-works/':['How PingMee Works on Android','How it works'],
 '/guide/':['How to Set Your First Android Reminder','Getting started'],
 '/plans/':['Free Plan and Planned Plus Features','Plans'],
 '/help/':['Help With Alerts, Sync and Google Sign-In','Help'],
 '/about/':['About PingMee, the Android Reminder App','About'],
 '/contact/':['Contact PingMee Support','Contact'],
 '/privacy/':['Privacy Policy','Privacy policy'],
 '/terms/':['Terms of Service','Terms of service'],
 '/delete-account/':['How to Delete Your PingMee Account','Delete account'],
 '/developer/':['Developer Information and App ID','Developer'],
};

const guideParents = new Map<string, string>();
for(const guide of featureGuides){
 const path='/'+guide.parent+'/'+guide.child+'/';
 links[path]=[guide.label,guide.label];
 guideParents.set(path,'/'+guide.parent+'/');
}
const featurePaths = new Set(['/speak/','/reminders/','/planner/','/events/','/family/','/offline/']);
export const homeDescription = 'PingMee is your personal reminder app for Android. Speak or type a task, check what’s scheduled in Planner, and share selected reminders with family.';
export const shareImage = {path:'/media/pingmee-search-preview.jpg', width:1200, height:630, alt:'PingMee, your personal reminder for Android.'} as const;
export function searchTitle(path:string, fallback:string) {
 return path==='/' ? 'PingMee | Your Personal Reminder for Android' : (links[path]?.[0] ?? fallback)+' | '+site.name;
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
