function wsMarketPrefs(){const M=PingMeeMarket,owner=utilityOwner(),locale=(typeof db!=='undefined'&&db.ws08FormatLocale)||((typeof db!=='undefined'&&db.marketRegion)?languageCode+'-'+db.marketRegion:navigator.language)||'en';try{return owner?M.readPrefs(localStorage,owner,locale):M.preferences(locale);}catch{return M.preferences(locale);}}
function wsExpenseTotals(rows,locale=wsMarketPrefs().locale){const M=PingMeeMarket,known=rows.filter(r=>M.rowCurrency(r)),unknown=rows.length-known.length;try{return [...M.totals(known).map(r=>M.money(r.amount,r.currency,locale)),...(unknown?[unknown+' unclassified currency item(s)']:[])].join(' · ')||'—';}catch{return 'Totals unavailable — amount exceeds safe range';}}
function openLocaleTool(){
 const owner=utilityOwner(),lease=utilitySessionLease();if(!utilityGuard(owner,lease))return;
 const M=PingMeeMarket,p=wsMarketPrefs(),t=(en,hi)=>rcopy(en,hi);let old={};
 try{old=JSON.parse(localStorage.getItem('pingmee-ws08:'+owner+':locale')||'{}');}catch{}
 sheetHtml(esc(t('Locale & currency','क्षेत्र और मुद्रा')),LCopy`<form id="wsLocaleForm" class="region-form reschedule-flow">
 <p class="small">${esc(t('Choose regional formats and the default currency for new expenses. Existing amounts are not converted.','क्षेत्रीय फ़ॉर्मैट और नए खर्चों की मुद्रा चुनें। पुराने खर्चों की रकम नहीं बदलेगी।'))}</p>
 <label for="wsLocale">${esc(t('Formatting locale','फ़ॉर्मैट का क्षेत्र'))}<input id="wsLocale" value="${esc(old.locale||'')}" placeholder="${esc(t('Automatic','अपने आप'))} (${esc(p.locale)})" autocomplete="off" spellcheck="false" maxlength="40"></label>
 <label for="wsCurrency">${esc(t('Default currency','डिफ़ॉल्ट मुद्रा'))}<select id="wsCurrency"><option value="">${esc(t('Automatic','अपने आप'))}</option>${M.codes.map(c=>'<option value="'+c+'" '+(c===old.currency?'selected':'')+'>'+c+'</option>').join('')}</select></label>
 <label for="wsHour">${esc(t('Time format','समय का फ़ॉर्मैट'))}<select id="wsHour"><option value="12" ${old.hour12!==false?'selected':''}>${esc(t('12-hour (AM/PM)','12 घंटे (AM/PM)'))}</option><option value="24" ${old.hour12===false?'selected':''}>${esc(t('24-hour','24 घंटे'))}</option></select></label>
 <button type="submit" class="btn art-primary">${esc(t('Save settings','सेटिंग्स सेव करें'))}</button><p id="wsLocaleStatus" role="status"></p>
 </form>`);
 $('wsLocaleForm').onsubmit=e=>{e.preventDefault();if(!utilityGuard(owner,lease))return;try{
  const locale=$('wsLocale').value.trim(),currency=$('wsCurrency').value,hour=$('wsHour').value;
  M.writePrefs(localStorage,owner,utilityOwner,{...(locale?{locale}:{}),...(currency?{currency}:{}),hour12:hour!=='24'});
  render();
  $('wsLocaleStatus').textContent=t('Settings saved.','सेटिंग्स सेव हो गईं।');
 }catch{$('wsLocaleStatus').textContent=t('Check the locale format (for example, en-IN).','क्षेत्र का फ़ॉर्मैट जाँचें, जैसे en-IN।');}};
}

function ws08ClassifyExpense(base,id,patch,owner){
 if(!utilitySameOwner(owner)||!PingMeeMarket.valid(patch.currency_code))return false;
 try{const row=utilityRows(base,owner).find(x=>!x._deleted&&String(x.id)===String(id));if(!row||PingMeeMarket.rowCurrency(row))return false;
 // Never rewrite a persisted mutation nonce or payload that could already have been acknowledged by native sync.
 if(utilityPendingOps(row).length||(!isPreview&&isUtilityCloudId(owner)&&Number(RemindNative.utilityCloudQueueCount?.(owner))!==0))return false;
 return utilityEditRow(base,id,patch,'expense',owner);
 }catch{return false;}
}
