import {Icon} from '../assets/icons';
import {site,reminderExample} from '../content/site';import {features} from '../content/features';import type {Page} from '../content/schema';
import {Button,Prose,Eyebrow} from './Shared';import {Showcase} from './Showcase';
import {crumbs} from '../content/seo';
import {featureGuides} from '../content/feature-paths';
import {ReminderUseCases} from './ReminderUseCases';
import {ContactChannels} from './ContactChannels';
import {pageFlow} from '../content/flow-navigation';
import {readerCopy} from '../content/reader-copy';
export function FeatureGrid({full=false}:{full?:boolean}){return <div className={'feature-grid'+(full?' feature-grid-full':'')}>{(full?features:features.filter(f=>['/speak/','/planner/','/offline/','/family/'].includes(f.link[1]))).map(f=><article className="feature" key={f.title}><div className="feature-icon"><Icon name={f.icon}/></div><h3>{f.title}</h3><p>{f.description}</p><a href={f.link[1]}>{f.link[0]} <Icon name="arrow" size={16}/></a></article>)}</div>}
export function Home(){return <div className="story-home">
 <section className="hero wrap home-hero story-hero" aria-labelledby="story-title">
  <div className="hero-copy">
   <p className="story-signature"><span>PingMee</span><span>Your Personal Reminder</span></p>
   <h1 id="story-title">Remembered it at the <em>wrong time?</em></h1>
   <p className="lead">You’re halfway out the door when you remember to call Alex. Say it or type it now. PingMee gives you a reminder you can check before you save.</p>
   <div className="actions"><Button link={['See one reminder through','#home-reminder-flow']}/><a className="home-guide-link" href="#home-use-cases">Find your situation <Icon name="arrow" size={15}/></a></div>
  </div>
  <figure className="story-hero-figure"><div className="hero-visual home-hero-visual"><Showcase/></div><figcaption><span>On the phone</span> Call Alex · Tomorrow at 6 pm</figcaption></figure>
 </section>
 <section className="wrap section home-journey story-journey" aria-labelledby="home-reminder-flow">
  <div className="story-section-head"><p className="story-kicker">ONE REMINDER, START TO FINISH</p><h2 id="home-reminder-flow" tabIndex={-1}>Get it out of your head.<br/>Put it on your day.</h2></div>
  <ol className="story-timeline">
   <li><span className="story-step-icon"><Icon name="mic" size={22}/></span><div><h3>Say it or type it</h3><p><q>{reminderExample.request}</q></p></div></li>
   <li><span className="story-step-icon"><Icon name="calendar" size={22}/></span><div><h3>Check what PingMee picked up</h3><p>Call Alex, tomorrow at 6 pm. Fix the wording or time if it isn’t right.</p></div></li>
   <li><span className="story-step-icon"><Icon name="bell" size={22}/></span><div><h3>Save and check the alert</h3><p>If you want the phone to alert you, check that it’s scheduled. Saving a task alone doesn’t set an alarm.</p></div></li>
  </ol>
  <a className="home-guide-link story-journey-link" href="/how-it-works/#speak">Follow the steps in the app <Icon name="arrow" size={16}/></a>
 </section>
 <section className="wrap section home-scenarios story-scenarios" aria-labelledby="home-use-cases">
  <div className="story-section-head"><p className="story-kicker">WHEN A REMINDER HELPS</p><h2 id="home-use-cases" tabIndex={-1}>Different days need different reminders.</h2><p>Sometimes you need time to prepare. Sometimes someone else needs the nudge.</p></div>
  <ReminderUseCases/>
  <div className="actions"><Button link={['Explore all features','/features/']} secondary/></div>
 </section>
 <section className="wrap section story-final" aria-labelledby="home-first-reminder"><div><h2 id="home-first-reminder">Start with something small.</h2><p>Try “Put the bins out in two minutes.” Lock your phone and see what happens before you rely on an important alert.</p></div><Button link={['Set your first reminder','/guide/']}/></section>
 </div>}
