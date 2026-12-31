/* Publish firestore.rules via the admin deploy-rules endpoint.
   Requires RULES_DEPLOY_TOKEN (the admin's session bearer token) and the
   deployed worker URL (env STUDIKITEZ_API_URL or the default workers.dev URL).
   The endpoint expects the raw rules text in the request body and the
   RULES_DEPLOY_TOKEN secret as a Bearer token. */
(async () => {
  const token = process.env.RULES_DEPLOY_TOKEN || '';
  if (!token) {
    console.error('RULES_DEPLOY_TOKEN is not set');
    process.exit(1);
  }
  let rules;
  try {
    rules = require('fs').readFileSync('firestore.rules', 'utf8');
  } catch (e) {
    console.error('Could not read firestore.rules: ' + e.message);
    process.exit(1);
  }
  if (!rules.includes('rules_version')) {
    console.error('firestore.rules missing rules_version');
    process.exit(1);
  }
  const base = process.env.STUDIKITEZ_API_URL || 'https://studikitesz.workers.dev';
  try {
    const res = await fetch(base + '/api/admin/deploy-rules', {
      method: 'POST',
      headers: { 'Content-Type': 'text/plain', Authorization: 'Bearer ' + token },
      body: rules,
    });
    console.log(await res.text());
  } catch (e) {
    console.error('rules deploy failed: ' + e.message);
    process.exit(1);
  }
})();
