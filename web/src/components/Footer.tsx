import {Icon} from '../assets/icons';
import {site} from '../content/site';
import {Brand} from './Shared';
import {Copy,ariaKey,textKey,tr} from '../i18n/markup';
import type {MessageKey} from '../i18n/types';
const headings=['product','support','company'] as const;
const footerKeys:Record<string,MessageKey>={'/features/':'features','/how-it-works/':'howWorks','/family/':'family','/offline/':'offline','/pricing/':'pricing','/help/':'helpCenter','/guide/':'setupGuide','/faq/':'faq','/contact/':'contactSupport','/about/':'about','/developer/':'developer','/privacy/':'privacy','/terms/':'terms','/refund/':'refund','/delete-account/':'delete'};

export function Footer(){
 return <footer className="footer site-footer">
  <div className="wrap">
   <div className="site-footer-main">
    <div className="site-footer-intro">
     <Brand/>
     <p {...textKey('footerIntro')}>{tr('footerIntro')}</p>
     <a className="site-footer-support" href={'mailto:'+site.email}><span>{site.email}</span><Icon name="arrow" size={16}/></a>
    </div>
    <nav className="site-footer-links" {...ariaKey('footerNav')}>
     {site.footerGroups.map(({heading,links},index)=><section className="site-footer-group" key={heading} {...ariaKey(headings[index])}>
      <h2 {...textKey(headings[index])}>{tr(headings[index])}</h2>
      <ul>{links.map(([,href])=><li key={href}><a href={href} {...textKey(footerKeys[href])}>{tr(footerKeys[href])}</a></li>)}</ul>
     </section>)}
    </nav>
   </div>
   <div className="site-footer-meta">
    <small>© {new Date().getUTCFullYear()} PingMee</small>
    <small><Copy id="developedBy"/> <a href="/developer/">{site.developer}</a></small>
   </div>
  </div>
 </footer>;
}
