import type {Page} from '../schema';
import {site} from '../site';
export const developerPage:Page = {
 slug:'developer',eyebrow:'Developer information',title:'Who develops PingMee?',
 description:'Meet the PingMee developer, find the Android app identifier and get support for the app or your account.',
 intro:'PingMee is an Android app for voice and typed reminders, planning and sharing selected reminders with Family.',
 sections:[
  {title:'App identity',paragraphs:['Developer: '+site.developer,'Android application ID: '+site.androidAppId],links:[['About PingMee','/about/'],['Explore the features','/features/']]},
  {title:'Developer contact',paragraphs:['Email the developer for app, privacy or account questions: '+site.email+'.'],links:[['Email PingMee support','mailto:'+site.email],['Support','/contact/']]},
  {title:'Website administration',paragraphs:['Report a broken website link, an outdated page or a domain issue to '+site.contact.admin+'.'],links:[['Email website administration','mailto:'+site.contact.admin]]},
  {title:'Privacy and account requests',paragraphs:['You can read the privacy policy and request account deletion without signing into the website. The website walkthrough uses sample data and does not record audio.'],links:[['Privacy Policy','/privacy/'],['Delete account','/delete-account/']]}
 ]
};
