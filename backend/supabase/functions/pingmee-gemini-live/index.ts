import { createSessionHandler } from "./core.mjs";

Deno.serve(createSessionHandler({ env: (name: string) => Deno.env.get(name) }));
