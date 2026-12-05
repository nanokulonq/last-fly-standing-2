// Mirrors AuthDatabase.username for early feedback; the server remains authoritative.
export const USERNAME_MIN = 2, USERNAME_MAX = 20;

// Controls, surrogates, private/unassigned code points, line separators, format characters other than
// the emoji zero-width joiner, non-ASCII spaces and repeated spaces.
const forbidden = /[\p{Cc}\p{Cs}\p{Co}\p{Cn}\p{Zl}\p{Zp}]|(?!\u200D)\p{Cf}|(?! )\p{Zs}| {2}/u;

/** Display spelling sent to the server: NFC with surrounding whitespace removed. */
export function cleanUsername(value) {
  return value.normalize('NFC').trim();
}

/** Length in Unicode code points, matching the server and SQLite. */
export function usernameLength(value) {
  return [...value].length;
}

export function validUsername(value) {
  const name = cleanUsername(value), length = usernameLength(name);
  return length >= USERNAME_MIN && length <= USERNAME_MAX && !forbidden.test(name);
}
