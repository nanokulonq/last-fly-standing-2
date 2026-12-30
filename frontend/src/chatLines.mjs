// Matches TowerDefense.CHAT_LENGTH. The pause leaves a margin over GameServer.CHAT_INTERVAL for network jitter.
export const CHAT_LENGTH = 200;
export const CHAT_PAUSE_MS = 700;
const HISTORY = 100;

/** Adds a line without mutating the previous list and drops the oldest ones beyond the limit. */
export function appendChat(lines, line, now) {
  const key = (lines.at(-1)?.key ?? 0) + 1;
  return [...lines.slice(1 - HISTORY), { ...line, key, at: now }];
}

/** Lines still shown while the chat is closed. */
export function recentChat(lines, now) {
  return lines.filter(line => now - line.at < recentChat.duration).slice(-6);
}
recentChat.duration = 10_000;

/** Enter opens the chat unless another text field or a held key produced it. */
export function chatHotkey(event) {
  return event.key === 'Enter' && !event.repeat && !event.isComposing && !event.defaultPrevented
    && !event.ctrlKey && !event.metaKey && !event.altKey && !event.target?.matches?.('input:not([type=range]), textarea, select');
}
