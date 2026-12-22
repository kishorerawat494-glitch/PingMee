const section=document.querySelector('[data-motion-story]'), sticky=document.querySelector('[data-motion-pin]'), host=document.querySelector('[data-motion-stage]');
const buttons=[...section.querySelectorAll('[data-motion-step]')], beats=[...section.querySelectorAll('[data-motion-beat]')];
const preference=matchMedia('(prefers-reduced-motion: reduce)');
let dispose, generation=0;
const normal=()=>{section.classList.remove('is-motion-ready');beats.forEach((el,i)=>el.toggleAttribute('data-current',i===0));};
let stops;
for(const [i,button] of buttons.entries())button.addEventListener('click',()=>{
 if(!stops)return;
 const box=section.getBoundingClientRect();
 window.scrollTo({top:window.scrollY+box.top+stops[i]*(box.height-sticky.getBoundingClientRect().height),behavior:'smooth'});
});
async function sync(){
 const key=++generation;
 dispose?.();dispose=null;normal();
 if(preference.matches)return;
 try{
  const [stage,timeline]=await Promise.all([import('./css-stage.mjs'),import('./scroll-timeline.mjs')]);
  if(key!==generation||preference.matches)return;stops=timeline.storyStops;
  section.classList.add('is-motion-ready');
  dispose=stage.mountCssStage({host,section,sticky,onFallback:normal,onScene(index){
   beats.forEach((el,i)=>el.toggleAttribute('data-current',i===index));
   buttons.forEach((button,i)=>i===index?button.setAttribute('aria-current','step'):button.removeAttribute('aria-current'));
  }});
 }catch{normal();}
}
let entered=false;
const launchWhenNear=new IntersectionObserver(([entry])=>{
 if(!entry.isIntersecting)return;
 launchWhenNear.disconnect();entered=true;sync();
},{rootMargin:'300px'});
launchWhenNear.observe(section);
preference.addEventListener('change',()=>{if(entered)sync();});
