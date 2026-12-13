import type {ReactNode} from 'react';

export function HeldPhone({children}:{children:ReactNode}) {
 return <svg className="held-photo" viewBox="0 42 1122 1312" width="1122" height="1312" aria-label="A hand holding a phone with a PingMee reminder">
  <defs><filter id="held-photo-screen-key" colorInterpolationFilters="sRGB"><feColorMatrix type="matrix" values="1 0 0 0 0  0 1 0 0 0  0 0 1 0 0  4 -7 4 1 0"/></filter></defs>
  <foreignObject x="0" y="0" width="1122" height="1402">
   <div className="held-photo-scene">
    <div className="held-photo-display">{children}</div>
    <img className="held-photo-layer" src="/media/pingmee-held-phone.webp" width="1122" height="1402" alt="" decoding="async" fetchPriority="high" draggable={false}/>
   </div>
  </foreignObject>
 </svg>;
}
