import type { Feature } from './schema';
export const features: Feature[] = [
 {icon:'mic',title:'Speak',description:'English & Hinglish voice input. Say what you need to remember, then check the date and time before you save.',link:['Explore Speak','/speak/']},
 {icon:'task',title:'Tasks & reminders',description:'Keep “Sort the photos” on your list, or set an alert for “Put the bins out at 8.”',link:['See how reminders work','/reminders/']},
 {icon:'calendar',title:'Planner',description:'See what’s already on your day and give the prep its own time, without moving the appointment.',link:['Explore Planner','/planner/']},
 {icon:'star',title:'Events',description:'Keep birthdays, anniversaries and other occasions separate from everyday tasks.',link:['Explore Events','/events/']},
 {icon:'bell',title:'Offline alerts',description:'On a train with no signal? A reminder already scheduled on your phone can still alert.',link:['Check offline alerts','/offline/']},
 {icon:'people',title:'Family',description:'Share the pickup reminder with the person doing it. The rest of your personal list stays private.',link:['See Family sharing','/family/']},
];
