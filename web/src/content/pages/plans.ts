import type {Page} from '../schema';
export const plansPage:Page = {
 slug:'plans',type:'plans',eyebrow:'Free and Plus',title:'Start with the reminders you need.',
 description:'See what belongs in PingMee Free and what is being considered for an optional Plus plan.',
 intro:'The core app is for setting and managing everyday reminders. Plus is a future option, not a subscription you can buy today.',
 sections:[
  {title:'What you do not need Plus for',paragraphs:['You should not need a paid plan to set a personal reminder, review your Planner or get a standard alert on a supported Android phone. Online voice still needs an internet connection.']},
  {title:'Which features are planned, not included today?',paragraphs:['Larger Family groups, expanded shared scheduling and a choice of custom announcement voices are being considered for Plus. There is no confirmed release date, price or usage allowance. The website does not take subscription payments.']},
  {title:'What happens to reminders if a paid plan ends?',paragraphs:['The plan is to keep standard reminders working if Plus ends. Premium options may no longer be available, but existing standard alerts should not depend on a paid subscription. Full terms will be published before any paid plan goes on sale.']}
 ],
 actions:[['Explore the app features','/features/'],['Ask about plans','/contact/']]
};
