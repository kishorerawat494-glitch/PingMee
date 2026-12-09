/* Tools Hub launcher for Calculator, Expense Calculator, Quick Notes, Focus Mode & Habit Tracker */
function openToolsHub(){
 const owner=utilityOwner(),lease=utilitySessionLease();
 const expToday=loadExpenses().filter(x=>x.date===days(0)).length;
 const noteCount=loadFeatureNotes().length;
 const calcIcon='<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="4" y="3" width="16" height="18" rx="3"/><path d="M8 7h8M8 12h2m4 0h2M8 16h2m4 0h2"/></svg>';
 const expIcon='<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M4 7a2 2 0 0 1 2-2h12a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V7Z"/><path d="M16 12h4M7 9h5"/></svg>';
 const noteIcon='<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8Z"/><path d="M14 3v5h5M9 13h6M9 17h4"/></svg>';
 sheetHtml(rcopy('Utilities','उपयोगिताएँ'),`${utilityLegacyNotice()}<div class="tools-hub-grid">
  <button type="button" class="tools-hub-card" id="hubOpenCalc">
   <span class="tools-hub-icon">${calcIcon}</span>
   <div><strong>${esc(rcopy('Calculator & Converter','कैलकुलेटर और कन्वर्टर'))}</strong><small>${esc(rcopy('Math, Currency & Units','गणित, मुद्रा और इकाई'))}</small></div>
  </button>
  <button type="button" class="tools-hub-card" id="hubOpenExpense">
   <span class="tools-hub-icon">${expIcon}</span>
   <div><strong>${esc(rcopy('Expense Calculator','खर्च कैलकुलेटर'))}</strong><small>${esc(tCopy('Today'))}: ${expToday} ${esc(rcopy('transactions','लेनदेन'))}</small></div>
  </button>
  <button type="button" class="tools-hub-card" id="hubOpenHabits">
   <span class="tools-hub-icon">${layoutIcon('plan')}</span>
   <div><strong>${esc(rcopy('Habit & Time Tracker','आदत और समय ट्रैकर'))}</strong><small>${esc(rcopy('Category time from tasks','काम के अनुसार समय'))}</small></div>
  </button>
  <button type="button" class="tools-hub-card" id="hubOpenTimer">
   <span class="tools-hub-icon">${layoutIcon('clock')}</span>
   <div><strong>${esc(rcopy('Focus Mode','फ़ोकस मोड'))}</strong><small>${esc(rcopy('Distraction-free timer','डिस्टर्बेंस-फ्री टाइमर'))}</small></div>
  </button>
  <button type="button" class="tools-hub-card" id="hubOpenNotes">
   <span class="tools-hub-icon">${noteIcon}</span>
   <div><strong>${esc(rcopy('Quick Notes','त्वरित नोट्स'))}</strong><small>${noteCount} ${esc(rcopy('saved notes','सेव नोट्स'))}</small></div>
  </button>
  <button class="tools-hub-card" id="hubSmart"><strong>Smart rescheduling</strong></button><button class="tools-hub-card" id="hubTimeline"><strong>Life Timeline</strong></button><button class="tools-hub-card" id="hubLocale"><strong>Locale &amp; currency</strong></button>
 </div>${!isPreview&&isUtilityCloudId(owner)?`<button type="button" class="btn soft" id="hubArchivedConflicts">${esc(rcopy("Archived reminder conflicts","पुराने रिमाइंडर विवाद"))}</button>`:""}`);
 if($("hubArchivedConflicts"))$("hubArchivedConflicts").onclick=()=>{if(utilityGuard(owner,lease))RemindNative.reviewPersonalArchive?.(lease);};
 const boundOpen=fn=>()=>{if(utilityGuard(owner,lease))fn();};
 $('hubSmart').onclick=boundOpen(openSmartRescheduleTool);$('hubTimeline').onclick=boundOpen(openLifeTimelineTool);$('hubLocale').onclick=boundOpen(openLocaleTool);
 $('hubOpenCalc').onclick=boundOpen(openCalculatorTool);
 $('hubOpenExpense').onclick=boundOpen(openExpenseTool);
 $('hubOpenHabits').onclick=boundOpen(openHabitsTool);
 $('hubOpenTimer').onclick=boundOpen(openTimerTool);
 $('hubOpenNotes').onclick=boundOpen(openNotesTool);
}