function FeatureRail({page}:{page:Page}){return <aside className="feature-rail" aria-label="Feature checklist"><h2>Quick check</h2><dl>{page.checks?.map(([label,value])=><div key={label}><dt>{label}</dt><dd>{value}</dd></div>)}</dl><details className="feature-page-index"><summary>On this page</summary><nav aria-label="On this page"><ol>{page.sections?.map((section,i)=><li key={section.title}><a href={'#section-'+(i+1)}>{section.title}</a></li>)}<li><a href="#feature-questions">Common questions</a></li></ol></nav></details></aside>}
function RelatedGuides({slug}:{slug:string}){
 const entries=featureGuides.filter(g=>g.parent===slug);
 if(!entries.length)return null;
 return <section className="policy-summary" aria-labelledby="related-feature-guides"><h2 id="related-feature-guides">Step-by-step guide</h2><ul>{entries.map(g=><li key={g.child}><a href={'/'+g.parent+'/'+g.child+'/'}><strong>{g.label}</strong></a><br/>{g.description}</li>)}</ul></section>;
}
const walkthroughs=[
 {id:'speak',title:'Speak a reminder',steps:[reminderExample.request,'Review “Call Alex” and confirm tomorrow at 6 pm.','Save the reminder and check that the alert is scheduled.'],path:'/speak/'},
 {id:'manual',title:'Type a task',steps:['Open Add task.','Type “Pack my bag”.','Keep it as a task if you don’t need a timed alert.'],path:'/guide/'},
 {id:'planner',title:'Plan around an appointment',steps:['Add an appointment for Friday at 10:30 am.','Set a separate reminder to leave at 9:45 am.','Check both entries in Planner.'],path:'/planner/plan-around-an-appointment/'},
 {id:'family',title:'Share a Family reminder',steps:['Choose Dad as the recipient.','Set “Evening medicine” for the time you agreed on.','Check whether Dad received it. Delivery doesn’t confirm that the alert rang.'],path:'/family/delivery-status/'},
 {id:'events',title:'Remember a birthday',steps:['Add a birthday for 16 January.','Check that the date repeats yearly.','Keep one-off preparation in its own reminder.'],path:'/events/yearly-birthday-reminders/'},
] as const;
function Walkthrough(){return <div className="product-walkthrough">
 <nav aria-label="Walkthroughs" className="policy-contents"><h2>Choose a walkthrough</h2><ul>{walkthroughs.map(x=><li key={x.id}><a href={'#'+x.id}>{x.title}</a></li>)}</ul></nav>
 <div className="product-walkthrough-grid">{walkthroughs.map(x=><section className="paper" id={x.id} key={x.id}><h2>{x.title}</h2><ol>{x.steps.map(step=><li key={step}>{step}</li>)}</ol><a href={x.path}>Read the {x.id==='manual'?'setup':'feature'} guide <Icon name="arrow" size={15}/></a></section>)}</div>
 </div>}
function NextPath({slug,exclude=[]}:{slug:string;exclude?:string[]}){
 const entries=pageFlow[slug]?.next.filter(x=>!exclude.includes(x[1]))??[];
 if(!entries.length)return null;
 return <nav className="next-path" aria-labelledby="next-path-title"><h2 id="next-path-title">Where to go next</h2><div className="next-path-grid">{entries.map(([label,href,detail])=><a key={href} href={href}><strong>{label} <Icon name="arrow" size={16}/></strong><span>{detail}</span></a>)}</div></nav>;
}
function ReaderQuick({slug}:{slug:string}){
 const items=readerCopy[slug]?.quick;if(!items?.length)return null;
 return <nav className="reader-shortcuts" aria-label="Start with what went wrong"><ul>{items.map(([label,[action,href]])=><li key={label}><a href={href}><strong>{label}</strong><span>{action}<Icon name="arrow" size={15}/></span></a></li>)}</ul></nav>;
}
export function PublicPage({page}:{page:Page}){const route=pageFlow[page.slug];const deletion=page.slug==='delete-account';return <div data-reading={route?.mode} className={'wrap interior'+(route?' page-flow':'')+(page.slug==='how-it-works'||page.checks?' wide':'')}><div className="page-head"><nav className="bread-trail" aria-label="Breadcrumb"><ol>{crumbs('/'+page.slug+'/').map((item,i,trail)=><li key={item.href}>{i===trail.length-1?<span aria-current="page">{item.name}</span>:<a href={item.href}>{item.name}</a>}</li>)}</ol></nav><Eyebrow>{page.eyebrow}</Eyebrow><h1>{page.title}</h1><p className="lead">{page.intro??page.description}</p>{page.date&&<p className="fine">Effective {page.date}</p>}</div>
 <ReaderQuick slug={page.slug}/>{deletion&&page.actions&&<div className="actions page-actions">{page.actions.map(link=><Button key={link[0]} link={link}/>)}</div>}{page.slug==='contact'&&<ContactChannels/>}{page.type==='features'&&<div className="feature-catalog"><h2 className="sr-only">Explore the features</h2><p>PingMee is free to use.</p><FeatureGrid full/></div>}{page.example&&<aside className="feature-example"><div className="feature-example-icon"><Icon name="task" size={24}/></div><div><p className="feature-example-label">{page.example.label}</p><h2>{page.example.headline}</h2><p>{page.example.detail}</p></div></aside>}{page.slug==='how-it-works'&&<Walkthrough/>}
 {page.highlights&&<section className="policy-summary" aria-labelledby="policy-summary-title"><h2 id="policy-summary-title">At a glance</h2><ul>{page.highlights.map(point=><li key={point}>{point}</li>)}</ul></section>}
 <div className={page.checks?'feature-reading':'page-layout'+(page.contents?' with-rail':'')}>
 {page.checks?<FeatureRail page={page}/>:page.contents&&page.sections&&<nav className="policy-contents" aria-label="On this page"><h2>On this page</h2><ol>{page.sections.map((s,i)=><li key={s.title}><a href={'#section-'+(i+1)}>{s.title}</a></li>)}</ol></nav>}
 <div className="prose"><Prose page={page.checks?{...page,contents:true}:page}/>{page.questions&&<section id="feature-questions" className="question-stack"><h2>Common questions</h2><Prose page={{...page,sections:page.questions,type:'faq'}}/></section>}</div></div>
 <RelatedGuides slug={page.slug}/>{page.note&&<p className="fine">{page.note}</p>}
 {!deletion&&page.actions&&<div className="actions">{page.actions.map((link,i)=><Button key={link[0]} link={link} secondary={i>0}/>)}</div>}
 <NextPath slug={page.slug} exclude={page.actions?.map(link=>link[1])}/></div>}
