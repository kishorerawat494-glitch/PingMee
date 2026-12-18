import {Icon} from '../assets/icons';
import {site,reminderExample} from '../content/site';import {features} from '../content/features';import type {Page} from '../content/schema';
import {Button,Prose,Eyebrow} from './Shared';import {Showcase} from './Showcase';
import {crumbs} from '../content/seo';
import {featureGuides} from '../content/feature-paths';
import {ReminderUseCases} from './ReminderUseCases';
import {ContactChannels} from './ContactChannels';
import {pageFlow} from '../content/flow-navigation';
import {readerCopy} from '../content/reader-copy';
import {HeroLaunch,LaunchAction} from './Launch';
import {FaqSearch} from './FaqSearch';
export function FeatureGrid({full=false}:{full?:boolean}){return <div className={'feature-grid'+(full?' feature-grid-full':'')}>{(full?features:features.filter(f=>['/speak/','/planner/','/offline/','/family/'].includes(f.link[1]))).map(f=><article className="feature" key={f.title}><div className="feature-icon"><Icon name={f.icon}/></div><h3>{f.title}</h3><p>{f.description}</p><a href={f.link[1]}>{f.link[0]} <Icon name="arrow" size={16}/></a></article>)}</div>}
function SplitReminderExample(){return <section className="split-example" data-split-example aria-labelledby="split-example-title">
 <div className="split-heading"><h2 id="split-example-title">Say it once</h2> <button type="button" className="split-language" data-split-language aria-pressed="false" hidden>Try Hinglish</button></div>
 <p className="split-quote"><q data-split-english>Tomorrow, send the invoice at 10:30 am and pay the Wi-Fi bill at 8 pm.</q><q lang="hi-Latn" data-split-hinglish hidden>Kal subah 10:30 baje invoice bhejna hai aur raat 8 baje Wi-Fi bill bharna hai.</q></p>
 <ol className="split-list">
  <li><Icon name="bell" size={18}/> <div><strong>Send the invoice</strong> <small data-split-time>Tomorrow · 10:30 AM</small></div><label data-split-edit hidden><span className="sr-only">Invoice time</span><input type="time" defaultValue="10:30"/></label></li>
  <li><Icon name="bell" size={18}/> <div><strong>Pay the Wi-Fi bill</strong> <small data-split-time>Tomorrow · 8:00 PM</small></div><label data-split-edit hidden><span className="sr-only">Wi-Fi bill time</span><input type="time" defaultValue="20:00"/></label></li>
 </ol>
 <button type="button" className="split-check" data-split-review hidden>Confirm example times</button>
 <p className="split-note" data-split-status role="status">Interactive preview: it doesn’t use your microphone or set real alarms.</p>
 </section>}
