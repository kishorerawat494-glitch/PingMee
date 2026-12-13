import {Icon} from '../assets/icons';
import {site,reminderExample} from '../content/site';import {features} from '../content/features';import type {Page} from '../content/schema';
import {Button,Prose,Eyebrow} from './Shared';import {Showcase} from './Showcase';
import {plans} from '../content/plan';
import {crumbs} from '../content/seo';
import {featureGuides} from '../content/feature-paths';
import {ReminderUseCases} from './ReminderUseCases';
import {ContactChannels} from './ContactChannels';
export function FeatureGrid({full=false}:{full?:boolean}){return <div className={'feature-grid'+(full?' feature-grid-full':'')}>{(full?features:features.filter(f=>['/speak/','/planner/','/offline/','/family/'].includes(f.link[1]))).map(f=><article className="feature" key={f.title}><div className="feature-icon"><Icon name={f.icon}/></div><h3>{f.title}</h3><p>{f.description}</p><a href={f.link[1]}>{f.link[0]} <Icon name="arrow" size={16}/></a></article>)}</div>}
export function Home(){const h=site.home;return <><section className="hero wrap home-hero"><div className="hero-copy"><h1>{h.headline[0]}<br/><em>{h.headline[1]}</em></h1><p className="lead">{h.intro}</p><div className="actions"><Button link={h.secondary}/><a className="home-guide-link" href={h.action[1]}>{h.action[0]} <Icon name="arrow" size={15}/></a></div><p className="home-release fine"><strong>Coming soon to Google Play.</strong> Launch updates by email.</p></div><div className="hero-visual home-hero-visual"><Showcase/></div></section>
 <section className="wrap section home-walkthrough" aria-labelledby="home-reminder-flow">
  <div><Eyebrow>From words to an alert</Eyebrow><h2 id="home-reminder-flow" tabIndex={-1}>One request. One reminder.</h2><p>Say or type what you need to do, check the time, and save. A saved task and a scheduled alert aren’t the same.</p><a className="home-guide-link" href="/how-it-works/#speak">See the steps in PingMee <Icon name="arrow" size={15}/></a></div>
  <ol className="home-example-steps"><li><strong>Say it</strong><q>{reminderExample.request}</q></li><li><strong>Check it</strong><span>{reminderExample.task} · {reminderExample.when}</span></li><li><strong>Get the alert</strong><span>{reminderExample.task} · Scheduled for 6:00 PM when Android settings allow it.</span></li></ol>
 </section>
 <section className="wrap section" aria-labelledby="home-use-cases"><h2 id="home-use-cases">What do you need to remember?</h2><ReminderUseCases/><div className="actions"><Button link={['Explore all features','/features/']} secondary/></div></section>
 <section className="wrap section"><div className="example home-appointment"><div><Eyebrow>Planner in action</Eyebrow><h2>{h.example.heading}</h2><p>{h.example.detail}</p><a className="home-guide-link" href="/planner/plan-around-an-appointment/">Plan the time before an appointment <Icon name="arrow" size={15}/></a></div><ol aria-label="Appointment reminder schedule">{h.example.times.map(([time,title,note])=><li key={time}><small>{time}</small><div><strong>{title}</strong><p>{note}</p></div></li>)}</ol></div></section>
 <section className="wrap section home-trust" aria-label="Privacy and support">
 <a href="/privacy/"><Icon name="task" size={20}/><strong>How we use your data</strong><small>No ad or analytics trackers embedded on this website</small></a>
 <a href="/delete-account/"><Icon name="task" size={20}/><strong>Delete your account</strong><small>No app sign-in needed to request it</small></a>
 <a href="/developer/"><Icon name="people" size={20}/><strong>{site.developer}</strong><small>PingMee developer</small></a>
 <a href={'mailto:'+site.email}><Icon name="arrow" size={20}/><strong>Support email</strong><small>{site.email}</small></a>
 </section>
 <section className="wrap section home-faq"><Eyebrow>Questions you might have</Eyebrow><h2>Find the right next step</h2><div className="home-faq-grid">
 <article><h3>Setting up PingMee?</h3><p>Use a task you wouldn’t mind missing to see how an alert behaves on your own phone.</p><a href="/guide/">Set up your first reminder</a></article>
 <article><h3>Taking your phone offline?</h3><p>Check what your phone can do on its own and what needs to reach another device.</p><a href="/offline/">What works offline</a></article>
 <article><h3>Did a shared reminder change?</h3><p>Check the updated time on the recipient’s phone, not just the task title on yours.</p><a href="/family/delivery-status/">Check Family delivery</a></article>
 </div><a className="home-guide-link" href="/faq/">Read all FAQs <Icon name="arrow" size={15}/></a></section>
 </>}
