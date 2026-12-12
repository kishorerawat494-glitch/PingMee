import {Document} from '../layouts/Document';
import {Home,PublicPage} from '../components/Pages';
import {site} from '../content/site';
import {homeDescription} from '../content/seo';
import {pages} from '../content/pages';
export const routes = [
 {path:'/', entry:<Document title={site.name} description={homeDescription} path="/"><Home/></Document>},
 ...pages.map(page=>({path:'/'+page.slug+'/',entry:<Document title={page.title} description={page.description} path={'/'+page.slug+'/'} script={page.type==='demo'}><PublicPage page={page}/></Document>})),
];
