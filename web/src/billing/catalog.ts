export const billingCycles=['monthly','semi_annual','annual'] as const;
export type BillingCycle=typeof billingCycles[number];
export type Plan={plan_id:string;display_key:string;is_paid:boolean;min_members:number;max_members:number;feature_flags:Record<string,unknown>;sort_order:number};
export type Price={price_id:string;plan_id:string;billing_cycle:BillingCycle;duration_months:number;currency:string;amount_minor:number};
export type Catalog={plans:Plan[];prices:Record<BillingCycle,Price[]>;enforcement_enabled:boolean;free_launch_mode:boolean};
export const duration:Record<BillingCycle,number>={monthly:1,semi_annual:6,annual:12};
// This is a display-only fallback reflecting migration 027's launch catalog.
// Entitlements and seat caps are always decided server-side.
export const fallbackCatalog:Catalog={
 plans:[
  {plan_id:'starter_free',display_key:'starter_free',is_paid:false,min_members:1,max_members:1,feature_flags:{},sort_order:10},
  {plan_id:'individual',display_key:'individual',is_paid:true,min_members:1,max_members:1,feature_flags:{},sort_order:20},
  {plan_id:'family',display_key:'family',is_paid:true,min_members:1,max_members:5,feature_flags:{},sort_order:30},
  {plan_id:'mega',display_key:'mega',is_paid:true,min_members:1,max_members:15,feature_flags:{},sort_order:40},
 ],
 prices:{monthly:[],semi_annual:[],annual:[]},enforcement_enabled:false,free_launch_mode:true,
};
const record=(x:unknown):x is Record<string,unknown>=>typeof x==='object'&&x!==null&&!Array.isArray(x);
const integer=(x:unknown):x is number=>typeof x==='number'&&Number.isSafeInteger(x);
const validId=(x:unknown):x is string=>typeof x==='string'&&/^[a-z0-9][a-z0-9_.-]{0,79}$/.test(x);
export function parseCatalog(raw:unknown):Catalog|null {
 if(!record(raw)||!Array.isArray(raw.plans)||raw.plans.length===0||!record(raw.prices)||typeof raw.enforcement_enabled!=='boolean'||typeof raw.free_launch_mode!=='boolean')return null;
 const ids=new Set<string>();
 const plans:Plan[]=[];
 for(const p of raw.plans){
  if(!record(p)||!validId(p.plan_id)||ids.has(p.plan_id)||!validId(p.display_key)||typeof p.is_paid!=='boolean'||!integer(p.min_members)||p.min_members<1||!integer(p.max_members)||p.max_members<p.min_members||!record(p.feature_flags)||!integer(p.sort_order))return null;
  ids.add(p.plan_id);
  plans.push({plan_id:p.plan_id,display_key:p.display_key,is_paid:p.is_paid,min_members:p.min_members,max_members:p.max_members,feature_flags:p.feature_flags,sort_order:p.sort_order});
 }
 const prices:Catalog['prices']={monthly:[],semi_annual:[],annual:[]};
 const priceIds=new Set<string>();
 const priceKeys=new Set<string>();
 for(const cycle of billingCycles){
  const group=raw.prices[cycle];
  if(!Array.isArray(group))return null;
  for(const p of group){
   if(!record(p)||!validId(p.price_id)||priceIds.has(p.price_id)||!validId(p.plan_id)||!ids.has(p.plan_id)||p.billing_cycle!==cycle||p.duration_months!==duration[cycle]||typeof p.currency!=='string'||!/^[A-Z]{3}$/.test(p.currency)||!integer(p.amount_minor)||p.amount_minor<0)return null;
   const key=[p.plan_id,cycle,p.currency].join(':');
   if(priceKeys.has(key))return null;
   priceKeys.add(key);priceIds.add(p.price_id);
   prices[cycle].push({price_id:p.price_id,plan_id:p.plan_id,billing_cycle:cycle,duration_months:duration[cycle],currency:p.currency,amount_minor:p.amount_minor});
  }
 }
 plans.sort((a,b)=>a.sort_order-b.sort_order||a.plan_id.localeCompare(b.plan_id));
 return {plans,prices,enforcement_enabled:raw.enforcement_enabled,free_launch_mode:raw.free_launch_mode};
}
export function priceFor(catalog:Catalog,plan:string,cycle:BillingCycle){
 const available=catalog.prices[cycle].filter(p=>p.plan_id===plan);
 return available.find(p=>p.currency==='INR')??[...available].sort((a,b)=>a.currency.localeCompare(b.currency))[0]??null;
}
export function savings(catalog:Catalog,price:Price){
 if(price.billing_cycle==='monthly')return 0;
 const monthly=catalog.prices.monthly.find(p=>p.plan_id===price.plan_id&&p.currency===price.currency)?.amount_minor??0;
 if(monthly<=0)return 0;
 return Math.max(0,Math.floor((1-(price.amount_minor/monthly)/price.duration_months)*100+1e-8));
}
export function formatPrice(price:Price,locale:string){
 const formatter=new Intl.NumberFormat(locale,{style:'currency',currency:price.currency});
 const digits=formatter.resolvedOptions().maximumFractionDigits??2;
 return formatter.format(price.amount_minor/(10**digits));
}
