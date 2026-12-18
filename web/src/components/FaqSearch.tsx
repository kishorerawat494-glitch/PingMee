export function FaqSearch() {
 return <search className="faq-search" data-faq-search hidden>
  <label htmlFor="faq-query">Search questions</label>
  <input id="faq-query" type="search" placeholder="Search questions about alerts, family, offline mode..." aria-describedby="faq-search-hint" autoComplete="off"/>
  <p id="faq-search-hint" className="sr-only">The list updates as you type. Clear the field to show all questions.</p>
  <p className="faq-search-status" aria-live="polite" aria-atomic="true" data-faq-status/>
 </search>;
}
