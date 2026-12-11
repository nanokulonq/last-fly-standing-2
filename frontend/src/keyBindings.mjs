// Per-browser key bindings for dash and class abilities. Bindings use physical KeyboardEvent.code values;
// left/right modifier keys are merged so either side triggers the action. Storage is optional.
export const KEY_BINDINGS_KEY = 'fly-key-bindings';
export const BINDING_ACTIONS = Object.freeze(['dash', 'q', 'e']);
export const DEFAULT_BINDINGS = Object.freeze({ dash: 'Shift', q: 'KeyQ', e: 'KeyE' });

// Movement, diagnostics, focus navigation, OS/lock keys and Control (Ctrl+W cannot be intercepted) cannot be rebound.
export const MOVEMENT_CODES = Object.freeze(['KeyW', 'KeyA', 'KeyS', 'KeyD', 'ArrowUp', 'ArrowDown', 'ArrowLeft', 'ArrowRight']);
const RESERVED = new Set([...MOVEMENT_CODES, 'F3', 'Escape', 'Tab', 'Control', 'Meta', 'ContextMenu', 'CapsLock', 'NumLock', 'ScrollLock', 'Pause', 'PrintScreen']);
const MODIFIERS = { ShiftLeft: 'Shift', ShiftRight: 'Shift', ControlLeft: 'Control', ControlRight: 'Control',
  AltLeft: 'Alt', AltRight: 'Alt', MetaLeft: 'Meta', MetaRight: 'Meta', OSLeft: 'Meta', OSRight: 'Meta' };

export const normalizeCode = code => MODIFIERS[code] ?? code;

export function isReserved(code) { return RESERVED.has(normalizeCode(code)); }

export function isBindable(code) {
  return typeof code === 'string' && /^[A-Za-z][A-Za-z0-9]*$/.test(code) && code !== 'Unidentified' && !isReserved(code);
}

function valid(bindings) {
  if (!bindings || typeof bindings !== 'object') return false;
  const codes = BINDING_ACTIONS.map(action => bindings[action]);
  return codes.every(code => isBindable(code) && normalizeCode(code) === code) && new Set(codes).size === codes.length;
}

export function loadBindings(storage = globalThis.localStorage) {
  try {
    const stored = storage?.getItem(KEY_BINDINGS_KEY);
    if (stored) {
      const parsed = JSON.parse(stored), bindings = { ...DEFAULT_BINDINGS };
      for (const action of BINDING_ACTIONS) if (typeof parsed?.[action] === 'string') bindings[action] = parsed[action];
      if (valid(bindings)) return bindings;
    }
  } catch { /* Fall back to defaults. */ }
  return { ...DEFAULT_BINDINGS };
}

export function saveBindings(bindings, storage = globalThis.localStorage) {
  try { storage?.setItem(KEY_BINDINGS_KEY, JSON.stringify(bindings)); } catch { /* Keep the in-memory preference. */ }
}

/** Returns new bindings with the key assigned; an action already using it takes the previous key (swap). */
export function assignBinding(bindings, action, code) {
  const key = normalizeCode(code);
  if (!BINDING_ACTIONS.includes(action) || !isBindable(key)) return bindings;
  const next = { ...bindings }, other = BINDING_ACTIONS.find(name => name !== action && next[name] === key);
  if (other) next[other] = bindings[action];
  next[action] = key;
  return next;
}

export function actionForCode(bindings, code) {
  const key = normalizeCode(code);
  return BINDING_ACTIONS.find(action => bindings[action] === key);
}

const NAMED = { Space: 'Space', Backquote: '`', Minus: '-', Equal: '=', BracketLeft: '[', BracketRight: ']', Backslash: '\\',
  Semicolon: ';', Quote: "'", Comma: ',', Period: '.', Slash: '/', Enter: 'Enter', Backspace: 'Backspace',
  NumpadAdd: 'Num +', NumpadSubtract: 'Num −', NumpadMultiply: 'Num *', NumpadDivide: 'Num /', NumpadDecimal: 'Num .', NumpadEnter: 'Num Enter',
  IntlBackslash: '\\', PageUp: 'PgUp', PageDown: 'PgDn', Insert: 'Ins', Delete: 'Del' };

/** Short English key name; callers translate it for display. */
export function keyLabel(code) {
  if (NAMED[code]) return NAMED[code];
  const match = code.match(/^(?:Key|Digit)(.)$/) ?? code.match(/^Numpad(\d)$/);
  if (match) return code.startsWith('Numpad') ? `Num ${match[1]}` : match[1];
  return code;
}

let current = loadBindings();
const listeners = new Set();
export const getBindings = () => current;
export function subscribeBindings(listener) { listeners.add(listener); return () => { listeners.delete(listener); }; }
export function setBindings(next, storage = globalThis.localStorage) {
  if (!valid(next)) return;
  current = { ...next };
  saveBindings(current, storage);
  for (const listener of listeners) listener();
}
