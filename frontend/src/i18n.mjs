import ru from './locales/ru.mjs';

export const LANGUAGE_KEY = 'fly-language';
const listeners = new Set();
let language = 'ru';
try { if (globalThis.localStorage?.getItem(LANGUAGE_KEY) === 'en') language = 'en'; } catch { /* Storage is optional. */ }

export const getLanguage = () => language;
export function subscribeLanguage(listener) { listeners.add(listener); return () => listeners.delete(listener); }
export function setLanguage(next) {
  if (next !== 'ru' && next !== 'en' || next === language) return;
  language = next;
  try { globalThis.localStorage?.setItem(LANGUAGE_KEY, next); } catch { /* Keep the in-memory preference. */ }
  applyDocumentLanguage();
  for (const listener of listeners) listener();
}
export function applyDocumentLanguage() {
  if (typeof document === 'undefined') return;
  document.documentElement.lang = language;
  const description = document.querySelector('meta[name="description"]');
  description?.setAttribute('content', t('Classic boss battles for 1–10 players or Tower Defense for 1–12 players.'));
}

/** English source keys with positional placeholders; values never become translation keys. */
export function t(source, ...values) { return translate(language, source, ...values); }

/** Translates into a fixed language, for in-world text whose language follows gameplay rather than the interface. */
export function translate(target, source, ...values) {
  const key = typeof source === 'string' ? source : source.reduce((key, part, index) => key + (index ? `{${index - 1}}` : '') + part, '');
  const text = target === 'ru' && Object.hasOwn(ru, key) ? ru[key] : key;
  return text.replace(/\{(\d+)\}/g, (match, index) => index < values.length ? String(values[index]) : match);
}

/** Server errors remain language-neutral on the wire and are translated at presentation. */
export function errorText(message) {
  if (language === 'en' || !message) return message;
  if (Object.hasOwn(ru, message)) return t(message);
  const range = message.match(/^(.+) must be (a whole number )?between (.+) and (.+)\.$/);
  if (range) return t(range[2] ? '{0} must be a whole number between {1} and {2}.' : '{0} must be between {1} and {2}.', t(range[1]), range[3], range[4]);
  const detail = message.match(/^(Unknown settings field or invalid object|Settings must be numbers|Settings must be whole numbers|These encounter settings are fixed|WebGL could not start): (.*)$/s);
  if (detail) return `${t(detail[1])}: ${detail[2]}`;
  const reserved = message.match(/^(.+) is already selected by the maximum number of players\.$/);
  if (reserved) return t('{0} is already selected by the maximum number of players.', t(reserved[1]));
  // Unexpected validation details are technical; keep the user-facing message localized.
  return t('Invalid message or settings.');
}
