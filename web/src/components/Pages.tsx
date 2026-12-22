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
import {Copy, ariaKey, textKey, tr} from '../i18n/markup';
export function FeatureGrid({full=false}:{full?:boolean}){return <div className={'feature-grid'+(full?' feature-grid-full':'')}>{(full?features:features.filter(f=>['/speak/','/planner/','/offline/','/family/'].includes(f.link[1]))).map(f=><article className="feature" key={f.title}><div className="feature-icon"><Icon name={f.icon}/></div><h3>{f.title}</h3><p>{f.description}</p><a href={f.link[1]}>{f.link[0]} <Icon name="arrow" size={16}/></a></article>)}</div>}

function SplitReminderExample(){return <section className="split-example" data-split-example aria-labelledby="split-example-title">
 <div className="split-heading"><h2 id="split-example-title" {...textKey('sayOnce')}>{tr('sayOnce')}</h2> <button type="button" className="split-language" data-split-edit-toggle aria-expanded="false" hidden {...textKey('tryEdit')}>{tr('tryEdit')}</button></div>
 <p className="split-quote"><q data-split-quote {...textKey('splitQuote')}>{tr('splitQuote')}</q></p>
 <ol className="split-list">
  <li><Icon name="bell" size={18}/> <div><strong {...textKey('invoice')}>{tr('invoice')}</strong> <small data-split-time>{tr('tomorrowInvoice')}</small></div><label data-split-edit hidden><span className="sr-only" {...textKey('invoiceTime')}>{tr('invoiceTime')}</span><input type="time" defaultValue="10:30"/></label></li>
  <li><Icon name="bell" size={18}/> <div><strong {...textKey('wifi')}>{tr('wifi')}</strong> <small data-split-time>{tr('tomorrowWifi')}</small></div><label data-split-edit hidden><span className="sr-only" {...textKey('wifiTime')}>{tr('wifiTime')}</span><input type="time" defaultValue="20:00"/></label></li>
 </ol>
 <button type="button" className="split-check" data-split-review hidden {...textKey('confirmTimes')}>{tr('confirmTimes')}</button>
 <p className="split-note" data-split-status role="status">{tr('splitNotice')}</p>
 </section>}
