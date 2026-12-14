import { createMediaHandler } from "./core.mjs";

Deno.serve(createMediaHandler({ env: (name: string) => Deno.env.get(name) }));
