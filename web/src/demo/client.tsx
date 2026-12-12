import {useEffect,useState} from 'react';import {createRoot} from 'react-dom/client';
import {Icon} from '../assets/icons';import {Phone,Wave} from '../components/Phone';import {scenarios} from './data';
const getIndex=()=>Math.max(0,scenarios.findIndex(s=>s.id===location.hash.slice(1)));
const byTab:Record<string,string>={Home:'family',Tasks:'manual',Speak:'speak',Planner:'planner',Events:'events'};
function Demo(){
 const [selected,setSelected]=useState(getIndex),[step,setStep]=useState(0),[playing,setPlaying]=useState(false);
 const scenario=scenarios[selected], current=scenario.steps[step], last=scenario.steps.length-1;
 useEffect(()=>{const change=()=>{setSelected(getIndex());setStep(0);setPlaying(false)};addEventListener('hashchange',change);return()=>removeEventListener('hashchange',change)},[]);
 useEffect(()=>{if(!playing||step>=last)return;const timer=setTimeout(()=>{setStep(step+1);if(step+1===last)setPlaying(false)},step===0?2300:1900);return()=>clearTimeout(timer)},[playing,step,last,selected]);
 function jump(i:number){setPlaying(false);setSelected(i);setStep(0);history.replaceState(null,'','#'+scenarios[i].id)}
 function move(to:number){setPlaying(false);setStep(Math.min(last,Math.max(0,to)))}
 return <div className="demo-shell"><aside className="demo-panel"><p className="eyebrow"><span/> Choose a walkthrough</p><div className="scenario-list">{scenarios.map((s,i)=><button key={s.id} type="button" aria-pressed={i===selected} onClick={()=>jump(i)}><small>{String(i+1).padStart(2,'0')}</small>{s.title}<Icon name="arrow" size={16}/></button>)}</div><p className="fine">{scenario.summary}</p></aside>
 <section className="demo-stage" aria-label="Interactive sample phone"><Phone active={current.tab} clock={current.mode==='alert'?'8:00':'7:42'} ontab={t=>{const i=scenarios.findIndex(s=>s.id===byTab[t]);if(i>=0)jump(i)}}>
 <div className="demo-phone-view" key={scenario.id+'-'+step}><div className="phone-heading"><small>✦ &nbsp; PINGMEE DEMO</small><strong>{current.title}</strong></div>
 {current.mode==='speak'?<><div className="orb"><Icon name="mic" size={35}/></div><Wave animate={playing}/><div className="bubble">{current.body}</div><span className="phone-footnote">{current.detail}</span></>:<>
 <div className={'demo-status-icon '+current.mode}><Icon name={current.icon} size={36}/></div>
 <div className={'device-card '+(current.mode==='alert'?'alarm':'')}><Icon name={current.icon} size={22}/><div><strong>{current.body}</strong><small>{current.detail}</small></div></div>
 </>}
 {current.primary&&<button className="phone-action" type="button" onClick={()=>move(step+1)}>{current.primary}<Icon name="arrow" size={16}/></button>}</div></Phone>
 <div className="demo-controls" aria-label="Walkthrough controls"><button type="button" onClick={()=>{if(step===last)setStep(0);setPlaying(!playing)}}><Icon name={playing?'pause':'play'} size={17}/>{playing?'Pause':'Play'}</button><button type="button" onClick={()=>move(0)}><Icon name="replay" size={17}/>Replay from start</button><button type="button" disabled={step===0} onClick={()=>move(step-1)}>Back</button><button type="button" disabled={step===last} onClick={()=>move(step+1)}>Next</button></div>
 <p className="step-status" aria-live="polite">Step {step+1} of {last+1} · {current.title}</p></section></div>
}
const root=document.getElementById('demo-root');if(root)createRoot(root).render(<Demo/>);
