function plannerHead(){
 return `<header class="planner-head"><h2>${esc(tCopy('Planner'))}</h2>${plannerMode==='week'?`<button type="button" class="btn soft" id="weekToday">${esc(tCopy('Today'))}</button>`:''}</header>${plannerModes()}`;
}
function planPage(){
 const {a,b}=weekRange(),today=days(0);
 if(planDay<a||planDay>b)planDay=weekOffset===0?today:a;
 const week=tasks.filter(t=>t.date>=a&&t.date<=b);
 const due=events.map((e,i)=>({e,i,day:eventDate(e)})).filter(x=>x.day>=a&&x.day<=b);
 const dayEvents=due.filter(x=>x.day===planDay).sort((x,y)=>String(x.e.time).localeCompare(String(y.e.time)));
 const list=week.filter(t=>t.date===planDay), pending=list.filter(t=>!t.done).length;
 const back=isRtl()?'next':'back',forward=isRtl()?'back':'next', numbers=new Intl.NumberFormat(displayLocale());
 return `<section class="planner-refresh">${plannerHead()}
 <section class="week-panel planner-week" aria-label="${esc(rcopy('Weekly calendar','साप्ताहिक कैलेंडर'))}">
 <div class="week-controls"><button type="button" class="iconbtn" data-week-step="-1" aria-label="${esc(rcopy('Previous week','पिछला हफ़्ता'))}" ${weekOffset<=-52?'disabled':''}>${layoutIcon(back)}</button>
 <h3>${esc(shortDate(a)+' – '+shortDate(b))}</h3><button type="button" class="iconbtn" data-week-step="1" aria-label="${esc(rcopy('Next week','अगला हफ़्ता'))}" ${weekOffset>=52?'disabled':''}>${layoutIcon(forward)}</button></div>
 <div class="weekstrip" role="group" aria-label="${esc(rcopy('Select a day','दिन चुनें'))}">${Array.from({length:7},(_,i)=>{
  const k=shiftDate(a,i), d=parseDate(k), count=week.filter(t=>t.date===k&&!t.done).length;
  const hasEvent=due.some(x=>x.day===k), badge=count?numbers.format(count):'';
  return `<button type="button" data-plan-day="${k}" aria-label="${esc(dateLabel(k)+(count?', '+badge+' '+rcopy('pending','बाकी'):'')+(hasEvent?', '+tCopy('Events'):''))}" aria-pressed="${k===planDay}" ${k===today?'data-today aria-current="date"':''}>
  <span>${esc(fmt(d,{weekday:'short'}))}</span><strong>${esc(fmt(d,{day:'numeric'}))}</strong><span class="day-count" aria-hidden="true">${badge}${hasEvent?'<i class="planner-event-dot"></i>':''}</span></button>`;
 }).join('')}</div>
 </section>
 <section class="planner-selected" aria-labelledby="selectedPlanDay">
 <header class="planner-day-head"><div><h3 id="selectedPlanDay">${esc(planDay===today?tCopy('Today'):fmt(parseDate(planDay),{weekday:'long'}))}</h3><p>${esc(dateLabel(planDay))}</p></div>
 ${planDay>=today?`<button type="button" class="btn art-primary" data-add-date="${planDay}">${layoutIcon('plus')}${esc(tCopy('Add task'))}</button>`:''}</header>
 ${list.length?refTaskCards(list):`<p class="planner-empty">${layoutIcon('plan')}${esc(tCopy('No tasks for this day.'))}</p>`}
 ${pending?`<button type="button" class="btn soft planner-review" data-day="${planDay}">${esc(tCopy('Review'))}</button>`:''}
 ${dayEvents.length?`<section class="planner-day-events"><h4>${esc(tCopy('Events'))}</h4>${dayEvents.map(({e,i})=>`<button type="button" class="planner-event" data-event-index="${i}">${artTile('events')}<strong dir="auto">${esc(e.title)}</strong><time>${esc(timeLabel(e.time))}</time></button>`).join('')}</section>`:''}
 </section></section>`;
}

function showDay(day){
 const list=sorted(tasks.filter(x=>x.date===day&&!x.done));
 openSheet(()=>{deck={day,list,history:[]};renderDeck()});
}
