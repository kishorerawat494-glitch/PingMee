export type ProductVideo = { mp4:string; poster?:string; captions?: string; description:string };
// Add approved product footage here. Keep null until a real recording exists.
export function productVideo():ProductVideo|null { return null; }
