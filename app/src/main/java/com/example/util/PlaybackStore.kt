package com.example.util

import android.content.Context

/**
 * সর্বশেষ দেখা অবস্থান মনে রাখার স্টোর (ভিডিও + নোট PDF)।
 *
 *  - ভিডিও : কত সেকেন্ডে ছিল
 *  - PDF   : কোন পৃষ্ঠায় (index + পৃষ্ঠার ভেতরের অংশ) ও কত zoom এ ছিল
 *
 * কী (key) = "subjectId|chapterName|lectureId" (শেয়ার করা ভিডিওর ক্ষেত্রে লিঙ্কসহ)।
 */
object PlaybackStore {
    private const val PREFS = "playback_resume_prefs"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ------------------------------------------------------------------ video
    fun getVideoSeconds(context: Context, key: String): Float =
        prefs(context).getFloat("v|$key", 0f)

    fun saveVideoSeconds(context: Context, key: String, seconds: Float) {
        prefs(context).edit().putFloat("v|$key", seconds.coerceAtLeast(0f)).apply()
    }

    // ------------------------------------------------------------------ pdf
    data class PdfPos(val index: Int, val frac: Float, val zoom: Float)

    fun getPdf(context: Context, key: String): PdfPos {
        val p = prefs(context)
        return PdfPos(
            index = p.getInt("pi|$key", 0),
            frac = p.getFloat("pf|$key", 0f),
            zoom = p.getFloat("pz|$key", 1f)
        )
    }

    fun savePdf(context: Context, key: String, index: Int, frac: Float, zoom: Float) {
        prefs(context).edit()
            .putInt("pi|$key", index.coerceAtLeast(0))
            .putFloat("pf|$key", frac.coerceIn(0f, 1f))
            .putFloat("pz|$key", zoom)
            .apply()
    }

    /** অনলাইন (WebView) PDF এর স্ক্রল পজিশন */
    fun getWebScrollY(context: Context, key: String): Int = prefs(context).getInt("pw|$key", 0)

    fun saveWebScrollY(context: Context, key: String, y: Int) {
        prefs(context).edit().putInt("pw|$key", y.coerceAtLeast(0)).apply()
    }
}
