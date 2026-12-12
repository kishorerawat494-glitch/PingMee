import type {ReactNode} from 'react';

const grip='/media/hero-hand-grip.webp';
export function HeldPhone({children}:{children:ReactNode}) {
 return <div className="held-phone">
  <img className="grip-back" src={grip} width="720" height="587" alt="" decoding="async" draggable={false}/>
  {children}
  <img className="grip-front" src={grip} width="720" height="587" alt="" decoding="async" draggable={false}/>
 </div>;
}
