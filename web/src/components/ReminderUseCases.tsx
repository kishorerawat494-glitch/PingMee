import { Icon, type IconName } from '../assets/icons';
import type {Link} from '../content/schema';

type Kind = 'speak' | 'planner' | 'family' | 'offline';
type UseCase = {kind:Kind; name:string; title:string; detail:string; icon:IconName; link:Link};
const useCases: UseCase[] = [
 {kind:'speak',name:'Speak or type',title:'Remembered to call after closing time?',detail:'Leave yourself a reminder for when the dentist opens. You can stop checking the time tonight.',icon:'mic',link:['See how Speak works','/speak/']},
 {kind:'planner',name:'Planner',title:'Give yourself 15 minutes before the client call.',detail:'Keep the 10 am call where it belongs. Add a separate 9:45 reminder to review the numbers before you join.',icon:'calendar',link:['Plan around a meeting','/planner/']},
 {kind:'family',name:'Family reminders',title:'Dad asked for a reminder, not another check-in.',detail:'Share just his 8 pm medicine reminder. Dad can see the reminder you sent once it syncs; your personal tasks stay yours.',icon:'people',link:['See how to share a reminder','/family/']},
 {kind:'offline',name:'Offline alerts',title:'Pack before checkout, even off the grid.',detail:'Schedule a 9:30 packing reminder before you go. A personal alert already set on your phone can work without internet.',icon:'bell',link:['See what works offline','/offline/']},
];

function ReminderExample({kind}:{kind:Kind}){
 switch(kind){
  case 'speak':
   return <div className="use-example"><div className="use-line"><Icon name="mic" size={18}/><q>Call the dentist tomorrow at 9 am.</q></div><div className="use-line use-line-result"><span>Call the dentist</span> <small>Tomorrow · 9:00 AM</small></div></div>;
  case 'planner':
   return <div className="use-example"><div className="use-line use-line-time"><time dateTime="09:45">9:45 am</time> <span>Review sales figures</span></div><div className="use-line use-line-time"><time dateTime="10:00">10:00 am</time> <span>Client call</span></div></div>;
  case 'family':
   return <div className="use-example"><div className="use-line"><Icon name="people" size={18}/><span>Evening medicine · 8:00 PM</span></div><div className="use-line use-line-result"><small>Recipient: Dad</small></div></div>;
  case 'offline':
   return <div className="use-example"><div className="use-line"><Icon name="bell" size={18}/><span>Pack up the cabin · 9:30 AM</span></div><div className="use-line use-line-result"><small>Scheduled on this phone</small> <small className="use-status"><i/>Offline</small></div></div>;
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
