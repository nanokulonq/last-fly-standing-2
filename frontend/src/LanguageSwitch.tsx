import { useSyncExternalStore } from 'react';
import { getLanguage, setLanguage, subscribeLanguage, t } from './i18n.mjs';

export function useLanguage() { return useSyncExternalStore(subscribeLanguage, getLanguage, getLanguage); }

export function LanguageSwitch() {
  const language = useLanguage();
  return <div className="language-switch" role="group" aria-label={t('Language')}>
    <button type="button" lang="ru" aria-label="Русский" aria-pressed={language === 'ru'} onClick={() => setLanguage('ru')}>RU</button>
    <span aria-hidden="true">/</span>
    <button type="button" lang="en" aria-label="English" aria-pressed={language === 'en'} onClick={() => setLanguage('en')}>ENG</button>
  </div>;
}
