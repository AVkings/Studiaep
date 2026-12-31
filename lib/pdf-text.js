/* Minimal dependency-free PDF text extractor for the AI attachment pipeline.
   Works on text-based PDFs: finds content streams (FlateDecode or plain),
   decompresses with the platform DecompressionStream, then pulls the strings
   out of Tj / TJ / ' / " text operators. Scanned/image PDFs have no text to
   extract — callers detect that via the short result and tell the user.
   Best-effort by design; never throws (returns what it can). */
'use strict';

const MAX_STREAMS = 400;
const MAX_TEXT_CHARS = 200_000;

function u8ToLatin1(bytes) {
  let s = '';
  const chunk = 0x8000;
  for (let i = 0; i < bytes.length; i += chunk) {
    s += String.fromCharCode.apply(null, bytes.subarray(i, Math.min(i + chunk, bytes.length)));
  }
  return s;
}

async function inflate(bytes) {
  if (typeof DecompressionStream === 'undefined') return null;
  try {
    const stream = new Blob([bytes]).stream().pipeThrough(new DecompressionStream('deflate'));
    const buf = await new Response(stream).arrayBuffer();
    return new Uint8Array(buf);
  } catch {
    return null;
  }
}

/* Find `stream`/`endstream` spans along with their preceding dictionary so we
   know whether the payload is Flate-encoded. */
function streamSpans(latin1) {
  const spans = [];
  const re = /stream\r?\n?/g;
  let m;
  while ((m = re.exec(latin1)) && spans.length < MAX_STREAMS) {
    const start = m.index + m[0].length;
    const end = latin1.indexOf('endstream', start);
    if (end < 0) break;
    const dictStart = Math.max(0, m.index - 1200);
    const dict = latin1.slice(dictStart, m.index);
    const isFlate = /\/FlateDecode/.test(dict);
    const looksContent = /BT|Tf|Tj|TJ/.test(dict) === false; // decided after inflate
    spans.push({ start, end, isFlate, dict });
    re.lastIndex = end;
  }
  return spans;
}

/* Decode one PDF literal string body (already sliced between parentheses). */
function decodePdfString(raw) {
  let out = '';
  for (let i = 0; i < raw.length; i++) {
    const c = raw.charAt(i);
    if (c !== '\\') { out += c; continue; }
    const n = raw.charAt(++i);
    if (n === 'n') out += '\n';
    else if (n === 'r') out += '\n';
    else if (n === 't') out += '\t';
    else if (n === 'b' || n === 'f') out += ' ';
    else if (n >= '0' && n <= '7') {
      let oct = n;
      while (oct.length < 3 && raw.charAt(i + 1) >= '0' && raw.charAt(i + 1) <= '7') oct += raw.charAt(++i);
      out += String.fromCharCode(parseInt(oct, 8) & 0xff);
    } else out += n;
  }
  return out;
}

/* Extract text from one decoded content stream. */
function textFromContent(content) {
  let out = '';
  const re = /\((?:\\.|[^\\()])*\)\s*(Tj|TJ|'|")|\[(?:[^\][]|\\.)*\]\s*TJ|(?:T\*|Td|TD|ET|TL)\b/g;
  let m;
  while ((m = re.exec(content)) && out.length < MAX_TEXT_CHARS) {
    const token = m[0];
    if (/^(T\*|Td|TD|ET|TL)/.test(token)) { out += '\n'; continue; }
    const strings = token.match(/\((?:\\.|[^\\()])*\)/g) || [];
    for (const s of strings) {
      out += decodePdfString(s.slice(1, -1));
    }
    if (/TJ|Tj|'|"/.test(token)) out += ' ';
  }
  return out;
}

function tidy(text) {
  return String(text || '')
    .replace(/\u0000/g, '')
    .replace(/[ \t]{2,}/g, ' ')
    .replace(/\n{3,}/g, '\n\n')
    .trim();
}

async function extractPdfText(bytes) {
  try {
    const latin1 = u8ToLatin1(bytes);
    if (!latin1) return '';
    const spans = streamSpans(latin1);
    let collected = '';
    for (const span of spans) {
      if (collected.length >= MAX_TEXT_CHARS) break;
      if (!span.isFlate) continue; // plain streams are rarely content; inflate path first
    }
    // Two passes: inflated streams first (normal case), then raw ones.
    for (const pass of ['flate', 'raw']) {
      for (const span of spans) {
        if (collected.length >= MAX_TEXT_CHARS) break;
        const raw = bytes.subarray(span.start, span.end);
        let content = '';
        if (pass === 'flate') {
          if (!span.isFlate) continue;
          const inflated = await inflate(raw);
          if (!inflated) continue;
          content = u8ToLatin1(inflated);
        } else {
          if (span.isFlate) continue;
          content = latin1.slice(span.start, span.end);
        }
        if (!/BT|Tj|TJ/.test(content)) continue; // not a text content stream
        collected += textFromContent(content) + '\n';
      }
    }
    return tidy(collected);
  } catch {
    return '';
  }
}

module.exports = { extractPdfText };
