import { createGuestHandler } from "./core.mjs";
Deno.serve(createGuestHandler({env:name=>Deno.env.get(name)}));
