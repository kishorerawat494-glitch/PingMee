export type LocaleCode = typeof import('./registry').SUPPORTED_LOCALES[number]['code'];
export type LocaleMeta = { code: string; nativeLabel: string; dir: 'ltr' | 'rtl' };
export type MessageKey = keyof typeof import('./locales/en').messages;
export type SiteDictionary = Readonly<Record<MessageKey, string>>;
export type MessageParams = Record<string,string | number>;
