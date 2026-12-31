// Print a snapshot of stable Bot API IDs after verifying the pack's numbered upload order.
// Read the token only from the backend environment. Never print request URLs or exception bodies.
import { readFile } from 'node:fs/promises';

const catalog = new URL('../telegram-bot/src/main/resources/lfs-emoji.tsv', import.meta.url);
const rows = (await readFile(catalog, 'utf8')).trim().split(/\r?\n/).map(line => line.split('\t'));
async function readSet() {
  if (process.argv[2] === '--stdin') {
    let data = '';
    for await (const chunk of process.stdin.setEncoding('utf8')) data += chunk;
    return JSON.parse(data);
  }
  const token = process.env.TELEGRAM_BOT_TOKEN;
  if (!token || !/^\d+:[\w-]+$/.test(token)) throw new Error();
  const response = await fetch(`https://api.telegram.org/bot${token}/getStickerSet?name=LastFlyStanding`,
    { redirect: 'error', signal: AbortSignal.timeout(15000) });
  if (!response.ok) throw new Error();
  return response.json();
}

try {
  const { result } = await readSet();
  if (result?.sticker_type !== 'custom_emoji' || !result.stickers?.length) throw new Error();
  const ids = [];
  for (const [file, keys] of rows) {
    const sticker = result.stickers[Number(file.slice(0, 2)) - 1];
    if (!sticker) continue;
    if (!/^\d{1,24}$/.test(sticker.custom_emoji_id ?? '')) throw new Error();
    console.error(file, keys, sticker.custom_emoji_id);
    for (const key of keys.split(',')) ids.push(key + '=' + sticker.custom_emoji_id);
  }
  console.log('TELEGRAM_EMOJI_IDS=' + ids.join(','));
} catch {
  console.error('Could not read LastFlyStanding. Check TELEGRAM_BOT_TOKEN, network access and the emoji set.');
  process.exitCode = 1;
}
