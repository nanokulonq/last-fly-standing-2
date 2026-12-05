export type Language = 'ru' | 'en';
export const LANGUAGE_KEY: string;
export function getLanguage(): Language;
export function subscribeLanguage(listener: () => void): () => void;
export function setLanguage(language: Language): void;
export function applyDocumentLanguage(): void;
export function t(source: string | TemplateStringsArray, ...values: unknown[]): string;
export function translate(language: Language, source: string | TemplateStringsArray, ...values: unknown[]): string;
export function errorText(message: string): string;
