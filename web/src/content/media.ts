export type ProductVideo = { mp4:string; poster?:string; captions?: string; description:string };
// Add approved product footage here. Keep null until a real recording exists.
export function productVideo():ProductVideo|null { return null; }

export type HomeProof =
 | { kind:'image'; src:string; alt:string; width:number; height:number }
 | { kind:'video'; src:string; poster?:string; label:string; orientation:'portrait'|'landscape' };
// Put an approved Android capture under public/media, then set this function's return value.
export function homeProof():HomeProof|null { return null; }
