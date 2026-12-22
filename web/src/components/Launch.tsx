import {launch} from '../content/site';
import {Icon} from '../assets/icons';
import {Copy,ariaKey,placeholderKey,textKey,tr} from '../i18n/markup';

export function LaunchAction({className='button',nav=false}:{className?:string;nav?:boolean}){
 const key=launch.mode==='play'?'getPlay':nav?'early':'notify';
 return <a className={className} href={launch.href} data-launch-link={launch.mode==='waitlist'?'waitlist':undefined}><Copy id={key}/><Icon name="arrow" size={16}/></a>;
}
export function HeroLaunch(){
 return <div id="early-access" className="early-access" tabIndex={-1}>
  {launch.mode==='play'?<a className="button play-download" href={launch.href}>
   <svg aria-hidden="true" width="21" height="24" viewBox="0 0 24 27" fill="none"><path fill="#78f4ab" d="M2 1v25l13-13L2 1Z"/><path fill="#74d7fc" d="m2 1 16 9-3 3L2 1Z"/><path fill="#ffa4ad" d="m2 26 16-9-3-4L2 26Z"/><path fill="#ffe089" d="m18 10 5 3-5 4-3-4 3-3Z"/></svg>
   <Copy id="getPlay"/></a>:
   <form className="waitlist-form" data-waitlist action="/api/waitlist" method="post" {...ariaKey('waitlist')}>
    <div className="waitlist-row">
     <label className="sr-only" htmlFor="launch-email" {...textKey('email')}>{tr('email')}</label>
     <input id="launch-email" type="email" name="email" required maxLength={254} autoComplete="email" inputMode="email" {...placeholderKey('enterEmail')} aria-describedby="launch-purpose launch-status"/>
     <button className="button" type="submit" disabled {...textKey('notify')}>{tr('notify')}</button>
    </div>
    <div hidden><label htmlFor="launch-website" {...textKey('blank')}>{tr('blank')}</label><input id="launch-website" name="website" tabIndex={-1} autoComplete="off"/></div>
    <p id="launch-purpose" className="launch-purpose"><Copy id="launchPurpose"/> <a href="/privacy/" {...textKey('privacy')}>{tr('privacy')}</a></p>
    <p id="launch-status" className="launch-message" role="status" aria-live="polite"></p>
    <noscript><p className="launch-message">{tr('waitlistNoJs')}</p></noscript>
   </form>}
 </div>
}
