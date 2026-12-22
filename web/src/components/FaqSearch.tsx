import {placeholderKey,textKey,tr} from '../i18n/markup';
export function FaqSearch(){return <div className="faq-search" data-faq-search hidden><label htmlFor="faq-query" {...textKey('faqSearch')}>{tr('faqSearch')}</label><input id="faq-query" type="search" {...placeholderKey('faqPlaceholder')}/><p data-faq-status className="fine" role="status" aria-live="polite"/></div>;}
