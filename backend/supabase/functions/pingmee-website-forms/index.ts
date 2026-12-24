import { handleForm, supabaseWriter } from './forms.mjs';

const store = supabaseWriter(Deno.env.get('SUPABASE_URL'), Deno.env.get('SUPABASE_SERVICE_ROLE_KEY'));
Deno.serve(request => handleForm(request, store));