const quickAnswers=[['freeQ','freeA'],['devicesQ','devicesA'],['offlineQ','offlineA'],['privateQ','privateA']] as const;
export function Home(){return <div className="story-home">
 <section className="hero wrap home-hero story-hero" aria-labelledby="story-title">
  <div className="hero-copy">
   <p className="story-signature"><span>PingMee</span>{' '}<Copy id="signature"/></p>
   <h1 id="story-title"><Copy id="homeTitleA"/> <em {...textKey('homeTitleB')}>{tr('homeTitleB')}</em></h1>
   <p className="lead" {...textKey('homeLead')}>{tr('homeLead')}</p>
   <HeroLaunch/>
   <p className="launch-trust" {...textKey('homeTrust')}>{tr('homeTrust')}</p>
   <a className="home-guide-link hero-how" href="#home-reminder-flow"><Copy id="seeHow"/> <Icon name="arrow" size={15}/></a>
   <SplitReminderExample/>
  </div>
  <figure className="story-hero-figure"><div className="hero-visual home-hero-visual"><Showcase/></div><figcaption><Copy id="onPhone"/> <Copy id="phoneCaption"/></figcaption></figure>
 </section>
 <section className="pm-motion" data-motion-story aria-labelledby="home-reminder-flow">
  <div className="pm-motion-pin wrap" data-motion-pin>
   <div className="pm-motion-copy">
    <p className="story-kicker" {...textKey('flowKicker')}>{tr('flowKicker')}</p>
    <h2 id="home-reminder-flow" tabIndex={-1} {...textKey('flowTitle')}>{tr('flowTitle')}</h2>
    <ol className="pm-motion-beats">
     <li data-motion-beat data-current><h3 {...textKey('beat1')}>{tr('beat1')}</h3><p {...textKey('beat1Copy')}>{tr('beat1Copy')}</p></li>
     <li data-motion-beat><h3 {...textKey('beat2')}>{tr('beat2')}</h3><p {...textKey('beat2Copy')}>{tr('beat2Copy')}</p></li>
     <li data-motion-beat><h3 {...textKey('beat3')}>{tr('beat3')}</h3><p {...textKey('beat3Copy')}>{tr('beat3Copy')}</p></li>
    </ol>
    <div className="pm-motion-steps" role="group" {...ariaKey('jumpStep')}><button type="button" data-motion-step {...textKey('speak')}>{tr('speak')}</button><button type="button" data-motion-step {...textKey('review')}>{tr('review')}</button><button type="button" data-motion-step {...textKey('alert')}>{tr('alert')}</button></div>
    <p className="pm-motion-note" {...textKey('flowNote')}>{tr('flowNote')}</p>
    <a className="home-guide-link" href="/guide/"><Copy id="setFirst"/> <Icon name="arrow" size={16}/></a>
   </div>
   <div className="pm-motion-stage" data-motion-stage aria-hidden="true"><div className="pm-motion-poster"><b>PingMee</b><p><Copy id="callDad"/><br/><Copy id="tomorrowNine"/></p></div></div>
  </div>
 </section>
 <section className="wrap section home-scenarios story-scenarios" aria-labelledby="home-use-cases">
  <div className="story-section-head"><p className="story-kicker" {...textKey('useKicker')}>{tr('useKicker')}</p><h2 id="home-use-cases" tabIndex={-1} {...textKey('useTitle')}>{tr('useTitle')}</h2></div>
  <ReminderUseCases/>
  <div className="actions"><Button link={[tr('allFeatures'),'/features/']} copyKey="allFeatures" secondary/></div>
 </section>
 <section className="wrap section home-quick-answers" aria-labelledby="home-answers-title">
  <p className="story-kicker" {...textKey('faqKicker')}>{tr('faqKicker')}</p>
  <h2 id="home-answers-title" {...textKey('quickAnswers')}>{tr('quickAnswers')}</h2>
  <div className="home-answers-list">
   {quickAnswers.map(([q,a])=><details key={q}><summary {...textKey(q)}>{tr(q)}</summary><p {...textKey(a)}>{tr(a)}</p></details>)}
  </div>
  <a className="home-guide-link" href="/faq/"><Copy id="allFaq"/> <Icon name="arrow" size={15}/></a>
 </section>
 <section className="wrap section story-final" aria-labelledby="home-first-reminder"><div><h2 id="home-first-reminder" {...textKey('startSmall')}>{tr('startSmall')}</h2><p {...textKey('startSmallCopy')}>{tr('startSmallCopy')}</p></div><div className="launch-final-actions"><LaunchAction/><a className="home-guide-link" href="/guide/" {...textKey('readGuide')}>{tr('readGuide')}</a></div></section>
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
export function PublicPage({page}:{page:Page}){const route=pageFlow[page.slug];const deletion=page.slug==='delete-account';const isContact=page.slug==='contact';return <div data-reading={route?.mode} className={'wrap interior'+(route?' page-flow':'')+(page.slug==='how-it-works'||page.checks?' wide':'')}><div className="page-head"><nav className="bread-trail" {...ariaKey('breadcrumb')}><ol>{crumbs('/'+page.slug+'/').map((item,i,trail)=><li key={item.href}>{i===trail.length-1?<span aria-current="page" {...(isContact?textKey('contactEyebrow'):{})}>{isContact?tr('contactEyebrow'):item.name}</span>:<a href={item.href}>{item.href==='/'?<Copy id="contactHome"/>:item.name}</a>}</li>)}</ol></nav><Eyebrow>{isContact?<Copy id="contactEyebrow"/>:page.eyebrow}</Eyebrow><h1>{isContact?<Copy id="contactHeading"/>:page.title}</h1><p className="lead">{isContact?<Copy id="contactIntro"/>:page.intro??page.description}</p>{page.date&&<p className="fine">Effective {page.date}</p>}</div>
 <ReaderQuick slug={page.slug}/>{deletion&&page.actions&&<div className="actions page-actions">{page.actions.map(link=><Button key={link[0]} link={link}/>)}</div>}{page.slug==='contact'&&<ContactChannels/>}{page.type==='features'&&<div className="feature-catalog"><h2 className="sr-only">Explore the features</h2><p>PingMee is free to use.</p><FeatureGrid full/></div>}{page.example&&<aside className="feature-example"><div className="feature-example-icon"><Icon name="task" size={24}/></div><div><p className="feature-example-label">{page.example.label}</p><h2>{page.example.headline}</h2><p>{page.example.detail}</p></div></aside>}{page.slug==='how-it-works'&&<Walkthrough/>}
 <div data-i18n-base>
 {page.highlights&&<section className="policy-summary" aria-labelledby="policy-summary-title"><h2 id="policy-summary-title">At a glance</h2><ul>{page.highlights.map(point=><li key={point}>{point}</li>)}</ul></section>}
 <div className={page.checks?'feature-reading':'page-layout'+(page.contents?' with-rail':'')}>
 {page.checks?<FeatureRail page={page}/>:page.contents&&page.sections&&<nav className="policy-contents" aria-label="On this page"><h2>On this page</h2><ol>{page.sections.map((s,i)=><li key={s.title}><a href={'#section-'+(i+1)}>{s.title}</a></li>)}</ol></nav>}
 <div className="prose">{page.slug==='faq'&&<FaqSearch/>}<Prose page={page.checks?{...page,contents:true}:page}/>{page.questions&&<section id="feature-questions" className="question-stack"><h2>Common questions</h2><Prose page={{...page,sections:page.questions,type:'faq'}}/></section>}</div></div>
 <RelatedGuides slug={page.slug}/>{page.note&&<p className="fine">{page.note}</p>}
 {!deletion&&page.actions&&<div className="actions">{page.actions.map((link,i)=><Button key={link[0]} link={link} secondary={i>0}/>)}</div>}
 {['features','planner'].includes(page.slug)&&<ProductLaunchBand/>}
 <NextPath slug={page.slug} exclude={page.actions?.map(link=>link[1])}/></div></div>}
