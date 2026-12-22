import {Icon, type IconName} from '../assets/icons';
import {Copy,textKey,tr} from '../i18n/markup';
import type {MessageKey} from '../i18n/types';
type Kind = 'speak' | 'planner' | 'family' | 'offline';
type UseCase = {kind:Kind; name:MessageKey; title:MessageKey; detail:MessageKey; icon:IconName; action:MessageKey; href:string};
const useCases: UseCase[] = [
 {kind:'speak',name:'useSpeakName',title:'useSpeakTitle',detail:'useSpeakCopy',icon:'mic',action:'useSpeakLink',href:'/speak/'},
 {kind:'planner',name:'usePlannerName',title:'usePlannerTitle',detail:'usePlannerCopy',icon:'calendar',action:'usePlannerLink',href:'/planner/'},
 {kind:'family',name:'useFamilyName',title:'useFamilyTitle',detail:'useFamilyCopy',icon:'people',action:'useFamilyLink',href:'/family/'},
 {kind:'offline',name:'useOfflineName',title:'useOfflineTitle',detail:'useOfflineCopy',icon:'bell',action:'useOfflineLink',href:'/offline/'},
];
function ReminderExample({kind}:{kind:Kind}){
 switch(kind){
  case 'speak':return <div className="use-example"><div className="use-line"><Icon name="mic" size={18}/><q {...textKey('dentistQuote')}>{tr('dentistQuote')}</q></div><div className="use-line use-line-result"><Copy id="dentist"/> <small {...textKey('tomorrowNine')}>{tr('tomorrowNine')}</small></div></div>;
  case 'planner':return <div className="use-example"><div className="use-line use-line-time"><time dateTime="09:45" {...textKey('salesTime')}>{tr('salesTime')}</time> <Copy id="sales"/></div><div className="use-line use-line-time"><time dateTime="10:00" {...textKey('callTime')}>{tr('callTime')}</time> <Copy id="clientCall"/></div></div>;
  case 'family':return <div className="use-example"><div className="use-line"><Icon name="people" size={18}/><Copy id="medicine"/></div><div className="use-line use-line-result"><small {...textKey('dadRecipient')}>{tr('dadRecipient')}</small></div></div>;
  case 'offline':return <div className="use-example"><div className="use-line"><Icon name="bell" size={18}/><Copy id="pack"/></div><div className="use-line use-line-result"><small {...textKey('scheduled')}>{tr('scheduled')}</small> <small className="use-status"><i/><Copy id="offlineStatus"/></small></div></div>;
 }
}
export function ReminderUseCases(){
 return <div className="feature-grid home-use-cases">{useCases.map(({kind,name,title,detail,icon,action,href})=><article className="feature use-case" data-use-case={kind} key={kind}>
  <div className="use-category"><span className="feature-icon"><Icon name={icon} size={19}/></span><Copy id={name}/></div>
  <h3 {...textKey(title)}>{tr(title)}</h3><p {...textKey(detail)}>{tr(detail)}</p>
  <ReminderExample kind={kind}/>
  <a className="use-link" href={href}><Copy id={action}/> <Icon name="arrow" size={17}/></a>
 </article>)}</div>;
}
