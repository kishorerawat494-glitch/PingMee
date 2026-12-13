import type { Feature } from './schema';
export const features: Feature[] = [
 {icon:'mic',title:'Speak',description:'Say the task and when it’s due. Review the result before you save.',link:['Explore Speak','/speak/']},
 {icon:'task',title:'Tasks & reminders',description:'Create a task by voice or text and check whether its alert is scheduled.',link:['See how reminders work','/reminders/']},
 {icon:'calendar',title:'Planner',description:'See what’s already on a day before adding another appointment or errand.',link:['Explore Planner','/planner/']},
 {icon:'star',title:'Events',description:'Keep birthdays, anniversaries and other occasions separate from everyday tasks.',link:['Explore Events','/events/']},
 {icon:'bell',title:'Offline alerts',description:'See what can alert without internet and what depends on Android settings.',link:['Check offline alerts','/offline/']},
 {icon:'people',title:'Family',description:'Choose the recipient and check whether an assignment reached their phone.',link:['See Family sharing','/family/']},
];
