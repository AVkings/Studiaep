/* Tiny public API door: https://api.studikitesz.workers.dev
   Forwards every request to the main StudiKitEZ Worker so the browser only
   needs one stable, branded hostname. The main Worker keeps all secrets and
   business logic; this proxy adds none and stores none.

   Uses a same-account service binding (`MAIN`) because workers.dev does not
   allow Worker-to-Worker fetch across the same zone (Cloudflare 1042).

   Deploy:  npx wrangler deploy --config wrangler.api.jsonc  */
export default {
  async fetch(request, env) {
    const incoming = new URL(request.url);
    const origin = String(env.ORIGIN || 'https://studikitesz.studikitesz.workers.dev').replace(/\/+$/, '');
    const target = new URL(incoming.pathname + incoming.search, origin);

    const headers = new Headers(request.headers);
    // Keep the real client fingerprint intact: the main Worker's signed site
    // token is bound to CF-Connecting-IP + User-Agent.
    const clientIp = request.headers.get('cf-connecting-ip');
    if (clientIp) {
      try { headers.set('X-Real-Client-IP', clientIp); } catch (e) { /* read-only in some runtimes */ }
    }
    headers.set('X-Forwarded-Host', incoming.host);
    headers.set('X-Forwarded-Proto', incoming.protocol.replace(':', ''));
    headers.delete('host');

    const init = {
      method: request.method,
      headers,
      redirect: 'manual',
    };
    if (request.method !== 'GET' && request.method !== 'HEAD') {
      init.body = request.body;
    }

    const response = (env && env.MAIN && typeof env.MAIN.fetch === 'function')
      ? await env.MAIN.fetch(new Request(target.toString(), init))
      : await fetch(target.toString(), init);

    // Stream status, headers (including Set-Cookie + CORS) and body unchanged.
    return new Response(response.body, {
      status: response.status,
      statusText: response.statusText,
      headers: response.headers,
    });
  },
};
