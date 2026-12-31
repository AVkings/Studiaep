/* Separate scheduled Worker for StudiKitEZ support/AI-log housekeeping.
   Runs every 15 minutes and calls the authenticated maintenance endpoint.
   This exists because Cloudflare Pages has no cron; the actual deletion
   logic lives in lib/support-janitor.js and is executed by /api/cron/maintenance.

   Required env secrets/bindings on this Worker:
   - CRON_SECRET  (same value as the main API worker)
   - MAINTENANCE_URL (optional; defaults to the production API worker URL) */
export default {
  async scheduled(event, env, ctx) {
    const secret = String((env && env.CRON_SECRET) || '').trim();
    if (!secret) return;
    const base = String((env && env.MAINTENANCE_URL) || 'https://studikitesz.studikitesz.workers.dev').replace(/\/+$/, '');
    const url = base + '/api/cron/maintenance';
    ctx.waitUntil(fetch(url, {
      method: 'POST',
      headers: {
        'Authorization': 'Bearer ' + secret,
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({ source: 'janitor-cron', at: Date.now() }),
    }).catch(() => null));
  },
  async fetch() {
    return new Response('ok', { status: 200, headers: { 'content-type': 'text/plain' } });
  },
};
