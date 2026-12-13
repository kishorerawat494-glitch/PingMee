import { Icon, type IconName } from '../assets/icons';
import type {Link} from '../content/schema';

type Kind = 'speak' | 'planner' | 'family' | 'offline';
type UseCase = {kind:Kind; name:string; title:string; detail:string; icon:IconName; link:Link};
const useCases: UseCase[] = [
 {kind:'speak',name:'Speak or type',title:'The dentist has already closed.',detail:'You remember you need to book just as they shut for the day. Set a reminder for when they open instead of leaving another tab open.',icon:'mic',link:['See how Speak works','/speak/']},
 {kind:'planner',name:'Planner',title:'The client call is at 10. Prep starts at 9:45.',detail:'Put fifteen minutes aside to review the numbers. If prep moves, the client call can stay right where it is.',icon:'calendar',link:['Plan around a meeting','/planner/']},
 {kind:'family',name:'Family reminders',title:'Dad asked for a nudge at 8.',detail:'Set a reminder for his evening medicine at the time you agreed on. Once it syncs, Dad can see it on his phone. The rest of your list stays private.',icon:'people',link:['See how to share a reminder','/family/']},
 {kind:'offline',name:'Offline alerts',title:'Cabin checkout is at 10. There’s no Wi-Fi.',detail:'Set a reminder before you leave home. Your phone can show an alert already scheduled on it without internet, as long as the phone is on and alerts are enabled.',icon:'bell',link:['See what works offline','/offline/']},
];

function ReminderExample({kind}:{kind:Kind}){
 switch(kind){
  case 'speak':
   return <div className="use-example"><div className="use-line"><Icon name="mic" size={18}/><q>Call the dentist tomorrow at 9 am.</q></div><div className="use-line use-line-result"><span>Call the dentist</span><small>Tomorrow · 9:00 AM</small></div></div>;
  case 'planner':
   return <div className="use-example"><div className="use-line use-line-time"><time dateTime="09:45">9:45 am</time><span>Review sales figures</span></div><div className="use-line use-line-time"><time dateTime="10:00">10:00 am</time><span>Client call</span></div></div>;
  case 'family':
   return <div className="use-example"><div className="use-line"><Icon name="people" size={18}/><span>Evening medicine · 8:00 PM</span></div><div className="use-line use-line-result"><small>Recipient: Dad</small></div></div>;
  case 'offline':
   return <div className="use-example"><div className="use-line"><Icon name="bell" size={18}/><span>Pack up the cabin · 9:30 AM</span></div><div className="use-line use-line-result"><small>Scheduled on this phone</small><small className="use-status"><i/>Offline</small></div></div>;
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
