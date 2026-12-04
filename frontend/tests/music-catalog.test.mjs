import assert from 'node:assert/strict';
import { test } from 'node:test';
import { mkdtemp, mkdir, writeFile, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import path from 'node:path';
import { pathToFileURL } from 'node:url';
import { readMusicCatalog } from '../musicCatalog.mjs';

// A real PCM WAV lets the test exercise the metadata parser without external encoders.
function wav(seconds) {
  const size = seconds * 8000 * 2, data = Buffer.alloc(44 + size);
  data.write('RIFF'); data.writeUInt32LE(36 + size, 4); data.write('WAVEfmt ', 8);
  data.writeUInt32LE(16, 16); data.writeUInt16LE(1, 20); data.writeUInt16LE(1, 22);
  data.writeUInt32LE(8000, 24); data.writeUInt32LE(16000, 28); data.writeUInt16LE(2, 32); data.writeUInt16LE(16, 34);
  data.write('data', 36); data.writeUInt32LE(size, 40); return data;
}
test('catalog discovers nested mixed-case audio, reads durations and excludes damaged files', async () => {
  const directory = await mkdtemp(path.join(tmpdir(), 'fly-music-'));
  try {
    await mkdir(path.join(directory, 'nested'));
    await writeFile(path.join(directory, 'nested', 'трек #1.WaV'), wav(2));
    await writeFile(path.join(directory, 'a.wav'), wav(1));
    await writeFile(path.join(directory, 'bad.mp3'), 'not audio');
    await writeFile(path.join(directory, 'notes.txt'), 'not music');
    assert.deepEqual(await readMusicCatalog(pathToFileURL(directory + path.sep)), [
      { id: 'a.wav', duration: 1 }, { id: 'nested/трек #1.WaV', duration: 2 },
    ]);
  } finally { await rm(directory, { recursive: true, force: true }); }
});
test('an empty music directory emits an empty catalog', async () => {
  const directory = await mkdtemp(path.join(tmpdir(), 'fly-music-'));
  try { assert.deepEqual(await readMusicCatalog(pathToFileURL(directory + path.sep)), []); }
  finally { await rm(directory, { recursive: true, force: true }); }
});
