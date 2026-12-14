package com.example.util

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** শেয়ার করা ভিডিওর তালিকা (Recent মেনু) — সর্বশেষটি সবার উপরে। */
data class RecentVideo(val url: String, val title: String, val time: Long)

class RecentStore(context: Context) {
    private val prefs = context.getSharedPreferences("recent_videos_prefs", Context.MODE_PRIVATE)

    fun load(): List<RecentVideo> {
        val s = prefs.getString("list", null) ?: return emptyList()
        return try {
            val arr = JSONArray(s)
            (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                RecentVideo(o.optString("url"), o.optString("title"), o.optLong("time"))
            }.filter { it.url.isNotBlank() }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun save(list: List<RecentVideo>): List<RecentVideo> {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("url", it.url).put("title", it.title).put("time", it.time))
        }
        prefs.edit().putString("list", arr.toString()).apply()
        return list
    }

    /** একই লিঙ্ক আগে থাকলে সরিয়ে নতুন করে সবার উপরে বসায়। সর্বোচ্চ ৫০টি। */
    fun add(item: RecentVideo): List<RecentVideo> =
        save((listOf(item) + load().filter { it.url != item.url }).take(50))

    fun updateTitle(url: String, title: String): List<RecentVideo> =
        save(load().map { if (it.url == url) it.copy(title = title) else it })

    fun remove(url: String): List<RecentVideo> = save(load().filter { it.url != url })

    fun clear(): List<RecentVideo> = save(emptyList())
}