export function Home(){return <div className="story-home">
 <section className="hero wrap home-hero story-hero" aria-labelledby="story-title">
  <div className="hero-copy">
   <p className="story-signature"><span>PingMee</span>{' '}<span>Your Personal Reminder</span></p>
   <h1 id="story-title">One sentence. <em>Two reminders.</em></h1>
   <p className="lead">Send the invoice in the morning. Pay the Wi-Fi bill after dinner. Say both together, then check the time for each reminder before you save.</p>
   <HeroLaunch/>
   <p className="launch-trust">Free for Android · Works in English &amp; Hinglish · Personal tasks stay private</p>
   <a className="home-guide-link hero-how" href="#home-reminder-flow">See how it works <Icon name="arrow" size={15}/></a>
   <SplitReminderExample/>
  </div>
  <figure className="story-hero-figure"><div className="hero-visual home-hero-visual"><Showcase/></div><figcaption><span>On the phone</span> Two reminders from one request</figcaption></figure>
 </section>
 <section className="wrap section home-journey story-journey" aria-labelledby="home-reminder-flow">
  <div className="story-section-head"><p className="story-kicker">ONE REMINDER, START TO FINISH</p><h2 id="home-reminder-flow" tabIndex={-1}>Get it out of your head.<br/>Put it on your day.</h2></div>
  <ol className="story-timeline">
   <li><span className="story-step-icon"><Icon name="mic" size={22}/></span><div><h3>Say it or type it</h3><p><q>{reminderExample.request}</q></p></div></li>
   <li><span className="story-step-icon"><Icon name="calendar" size={22}/></span><div><h3>Check what PingMee picked up</h3><p>Call Alex, tomorrow at 6 pm. Fix the wording or time if it isn’t right.</p></div></li>
   <li><span className="story-step-icon"><Icon name="bell" size={22}/></span><div><h3>Save and check the alert</h3><p>Save as a quiet task, or turn on an alert when timing matters.</p></div></li>
  </ol>
  <a className="home-guide-link story-journey-link" href="/how-it-works/#speak">Follow the steps in the app <Icon name="arrow" size={16}/></a>
 </section>
 <section className="wrap section home-scenarios story-scenarios" aria-labelledby="home-use-cases">
  <div className="story-section-head"><p className="story-kicker">WHEN A REMINDER HELPS</p><h2 id="home-use-cases" tabIndex={-1}>A reminder for what matters next.</h2></div>
  <ReminderUseCases/>
  <div className="actions"><Button link={['Explore all features','/features/']} secondary/></div>
 </section>
 <section className="wrap section home-quick-answers" aria-labelledby="home-answers-title">
  <p className="story-kicker">A FEW THINGS TO KNOW</p>
  <h2 id="home-answers-title">Quick answers</h2>
  <div className="home-answers-list">
   <details><summary>Is PingMee free to use?</summary><p>Yes. PingMee is free to use.</p></details>
   <details><summary>Is PingMee available on Android and iPhone?</summary><p>PingMee is built for Android. There’s no iPhone version.</p></details>
   <details><summary>Do reminders work without internet?</summary><p>Alerts already scheduled on your Android phone can work offline when the phone is on and alerts are enabled. Voice processing and Family sync need an internet connection.</p></details>
   <details><summary>Can my family see my personal tasks?</summary><p>No. Family members see the reminders you choose to share, not your personal tasks.</p></details>
  </div>
  <a className="home-guide-link" href="/faq/">Read all FAQs <Icon name="arrow" size={15}/></a>
 </section>
 <section className="wrap section story-final" aria-labelledby="home-first-reminder"><div><h2 id="home-first-reminder">Start with something small.</h2><p>Pick one thing you’d rather not keep in your head. The setup guide walks you from the first task to your first alert.</p></div><div className="launch-final-actions"><LaunchAction/><a className="home-guide-link" href="/guide/">Read the setup guide</a></div></section>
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
function ProductLaunchBand(){return <>
 <p className="fine product-help-link"><a href="/help/">Having trouble with alerts or sync? Visit the Help Center <span aria-hidden="true">→</span></a></p>
 <section className="product-launch-band" aria-labelledby="product-launch-title"><h2 id="product-launch-title">Ready to try PingMee on Android?</h2><LaunchAction/></section>
 </>}
function ReaderQuick({slug}:{slug:string}){
 const items=readerCopy[slug]?.quick;if(!items?.length)return null;
 return <nav className="reader-shortcuts" aria-label="Start with what went wrong"><ul>{items.map(([label,[action,href]])=><li key={label}><a href={href}><strong>{label}</strong><span>{action}<Icon name="arrow" size={15}/></span></a></li>)}</ul></nav>;
}
export function PublicPage({page}:{page:Page}){const route=pageFlow[page.slug];const deletion=page.slug==='delete-account';return <div data-reading={route?.mode} className={'wrap interior'+(route?' page-flow':'')+(page.slug==='how-it-works'||page.checks?' wide':'')}><div className="page-head"><nav className="bread-trail" aria-label="Breadcrumb"><ol>{crumbs('/'+page.slug+'/').map((item,i,trail)=><li key={item.href}>{i===trail.length-1?<span aria-current="page">{item.name}</span>:<a href={item.href}>{item.name}</a>}</li>)}</ol></nav><Eyebrow>{page.eyebrow}</Eyebrow><h1>{page.title}</h1><p className="lead">{page.intro??page.description}</p>{page.date&&<p className="fine">Effective {page.date}</p>}</div>
 <ReaderQuick slug={page.slug}/>{deletion&&page.actions&&<div className="actions page-actions">{page.actions.map(link=><Button key={link[0]} link={link}/>)}</div>}{page.slug==='contact'&&<ContactChannels/>}{page.type==='features'&&<div className="feature-catalog"><h2 className="sr-only">Explore the features</h2><p>PingMee is free to use.</p><FeatureGrid full/></div>}{page.example&&<aside className="feature-example"><div className="feature-example-icon"><Icon name="task" size={24}/></div><div><p className="feature-example-label">{page.example.label}</p><h2>{page.example.headline}</h2><p>{page.example.detail}</p></div></aside>}{page.slug==='how-it-works'&&<Walkthrough/>}
 {page.highlights&&<section className="policy-summary" aria-labelledby="policy-summary-title"><h2 id="policy-summary-title">At a glance</h2><ul>{page.highlights.map(point=><li key={point}>{point}</li>)}</ul></section>}
 <div className={page.checks?'feature-reading':'page-layout'+(page.contents?' with-rail':'')}>
 {page.checks?<FeatureRail page={page}/>:page.contents&&page.sections&&<nav className="policy-contents" aria-label="On this page"><h2>On this page</h2><ol>{page.sections.map((s,i)=><li key={s.title}><a href={'#section-'+(i+1)}>{s.title}</a></li>)}</ol></nav>}
 <div className="prose">{page.slug==='faq'&&<FaqSearch/>}<Prose page={page.checks?{...page,contents:true}:page}/>{page.questions&&<section id="feature-questions" className="question-stack"><h2>Common questions</h2><Prose page={{...page,sections:page.questions,type:'faq'}}/></section>}</div></div>
 <RelatedGuides slug={page.slug}/>{page.note&&<p className="fine">{page.note}</p>}
 {!deletion&&page.actions&&<div className="actions">{page.actions.map((link,i)=><Button key={link[0]} link={link} secondary={i>0}/>)}</div>}
 {['features','planner'].includes(page.slug)&&<ProductLaunchBand/>}
 <NextPath slug={page.slug} exclude={page.actions?.map(link=>link[1])}/></div>}
