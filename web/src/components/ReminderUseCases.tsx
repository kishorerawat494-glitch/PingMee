import { Icon, type IconName } from '../assets/icons';
import type {Link} from '../content/schema';

type Kind = 'speak' | 'planner' | 'family' | 'offline';
type UseCase = {kind:Kind; name:string; title:string; detail:string; icon:IconName; link:Link};
const useCases: UseCase[] = [
 {kind:'speak',name:'Speak or type',title:'When the thought comes before the task',detail:'Capture it in your own words. Check the date and time before you save.',icon:'mic',link:['Set a reminder by voice','/speak/']},
 {kind:'planner',name:'Planner',title:'When getting there takes planning',detail:'Put prep and travel on the schedule without moving the appointment.',icon:'calendar',link:['Plan around an appointment','/planner/plan-around-an-appointment/']},
 {kind:'family',name:'Family',title:'When the reminder is for someone else',detail:'Share the reminder you choose and check its delivery status.',icon:'people',link:['Check Family delivery','/family/delivery-status/']},
 {kind:'offline',name:'Offline alerts',title:'When you’re heading out of signal',detail:'A scheduled personal alert can work offline if the phone is on and Android allows it. New Family updates need a connection.',icon:'bell',link:['See what works offline','/offline/']},
];

function ReminderExample({kind}:{kind:Kind}){
 switch(kind){
  case 'speak':
   return <div className="use-example"><div className="use-line"><Icon name="mic" size={18}/><q>Call Maa tomorrow at 8 pm.</q></div><div className="use-line use-line-result"><span>Call Maa</span><small>Tomorrow · 8:00 PM</small></div></div>;
  case 'planner':
   return <div className="use-example"><div className="use-line use-line-time"><time dateTime="09:45">9:45 am</time><span>Leave home</span></div><div className="use-line use-line-time"><time dateTime="10:30">10:30 am</time><span>Appointment</span></div></div>;
  case 'family':
   return <div className="use-example"><div className="use-line"><Icon name="people" size={18}/><span>Pick up the papers</span></div><div className="use-line use-line-result"><small>Recipient: your sister</small><small className="use-status"><i/>Pending sync</small></div></div>;
  case 'offline':
   return <div className="use-example"><div className="use-line"><Icon name="bell" size={18}/><span>Reminder scheduled</span></div><div className="use-line use-line-result"><small>Saved to this phone</small><small className="use-status"><i/>Offline</small></div></div>;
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
