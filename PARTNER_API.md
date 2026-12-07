# StudiKitEZ Partner API

Third-party sites can reuse StudiKitEZ accounts, catalogue and messaging without
ever touching our Firebase project. Everything is server-mediated and every
request is tied to a registered domain and an authenticated user.

**Human-readable reference:** `https://studikitesz.pages.dev/api-docs` — covers
auth, every route, examples, quota and the full error contract.

## 1. Create a client (super admin)

`admin.html` → **API clients** → *Create client key*.

| Field | Meaning |
|---|---|
| Name | Label shown in your console |
| Domains | Exact hosts, comma separated (`example.com, www.example.com`). No wildcards. `localhost` and `127.0.0.1` always work for testing |
| Daily quota | Shared request budget for the client (default 20,000). Responses switch to `429` when exhausted |
| Batch ids | Blank = whole catalogue. Otherwise only these batch ids are served |

You get a **client key** like `skc_1a2b3c4d5e6f7890`. It is public and safe to
embed — it is only a tenant identifier. Nothing is authorised by the key alone.

Actions per client: **Pause**, **Rotate** (invalidates all live sessions),
**Revoke**, **Details** (usage, users, lobby, audit), **Tenant admin**.

## 2. Sign-in flow

```
partner page
  └─ link/button →
     https://studikitesz.pages.dev/partner-login.html?client=skc_…&redirect=https%3A%2F%2Fpartner.com%2Fcallback
        user signs in with Google/phone on StudiKitEZ
        → redirected to https://partner.com/callback#code=ONE_TIME_CODE
```

Then the partner page:

```js
const r = await fetch("https://studikitesz.studikitesz.workers.dev/api/partner/redeem", {
  method: "POST",
  headers: { "Content-Type": "application/json" },
  body: JSON.stringify({
    clientId: "skc_1a2b3c4d5e6f7890",
    code: new URLSearchParams(location.hash.slice(1)).get("code"),
  }),
}).then((x) => x.json());

localStorage.setItem("sk_partner_token", r.token);
// r.user  = { uid, name, shortId }
// r.tenant = { clientId, name, prefix }
```

Codes are single-use, expire in 90 seconds and are bound to the exact host that
requested them. The token lives 12 hours and is bound to client + user + host +
key version.

## 3. Authenticated calls

Send `Authorization: Bearer <token>` (or `x-sk-partner: <token>`).

| Route | What it returns |
|---|---|
| `POST /api/partner/me` | user, tenant, live quota |
| `GET /api/partner/content` | catalogue (allowlist-filtered) |
| `GET /api/partner/lessons?course=123&folder=0` | folders/lessons |
| `GET /api/partner/messages` | tenant lobby (last 50) |
| `POST /api/partner/messages` | `{ text }`, or `{ text, support: true }` |
| `POST /api/partner/embed/ticket` | short-lived playback ticket |

Errors are JSON `{ success: false, error }`. Quota exhaustion is `429` with
`code: "quota"`.

## 4. Watermarked player

```html
<iframe
  src="https://studikitesz.pages.dev/embed-player?course=123&content=456#t=PARTNER_TOKEN"
  style="width:100%;aspect-ratio:16/9;border:0;border-radius:14px"
  allow="autoplay; fullscreen; encrypted-media"
  referrerpolicy="no-referrer"></iframe>
```

- Token travels in the URL fragment, so it never reaches server logs or referrers.
- Video is composited to canvas with a moving `SK-XXXX · user-code` watermark;
  PDF pages are rendered with a tiled watermark and a timestamp.
- The StudiKitEZ logo bar is always visible at the bottom.
- Downloads, right-click and Ctrl+S/P/U are blocked; print/save is not offered.
- Screen recording cannot be prevented, but every recording carries the code —
  leaks are traceable to the client key and the user.

## 5. Tenant admin (read-only)

1. Admin console → API clients → **Details** → **Tenant admin** → pick a user.
2. That user opens `https://studikitesz.pages.dev/tenant.html`.

They see their own members, lobby, support messages and daily quota. They cannot
ban, delete, post as admin or see any other tenant.

## 6. Quota

- Default 20,000 requests/day per client (configurable 100–1,000,000).
- Counted in-memory per Worker isolate and flushed to `partner_usage` every 20
  calls; the admin view shows the larger of memory and Firestore.
- The learner also sees their site's quota on `dashboard.html` when they signed
  in through a partner.

## 7. Security properties

- Public client key ≠ credential. Every user action needs our HMAC token.
- Unknown real domains are rejected with the same generic error the API already
  returns — probing reveals nothing.
- Sub-domains are not wildcarded; each host must be listed.
- Rotating a key bumps `tokenVersion`, instantly invalidating old tokens.
- Tenant data is stored in `partner_tenants/{clientId}/…` and written only by the
  Worker's service account. Firestore stays closed to browsers.
- Audit log per client: logins, embed opens, support messages, admin changes.
