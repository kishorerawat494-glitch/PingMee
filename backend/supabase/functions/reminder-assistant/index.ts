import {createHandler} from "./core.mjs";
Deno.serve(createHandler({env:name=>Deno.env.get(name)}));
