import {writeForReader} from '../reader-copy';
import {product} from './product';
import {faq} from './faq';
import {applyEditorial} from './editorial';
import {featureGuidePages} from './feature-guides';
import {support} from './support';
import {capabilities} from './capabilities';
import {featureHelp} from './feature-help';
import {developerPage} from './developer';
import type {Page} from '../schema';
const about: Page = {
 slug:'about',eyebrow:'About PingMee',title:'A reminder app you can talk to.',description:'Learn what PingMee does and what you can try on the website.',
 intro:'PingMee is an Android app for turning a spoken or typed instruction into a reminder you can review, schedule and find again.',
 sections:[
  {title:'Set reminders your way',paragraphs:['Speak when online voice assistance is available, or type a task yourself. Review the date and time before saving. A reminder already scheduled on your phone can alert offline, subject to Android’s alarm and notification settings.'],links:[['See how reminders work','/guide/'],['Check offline alerts','/offline/']]},
  {title:'Keep personal tasks separate from Family reminders',paragraphs:['Family sharing lets you choose who should receive a reminder. It does not publish your personal reminder list to the group.'],links:[['About Family sharing','/family/']]},
  {title:'See how PingMee works',paragraphs:['The illustrated examples show what happens inside the Android app. This website does not sign you in, use your microphone or schedule an alarm.'],links:[['See how it works','/how-it-works/'],['Contact PingMee','/contact/']]}
 ]
};
export const pages = [...product,...capabilities,...support,faq,about,developerPage,...featureGuidePages].map(page=>applyEditorial({...page,...featureHelp[page.slug]})).map(writeForReader);
