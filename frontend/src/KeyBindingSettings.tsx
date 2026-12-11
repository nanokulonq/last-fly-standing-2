import { useRef, useState, useSyncExternalStore, type KeyboardEvent } from 'react';
import { t } from './i18n.mjs';
import { assignBinding, BINDING_ACTIONS, DEFAULT_BINDINGS, getBindings, isBindable, keyLabel, normalizeCode, setBindings,
  subscribeBindings, type BindingAction } from './keyBindings.mjs';

export function useKeyBindings() { return useSyncExternalStore(subscribeBindings, getBindings, getBindings); }

/** Localized display name of the key bound to an action. */
export function useBoundKey(action: BindingAction) { return t(keyLabel(useKeyBindings()[action])); }

const actionLabels: Record<BindingAction, string> = { dash: 'Dash', q: 'First ability', e: 'Second ability' };

export function KeyBindingSettings() {
  const bindings = useKeyBindings();
  const [capturing, setCapturing] = useState<BindingAction | null>(null);
  const [status, setStatus] = useState('');
  // A key captured on keydown must not activate the button again on keyup (Space clicks on release).
  const captured = useRef('');
  const defaults = BINDING_ACTIONS.every(action => bindings[action] === DEFAULT_BINDINGS[action]);
  function capture(action: BindingAction, event: KeyboardEvent<HTMLButtonElement>) {
    if (capturing !== action) return;
    if (event.key === 'Tab') { setCapturing(null); return; }
    event.preventDefault(); event.stopPropagation();
    if (event.repeat) return;
    if (event.code === 'Escape') { setCapturing(null); setStatus(''); return; }
    const code = normalizeCode(event.code);
    if (!isBindable(code)) { setStatus(t('{0} cannot be assigned. Choose another key.', t(keyLabel(code)))); return; }
    captured.current = event.code;
    const next = assignBinding(bindings, action, code);
    const swapped = BINDING_ACTIONS.find(other => other !== action && next[other] !== bindings[other]);
    setBindings(next); setCapturing(null);
    setStatus(swapped ? t('{0} moved to {1}.', t(actionLabels[swapped]), t(keyLabel(next[swapped]))) : '');
  }
  return <section className="key-bindings" aria-labelledby="key-bindings-title">
    <div className="key-bindings-heading"><h3 id="key-bindings-title">{t('Key bindings')}</h3>
      <button type="button" className="text-button" disabled={defaults} onClick={() => { setBindings({ ...DEFAULT_BINDINGS }); setCapturing(null); setStatus(''); }}>{t('Reset to defaults')}</button></div>
    <p>{t('Click a key, then press the new one. Escape cancels. Movement keys, Tab, Ctrl and F3 are reserved.')}</p>
    <ul>{BINDING_ACTIONS.map(action => <li key={action}>
      <span>{t(actionLabels[action])}</span>
      <button type="button" className={`key-binding${capturing === action ? ' key-binding--capturing' : ''}`}
        aria-label={capturing === action ? t('Press a key for {0}', t(actionLabels[action])) : t('{0}: {1}. Change', t(actionLabels[action]), t(keyLabel(bindings[action])))}
        onClick={() => { setCapturing(capturing === action ? null : action); setStatus(''); }}
        onKeyDown={event => capture(action, event)}
        onKeyUp={event => { if (captured.current === event.code) { captured.current = ''; event.preventDefault(); } }} onBlur={() => { if (capturing === action) setCapturing(null); }}>
        {capturing === action ? t('Press a key…') : <kbd>{t(keyLabel(bindings[action]))}</kbd>}
      </button>
    </li>)}</ul>
    <p className="key-bindings-status" role="status">{status}</p>
  </section>;
}
