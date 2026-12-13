import { Icon, type IconName } from '../assets/icons';
import type {Link} from '../content/schema';

type Kind = 'speak' | 'planner' | 'family' | 'offline';
type UseCase = {kind:Kind; name:string; title:string; detail:string; icon:IconName; link:Link};
const useCases: UseCase[] = [
 {kind:'speak',name:'Speak or type',title:'When the thought comes before the task',detail:'Capture it in your own words. Check the date and time before you save.',icon:'mic',link:['Set several reminders by voice','/speak/multiple-voice-reminders/']},
 {kind:'planner',name:'Planner',title:'When getting there takes planning',detail:'Put prep and travel on the schedule without moving the appointment.',icon:'calendar',link:['Plan around an appointment','/planner/plan-around-an-appointment/']},
 {kind:'family',name:'Family reminders',title:'Dad asked for a nudge at 8.',detail:'Set a reminder for his evening medicine at the time you agreed on. Once it syncs, Dad can see it on his phone. The rest of your list stays private.',icon:'people',link:['See how to share a reminder','/family/']},
 {kind:'offline',name:'Offline alerts',title:'When you’re heading out of signal',detail:'A scheduled personal alert can work offline if the phone is on and Android allows it. New Family updates need a connection.',icon:'bell',link:['See what works offline','/offline/']},
];

function ReminderExample({kind}:{kind:Kind}){
 switch(kind){
  case 'speak':
   return <div className="use-example"><div className="use-line"><Icon name="mic" size={18}/><q>Send the report tomorrow at 9 am and water the plants tomorrow at 7 pm.</q></div><div className="use-line use-line-result"><span>Two separate reminders</span><small>Tomorrow · 9:00 AM and 7:00 PM</small></div></div>;
  case 'planner':
   return <div className="use-example"><div className="use-line use-line-time"><time dateTime="09:45">9:45 am</time><span>Leave home</span></div><div className="use-line use-line-time"><time dateTime="10:30">10:30 am</time><span>Appointment</span></div></div>;
  case 'family':
   return <div className="use-example"><div className="use-line"><Icon name="people" size={18}/><span>Evening medicine · 8:00 PM</span></div><div className="use-line use-line-result"><small>Recipient: Dad</small></div></div>;
  case 'offline':
   return <div className="use-example"><div className="use-line"><Icon name="bell" size={18}/><span>Take the laundry out · 7:00 PM</span></div><div className="use-line use-line-result"><small>Saved to this phone</small><small className="use-status"><i/>Offline</small></div></div>;
 }
}
export function ReminderUseCases(){
 return <div className="feature-grid home-use-cases">{useCases.map(({kind,name,title,detail,icon,link})=><article className="feature use-case" data-use-case={kind} key={kind}>
  <div className="use-category"><span className="feature-icon"><Icon name={icon} size={19}/></span><span>{name}</span></div>
  <h3>{title}</h3><p>{detail}</p>
  <ReminderExample kind={kind}/>
  <a className="use-link" href={link[1]}>{link[0]} <Icon name="arrow" size={17}/></a>
 </article>)}</div>;
}
