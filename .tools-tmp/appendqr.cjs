const fs = require('fs');
const p = 'android/app/src/main/java/com/example/ui/screens/ProfileScreen.kt';
let s = fs.readFileSync(p, 'utf8');
const helper = `

private fun generateQrBitmap(content: String): android.graphics.Bitmap? {
  if (content.isBlank()) return null
  return try {
    val hints = java.util.EnumMap<com.google.zxing.EncodeHintType, Any>(com.google.zxing.EncodeHintType::class.java)
    hints[com.google.zxing.EncodeHintType.MARGIN] = 1
    val matrix = com.google.zxing.qrcode.QRCodeWriter().encode(content, com.google.zxing.BarcodeFormat.QR_CODE, 512, 512, hints)
    val w = matrix.width
    val h = matrix.height
    val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.RGB_565)
    for (x in 0 until w) for (y in 0 until h) {
      bmp.setPixel(x, y, if (matrix.get(x, y)) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
    }
    bmp
  } catch (e: Exception) { null }
}
`;
s = s.trimEnd() + '\n' + helper;
fs.writeFileSync(p, s);
console.log('ok');
