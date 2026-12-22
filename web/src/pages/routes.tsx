import {Document} from '../layouts/Document';
import {Home,PublicPage} from '../components/Pages';
import {Pricing} from '../components/Pricing';
import {pages} from '../content/pages';
export const routes = [
 {path:'/', entry:<Document path="/"><Home/></Document>},
 {path:'/pricing/', entry:<Document path="/pricing/"><Pricing/></Document>},
 ...pages.map(page=>({path:'/'+page.slug+'/',entry:<Document path={'/'+page.slug+'/'}><PublicPage page={page}/></Document>})),
];