function PlanCards(){return <section aria-label="Compare plans" className="plan-grid">{plans.map(plan=><article className={'plan-card'+(plan.featured?' plan-future':'')} key={plan.name}><p className="plan-state">{plan.state}</p><h2>{plan.name}</h2><p className="plan-label">{plan.label}</p><p className="plan-description">{plan.description}</p><ul>{plan.items.map(item=><li key={item}><Icon name="task" size={17}/>{item}</li>)}</ul></article>)}</section>}
function FeatureRail({page}:{page:Page}){return <aside className="feature-rail" aria-label="Feature checklist"><h2>Quick check</h2><dl>{page.checks?.map(([label,value])=><div key={label}><dt>{label}</dt><dd>{value}</dd></div>)}</dl><nav aria-label="On this page"><h2>On this page</h2><ol>{page.sections?.map((section,i)=><li key={section.title}><a href={'#section-'+(i+1)}>{section.title}</a></li>)}<li><a href="#feature-questions">Common questions</a></li></ol></nav></aside>}
function RelatedGuides({slug}:{slug:string}){
 const entries=featureGuides.filter(g=>g.parent===slug);
 if(!entries.length)return null;
 return <section className="policy-summary" aria-labelledby="related-feature-guides"><h2 id="related-feature-guides">Step-by-step guide</h2><ul>{entries.map(g=><li key={g.child}><a href={'/'+g.parent+'/'+g.child+'/'}><strong>{g.label}</strong></a><br/>{g.description}</li>)}</ul></section>;
}
const walkthroughs=[
 {id:'speak',title:'Speak a reminder',steps:[reminderExample.request,'Review “Call Alex” and confirm tomorrow at 6 pm.','Save the reminder and check that the alert is scheduled.'],path:'/speak/'},
 {id:'manual',title:'Type a task',steps:['Open Add task.','Type “Pack my bag”.','Keep it as a task if you don’t need a timed alert.'],path:'/guide/'},
 {id:'planner',title:'Plan around an appointment',steps:['Add an appointment for Friday at 10:30 am.','Set a separate reminder to leave at 9:45 am.','Check both entries in Planner.'],path:'/planner/plan-around-an-appointment/'},
 {id:'family',title:'Share a Family reminder',steps:['Choose Sam as the recipient.','Set “Feed the cat” for 7 pm.','Check whether Sam received it. Delivery doesn’t confirm that the alert rang.'],path:'/family/delivery-status/'},
 {id:'events',title:'Remember a birthday',steps:['Add a birthday for 16 January.','Check that the date repeats yearly.','Keep one-off preparation in its own reminder.'],path:'/events/yearly-birthday-reminders/'},
] as const;
function Walkthrough(){return <div className="product-walkthrough">
 <nav aria-label="Walkthroughs" className="policy-contents"><h2>Choose a walkthrough</h2><ul>{walkthroughs.map(x=><li key={x.id}><a href={'#'+x.id}>{x.title}</a></li>)}</ul></nav>
 <div className="product-walkthrough-grid">{walkthroughs.map(x=><section className="paper" id={x.id} key={x.id}><h2>{x.title}</h2><ol>{x.steps.map(step=><li key={step}>{step}</li>)}</ol><a href={x.path}>Read the {x.id==='manual'?'setup':'feature'} guide <Icon name="arrow" size={15}/></a></section>)}</div>
 </div>}
export function PublicPage({page}:{page:Page}){return <div className={'wrap interior'+(page.slug==='how-it-works'||page.checks?' wide':'')}><div className="page-head"><nav className="bread-trail" aria-label="Breadcrumb"><ol>{crumbs('/'+page.slug+'/').map((item,i,trail)=><li key={item.href}>{i===trail.length-1?<span aria-current="page">{item.name}</span>:<a href={item.href}>{item.name}</a>}</li>)}</ol></nav><Eyebrow>{page.eyebrow}</Eyebrow><h1>{page.title}</h1><p className="lead">{page.intro??page.description}</p>{page.date&&<p className="fine">Effective {page.date}</p>}</div>
 {page.slug==='contact'&&<ContactChannels/>}{page.type==='plans'&&<PlanCards/>}{page.type==='features'&&<div className="feature-catalog"><h2 className="sr-only">Explore the features</h2><FeatureGrid full/></div>}{page.example&&<aside className="feature-example"><div className="feature-example-icon"><Icon name="task" size={24}/></div><div><p className="feature-example-label">{page.example.label}</p><h2>{page.example.headline}</h2><p>{page.example.detail}</p></div></aside>}{page.slug==='how-it-works'&&<Walkthrough/>}
 {page.highlights&&<section className="policy-summary" aria-labelledby="policy-summary-title"><h2 id="policy-summary-title">At a glance</h2><ul>{page.highlights.map(point=><li key={point}>{point}</li>)}</ul></section>}
 {page.contents&&page.sections&&<nav className="policy-contents" aria-label="On this page"><h2>On this page</h2><ol>{page.sections.map((s,i)=><li key={s.title}><a href={'#section-'+(i+1)}>{s.title}</a></li>)}</ol></nav>}
 <div className={page.checks?'feature-reading':''}>{page.checks&&<FeatureRail page={page}/>}<div className="prose"><Prose page={page.checks?{...page,contents:true}:page}/>{page.questions&&<section id="feature-questions" className="question-stack"><h2>Common questions</h2><Prose page={{...page,sections:page.questions,type:'faq'}}/></section>}</div></div><RelatedGuides slug={page.slug}/>{page.note&&<p className="fine">{page.note}</p>}{page.actions&&<div className="actions">{page.actions.map((link,i)=><Button key={link[0]} link={link} secondary={i>0}/>)}</div>}</div>}
