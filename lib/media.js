/* Audio/video transcription helper built on the Cloudflare Workers AI
   binding (never exposes the model or provider to clients). The client
   downsampled the media to 16 kHz mono WAV before upload, so the bytes are
   already in a format the transcriber accepts. Falls soft when the binding
   is missing so local/dev environments still work. */
'use strict';

function env() {
  try { return globalThis.__SK_ENV__ || {}; } catch { return {}; }
}

function aiBinding() {
  const e = env();
  return e.AI && typeof e.AI.run === 'function' ? e.AI : null;
}

const MAX_AUDIO_BYTES = 30 * 1024 * 1024;

/* Returns { text } or throws a user-safe error (no provider details). */
async function transcribeWav(bytes) {
  if (!bytes || !bytes.length) throw Object.assign(new Error('No audio to transcribe'), { status: 400 });
  if (bytes.length > MAX_AUDIO_BYTES) throw Object.assign(new Error('Recording is too long to transcribe'), { status: 413 });
  const binding = aiBinding();
  if (!binding) throw Object.assign(new Error('Transcription is not available right now'), { status: 503 });
  try {
    const input = bytes instanceof Uint8Array ? [...bytes] : bytes;
    const result = await binding.run('@cf/openai/whisper', { audio: input, task: 'transcribe' });
    const text = String((result && (result.text || result.transcription)) || '').trim();
    if (!text) throw new Error('empty');
    return { text };
  } catch (e) {
    if (e && e.status) throw e;
    throw Object.assign(new Error('Could not transcribe this recording'), { status: 502 });
  }
}

module.exports = { transcribeWav };
