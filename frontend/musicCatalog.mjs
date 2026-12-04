import { readdir } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { parseFile } from 'music-metadata';

/** Read durations at build time; runtime playback never scans or decodes files on the server. */
export async function readMusicCatalog(root = new URL('../music/', import.meta.url)) {
  const tracks = [];
  async function visit(directory, prefix = '') {
    for (const entry of await readdir(directory, { withFileTypes: true })) {
      const id = prefix + entry.name;
      const url = new URL(encodeURIComponent(entry.name) + (entry.isDirectory() ? '/' : ''), directory);
      if (entry.isDirectory()) await visit(url, id + '/');
      else if (entry.isFile() && /\.(mp3|ogg|oga|opus|wav|webm|flac|m4a|aac)$/i.test(entry.name)) {
        try {
          const { format } = await parseFile(fileURLToPath(url), { duration: true, skipCovers: true });
          if (!Number.isFinite(format.duration) || format.duration <= 0) throw new Error('Unknown duration');
          tracks.push({ id, duration: format.duration });
        } catch { console.warn(`Skipping unreadable music: ${id}`); }
      }
    }
  }
  await visit(root);
  return tracks.sort((a, b) => a.id < b.id ? -1 : a.id > b.id ? 1 : 0);
}

export function musicCatalogPlugin() {
  return {
    name: 'music-catalog',
    async generateBundle() {
      this.emitFile({ type: 'asset', fileName: 'music-catalog.json', source: JSON.stringify(await readMusicCatalog()) });
    },
  };
}
