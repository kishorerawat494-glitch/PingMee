import type { ReactNode } from 'react';
import { Icon } from '../assets/icons';
import type { Link, Page } from '../content/schema';
import {site} from '../content/site';
export function Brand(){return <a className="brand" href="/" aria-label="PingMee home"><img src={site.logo} width="42" height="42" alt=""/><span>{site.name}<i>.</i></span></a>}
export function Button({link,secondary=false}:{link:Link;secondary?:boolean}){return <a className={'button'+(secondary?' secondary':'')} href={link[1]}>{link[0]}<Icon name="arrow" size={18}/></a>}
export function Top({path}:{path:string}){return <header className="top"><div className="wrap header-inner"><Brand/><nav aria-label="Main navigation">{site.nav.map(([label,href])=><a key={href} href={href} aria-current={path===href?'page':undefined}>{label}</a>)}</nav></div></header>}
export function Footer(){return <footer className="footer"><div className="wrap footer-inner"><Brand/><nav aria-label="Footer navigation">{site.footer.map(([label,href])=><a key={href} href={href}>{label}</a>)}</nav><small>Voice reminders for Android</small></div></footer>}
export function Prose({page}:{page:Page}){const make=(s:NonNullable<Page['sections']>[number])=><>{s.paragraphs?.map((p,i)=><p key={i}>{p}</p>)}{s.steps&&<ol>{s.steps.map(p=><li key={p}>{p}</li>)}</ol>}{s.links&&<div className="textlinks">{s.links.map(([t,h])=><a key={t} href={h}>{t}<Icon name="arrow" size={15}/></a>)}</div>}</>;return <>{page.sections?.map((s)=>(page.type==='faq'?<details key={s.title} className="paper faq"><summary>{s.title}</summary>{make(s)}</details>:<section key={s.title} className="paper"><h2>{s.title}</h2>{make(s)}</section>))}</>}
export function Eyebrow({children}:{children:ReactNode}){return <p className="eyebrow"><span/>{children}</p>}
