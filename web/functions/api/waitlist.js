import { handleForm } from '../../server/forms.mjs';

export function onRequest(context) {
  return handleForm(context, 'waitlist');
}
