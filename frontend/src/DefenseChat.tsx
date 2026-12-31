import { useEffect, useRef, useState, type KeyboardEvent, type RefObject } from 'react';
import { CHAT_LENGTH, CHAT_PAUSE_MS, chatHotkey, recentChat, type ChatScope } from './chatLines.mjs';
import { t } from './i18n.mjs';
import { send } from './store';
import { useChat, type DefenseRoom } from './defense';

/** Match chat above the team map. The log never takes pointer events, so the map below stays playable. */
export function DefenseChat({ room, id, controls }: { room: DefenseRoom; id: number; controls: RefObject<{ blocked: boolean }> }) {
  const lines = useChat(s => s.lines);
  const [open, setOpen] = useState(false);
  const [scope, setScope] = useState<ChatScope>('ALL');
  const [draft, setDraft] = useState('');
  const [, expire] = useState(0);
  const sentAt = useRef(-Infinity);
  const log = useRef<HTMLDivElement>(null);
  const seated = room.players.some(p => p.id === id && p.team >= 0);
  const channel = seated ? scope : 'ALL';

  useEffect(() => {
    function key(event: globalThis.KeyboardEvent) {
      if (controls.current.blocked || !chatHotkey(event)) return;
      // A clicked HUD button keeps focus. Enter belongs to the chat, Space still activates the button.
      event.preventDefault();
      setOpen(true);
    }
    window.addEventListener('keydown', key);
    return () => window.removeEventListener('keydown', key);
  }, [controls]);

  const now = performance.now();
  const shown = open ? lines : recentChat(lines, now);
  const wait = open || !shown.length ? 0 : recentChat.duration - (now - shown[0].at);
  useEffect(() => {
    if (!wait) return;
    const timer = setTimeout(() => expire(n => n + 1), wait + 20);
    return () => clearTimeout(timer);
  }, [wait]);

  function submit() {
    const text = draft.trim();
    if (text) {
      const now = performance.now();
      // Keep the draft when the server would refuse it for coming too soon.
      if (now - sentAt.current < CHAT_PAUSE_MS) return;
      sentAt.current = now;
      send({ type: 'chat', epoch: room.epoch, scope: channel, text });
      setDraft('');
    }
    setOpen(false);
  }
  function toggleScope() { if (seated) setScope(channel === 'ALL' ? 'TEAM' : 'ALL'); }
  function keydown(event: KeyboardEvent<HTMLInputElement>) {
    event.stopPropagation(); // Typed letters are not game shortcuts.
    if (event.nativeEvent.isComposing) return;
    if (event.key === 'Enter') { event.preventDefault(); if (!event.repeat) submit(); }
    else if (event.key === 'Escape') { event.preventDefault(); setOpen(false); }
    else if (event.key === 'Tab') { event.preventDefault(); if (!event.repeat) toggleScope(); }
    else if (event.key === 'ArrowUp' || event.key === 'ArrowDown') {
      event.preventDefault();
      log.current?.scrollBy({ top: event.key === 'ArrowUp' ? -60 : 60 });
    }
  }

  return <>
    <div className="td-chat" data-open={open}>
      <div className="td-chat-log" ref={log} role="log" aria-label={t('Chat')}>
        {!!shown.length && <ul>{shown.map(line => <li key={line.key} data-scope={line.scope}>
          <b>[{line.scope === 'TEAM' ? t('Team') : t('Everyone')}] {line.name}
            {line.scope === 'ALL' && line.team >= 0 && ' · ' + t`Team ${line.team + 1}`}:</b> {line.text}
        </li>)}</ul>}
      </div>
      {open && <div className="td-chat-form" data-scope={channel}>
        <button type="button" disabled={!seated} title={t('Switch channel')} onMouseDown={e => e.preventDefault()} onClick={toggleScope}>
          {channel === 'TEAM' ? t('Team') : t('Everyone')}
        </button>
        <input autoFocus value={draft} maxLength={CHAT_LENGTH} autoComplete="off" enterKeyHint="send"
          aria-label={channel === 'TEAM' ? t('Message your team') : t('Message everyone')}
          placeholder={channel === 'TEAM' ? t('Message your team') : t('Message everyone')}
          onChange={e => setDraft(e.target.value)} onKeyDown={keydown}
          // Clicking the map returns the keyboard to the game. Switching windows keeps the field focused.
          onBlur={e => { if (document.activeElement !== e.currentTarget) setOpen(false); }}/>
        <small>{seated ? t('Enter to send · Tab to switch · Esc to close · ↑↓ history') : t('Enter to send · Esc to close · ↑↓ history')}</small>
      </div>}
    </div>
    <button type="button" className="td-chat-open" aria-expanded={open} onMouseDown={e => e.preventDefault()} onClick={() => setOpen(!open)}>
      <kbd>Enter</kbd>{t('Chat')}
    </button>
  </>;
}
