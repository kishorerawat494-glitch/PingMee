import {initLocale} from './i18n/browser';
initLocale();
const pricing = document.querySelector<HTMLElement>('[data-pricing-root]');
if(pricing)void import('./billing/mount').then(({mountPricing})=>mountPricing(pricing)).catch(()=>{/* Keep the static catalog readable. */});
