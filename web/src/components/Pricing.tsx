import {billingCycles, fallbackCatalog, formatPrice, priceFor, savings, type BillingCycle, type Catalog} from '../billing/catalog';
import {DEFAULT_LOCALE, getDictionary, message} from '../i18n/registry';
import type {MessageKey} from '../i18n/types';

const nameKeys:Record<string,MessageKey>={starter_free:'starter_free',individual:'individual',family:'familyPlan',mega:'mega'};
const periodKeys={monthly:'periodMonthly',semi_annual:'periodSemi',annual:'periodAnnual'} as const;
export type AuthState={ signedIn:boolean;pending:boolean;failed?:boolean; toggle:()=>void };
export function PricingView({catalog=fallbackCatalog, locale=DEFAULT_LOCALE,cycle='monthly',onCycle,account}:{
 catalog?:Catalog;locale?:string;cycle?:BillingCycle;onCycle?:(cycle:BillingCycle)=>void;account?:AuthState
}){
 const t=getDictionary(locale);
 const msg=(key:MessageKey,params:Record<string,string|number>)=>message(key,params,locale);
 const free=!catalog.enforcement_enabled;
 const launch=free&&catalog.free_launch_mode;
 return <section className="wrap interior pricing" aria-labelledby="pricing-title">
  <div className="page-head">
   <nav className="bread-trail" aria-label={t.breadcrumb}><ol><li><a href="/">{t.contactHome}</a></li><li><span aria-current="page">{t.pricing}</span></li></ol></nav>
   <p className="eyebrow"><span/>{t.pricing}</p>
   <h1 id="pricing-title">{t.pricingTitle}</h1>
   <p className="lead">{t.pricingLead}</p>
  </div>
  <section className="pricing-banner" aria-labelledby="pricing-status-title">
   {launch&&<p className="story-kicker">{t.freeBadge}</p>}
   <h2 id="pricing-status-title">{launch?t.freeTitle:free?t.openTitle:t.enforcedTitle}</h2>
   <p>{launch?t.freeCopy:free?t.openCopy:t.enforcedCopy}</p>
  </section>
  <fieldset className="pricing-cycle" disabled={!onCycle}><legend>{t.billingCycle}</legend>
   {billingCycles.map(key=><label key={key} aria-current={cycle===key?'true':undefined}><input type="radio" name="billing-cycle" value={key} checked={cycle===key} onChange={()=>onCycle?.(key)}/>{t[key]}</label>)}
  </fieldset>
  <div className="pricing-grid">
   {catalog.plans.map(plan=>{
    const key=Object.hasOwn(nameKeys,plan.display_key)?nameKeys[plan.display_key]:undefined;
    const price=priceFor(catalog,plan.plan_id,cycle);
    const save=price?savings(catalog,price):0;
    const n=new Intl.NumberFormat(locale).format(plan.max_members);
    const sharing=plan.max_members>1;
    return <article className="pricing-card" key={plan.plan_id} data-plan={plan.plan_id}>
     <h2>{key?t[key]:plan.display_key.replaceAll(/[_-]/g,' ')}</h2>
     <p className="pricing-price">{!plan.is_paid?t.free:price?msg('pricePerCycle',{money:formatPrice(price,locale),period:t[periodKeys[cycle]]}):t.unpriced}</p>
     {save>0&&<p className="pricing-save">{msg('pricingSavings',{percent:new Intl.NumberFormat(locale,{style:'percent'}).format(save/100)})}</p>}
     <p className="pricing-seat">{msg(sharing?'memberCap':'memberCount',{count:n})}</p>
     <p>{sharing?t.sharedPlanCopy:plan.is_paid?t.paidPlanCopy:t.freePlanCopy}</p>
    </article>;
   })}
  </div>
  <section className="paper pricing-shared" aria-labelledby="pricing-shared-title">
   <h2 id="pricing-shared-title">{t.sharedTitle}</h2><p>{t.sharedCopy}</p>
  </section>
  {account&&<section className="paper pricing-account">
   <p role="status">{account.failed?t.authFail:account.signedIn?t.signedIn:t.signedOut}</p>
   <button className="button secondary" type="button" disabled={account.pending} onClick={account.toggle}>{account.signedIn?t.signOut:t.signIn}</button>
  </section>}
  <p className="pricing-contact">{t.pricingQuestions} <a href="/contact/">{t.pricingContact}</a></p>
 </section>;
}
export function Pricing(){return <div data-pricing-root><PricingView/></div>;}
