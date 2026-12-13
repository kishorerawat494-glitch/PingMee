import {Icon} from '../assets/icons';
import {site} from '../content/site';
import {Brand} from './Shared';

export function Footer(){
 return <footer className="footer site-footer">
  <div className="wrap">
   <div className="site-footer-main">
    <div className="site-footer-intro">
     <Brand/>
     <p>Say it or type it. Keep track of the things you need to do, and share just the reminders your family needs.</p>
     <a className="site-footer-support" href={'mailto:'+site.email}><span>{site.email}</span><Icon name="arrow" size={16}/></a>
    </div>
    <nav className="site-footer-links" aria-label="Footer navigation">
     {site.footerGroups.map(({heading,links})=><section className="site-footer-group" key={heading} aria-label={heading}>
      <h2>{heading}</h2>
      <ul>{links.map(([label,href])=><li key={href}><a href={href}>{label}</a></li>)}</ul>
     </section>)}
    </nav>
   </div>
   <div className="site-footer-meta">
    <small>© {new Date().getUTCFullYear()} PingMee</small>
    <small>Developed by <a href="/developer/">{site.developer}</a></small>
   </div>
  </div>
 </footer>;
}
