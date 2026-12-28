package app.nabd.nativeapp.data

import android.content.Context

/**
 * جلسة بينترست: كوكيز الموقع من بعد ما يدخل المستخدم بيدو، مشفرة فـ Android keystore.
 *
 * القواعد:
 *  - كتبقى غير فهاد التليفون: ما كتتصيفطش لحتى سيرڤور، وما كتكتبش فحتى ملف عادي.
 *  - ما كتتطبعش فحتى لوغ، وما كتدخلش فـ«التشخيص»: هادي حساب المستخدم.
 *  - كتتحيد بالخروج، وكتتحيد تاني إلا رفضها الموقع.
 */
class PinSession(context: Context, namespace: String) {
    private val preferences = context.getSharedPreferences("nabd.pin.session.$namespace", Context.MODE_PRIVATE)
    private val crypto = KeystoreAes("nabd.pin.session.$namespace")

    /** الكوكيز ديال الموقع، ولا null إلا ما كانش دخول. */
    @get:Synchronized
    var cookie: String?
        get() {
            val encoded = preferences.getString("encryptedCookie", null) ?: return null
            return crypto.decrypt(encoded)?.takeIf { it.isNotBlank() }
        }
        set(value) {
            if (value.isNullOrBlank()) { preferences.edit().remove("encryptedCookie").commit(); return }
            preferences.edit().putString("encryptedCookie", crypto.encrypt(value)).commit()
        }

    val signedIn: Boolean get() = cookie != null

    fun clear() { cookie = null }

    /** ما كاين حتى شي حاجة كتبان من الجلسة: حتى طباعة الكائن كتخبيها. */
    override fun toString(): String = "PinSession(signedIn=" + signedIn + ")"
}
