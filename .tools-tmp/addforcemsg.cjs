const fs = require('fs');
const p = 'android/app/src/main/java/com/example/data/StudiKitApiClient.kt';
let s = fs.readFileSync(p, 'utf8');
const anchor = '  suspend fun getActiveNotices(uid: String, idToken: String?): List<AdminNoticeItem> {';
const method = `  suspend fun getForceMessage(uid: String, idToken: String?): org.json.JSONObject? {
    val cfg = getConfig()
    val url = "https://firestore.googleapis.com/v1/projects/\${cfg.studiki.projectId}/databases/(default)/documents/forceMsgs/\${enc(uid)}"
    val headers = if (!idToken.isNullOrBlank()) mapOf("Authorization" to "Bearer \$idToken") else emptyMap()
    return try {
      requestJson("GET", url, headers = headers)
    } catch (e: ApiException) {
      null
    }
  }

`;
if (!s.includes('suspend fun getForceMessage')) {
  s = s.replace(anchor, method + anchor);
  fs.writeFileSync(p, s);
  console.log('added');
} else console.log('already');
