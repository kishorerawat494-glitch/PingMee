// Deploy this slug only. The legacy hosted slug still serves installed Build 105.
import { createSessionHandler } from "../pingmee-gemini-live/core.mjs";
import { liveQuota } from "../pingmee-gemini-live/quota.mjs";

const env = (name: string) => Deno.env.get(name);

Deno.serve(createSessionHandler({ env, allowBlocking: true, quota: liveQuota(env) }));
