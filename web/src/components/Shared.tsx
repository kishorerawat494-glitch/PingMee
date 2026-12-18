import {Fragment, type ReactNode} from 'react';
import { Icon } from '../assets/icons';
import type { Link, Page } from '../content/schema';
import {site} from '../content/site';
import {LaunchAction} from './Launch';
export function Brand(){return <a className="brand" href="/" aria-label="PingMee home"><img src={site.logo} width="42" height="42" alt=""/><span className="brand-type"><strong>{site.name}</strong><small>{site.signature}</small></span></a>}
export function Button({link,secondary=false}:{link:Link;secondary?:boolean}){return <a className={'button'+(secondary?' secondary':'')} href={link[1]}>{link[0]}<Icon name="arrow" size={18}/></a>}
function NavLinks({path}:{path:string}){return <>{site.nav.map(([label,href],index)=><Fragment key={href}>{index>0?' ':null}<a href={href} aria-current={path===href?'page':undefined}>{label}</a></Fragment>)}</>}
function ThemeSwitch(){return <button className="theme-switch" hidden data-theme-switch type="button" role="switch" aria-checked="false" aria-label="Night mode" title="Switch to Night mode"><svg className="theme-moon" aria-hidden="true" focusable="false" width="21" height="21" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round"><path d="M20.9 13.35A9 9 0 0 1 10.65 3.1 9.02 9.02 0 1 0 20.9 13.35Z"/></svg><svg className="theme-sun" aria-hidden="true" focusable="false" width="21" height="21" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round"><circle cx="12" cy="12" r="4"/><path d="M12 2v2m0 16v2M2 12h2m16 0h2M4.9 4.9l1.4 1.4m11.4 11.4 1.4 1.4m0-14.2-1.4 1.4M6.3 17.7l-1.4 1.4"/></svg></button>}
export function Top({path}:{path:string}){return <header className="top global-top">
 <div className="wrap header-inner"><Brand/>
  <nav className="global-desktop-nav" aria-label="Main navigation"><NavLinks path={path}/></nav>
  <div className="global-header-actions">
   <LaunchAction className="button header-launch" nav/>
   <ThemeSwitch/>

   <details className="global-mobile-menu" data-nav-drawer>
    <summary><svg aria-hidden="true" viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round"><path d="M4 7h16M4 12h16M4 17h16"/></svg><span>Menu</span></summary>
    <div className="global-menu-panel"><nav aria-label="Mobile navigation"><NavLinks path={path}/></nav><LaunchAction className="button mobile-launch" nav/><div data-drawer-theme-slot/></div>
   </details>
  </div>
 </div>
 </header>}
export function Prose({page}:{page:Page}){const make=(s:NonNullable<Page['sections']>[number])=><>{s.paragraphs?.map((p,i)=><p key={i}>{p}</p>)}{s.bullets&&<ul>{s.bullets.map(p=><li key={p}>{p}</li>)}</ul>}{s.steps&&<ol>{s.steps.map(p=><li key={p}>{p}</li>)}</ol>}{s.links&&<div className="textlinks">{s.links.map(([t,h])=><a key={t} href={h}>{t}<Icon name="arrow" size={15}/></a>)}</div>}</>;return <>{page.sections?.map((s,i)=>(page.type==='faq'?<details key={s.title} className="paper faq"><summary>{s.title}</summary>{make(s)}</details>:<section key={s.title} id={page.contents?'section-'+(i+1):undefined} className="paper"><h2>{s.title}</h2>{make(s)}</section>))}</>}
export function Eyebrow({children}:{children:ReactNode}){return <p className="eyebrow"><span/>{children}</p>}
