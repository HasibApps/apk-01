package com.example.util

import android.accounts.Account
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.UserRecoverableAuthException
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Google Drive ব্যাকআপ (drive.file স্কোপ — শুধু এই অ্যাপের তৈরি ফোল্ডার/ফাইল দেখা যায়)।
 *
 *  - connect  : ডিভাইসের সব Google অ্যাকাউন্ট দেখিয়ে একটি বাছতে দেয়
 *  - backup   : Drive এ "<অ্যাপের নাম>" ফোল্ডার (না থাকলে তৈরি) → <অ্যাপ>_v1.json, _v2.json ...
 *  - restore  : ফোল্ডারের সবচেয়ে বড় ভার্সন (যেমন _v2) অটো নামিয়ে আনে
 */
object GoogleDriveBackup {
    const val SCOPE_URL = "https://www.googleapis.com/auth/drive.file"
    private const val PREFS = "drive_backup_prefs"
    private const val KEY_EMAIL = "connected_email"
    private const val FOLDER_MIME = "application/vnd.google-apps.folder"
    private const val API = "https://www.googleapis.com/drive/v3/files"
    private const val UPLOAD = "https://www.googleapis.com/upload/drive/v3/files"

    /** Google ব্যবহারের অনুমতির স্ক্রিন দেখাতে হবে — intent চালিয়ে আবার চেষ্টা করুন */
    class NeedsConsent(val intent: Intent) : Exception("Google অনুমতি প্রয়োজন")

    class DriveException(message: String) : Exception(message)

    data class BackupResult(val fileName: String, val version: Int)
    data class RestoreResult(val fileName: String, val version: Int, val json: String)

    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()

    fun signInClient(context: Context): GoogleSignInClient {
        val options = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestScopes(Scope(SCOPE_URL))
            .build()
        return GoogleSignIn.getClient(context, options)
    }

    fun savedEmail(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_EMAIL, null)

    fun saveEmail(context: Context, email: String?) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_EMAIL, email).apply()
    }

    /** আগে কানেক্ট করা অ্যাকাউন্ট (drive.file অনুমতিসহ) থাকলে সেটি */
    fun connectedAccount(context: Context): GoogleSignInAccount? {
        val acc = GoogleSignIn.getLastSignedInAccount(context) ?: return null
        return if (GoogleSignIn.hasPermissions(acc, Scope(SCOPE_URL))) acc else null
    }

    // ------------------------------------------------------------------ টোকেন

    private fun accountOf(acc: GoogleSignInAccount): Account =
        acc.account ?: Account(acc.email ?: throw DriveException("অ্যাকাউন্ট পাওয়া যায়নি"), "com.google")

    private fun token(context: Context, acc: GoogleSignInAccount): String = try {
        GoogleAuthUtil.getToken(context, accountOf(acc), "oauth2:$SCOPE_URL")
    } catch (e: UserRecoverableAuthException) {
        val i = e.intent ?: throw DriveException("Google অনুমতি নেওয়া যায়নি")
        throw NeedsConsent(i)
    }

    /** টোকেন মেয়াদোত্তীর্ণ (401) হলে একবার নতুন টোকেন নিয়ে আবার চেষ্টা */
    private fun <T> authed(context: Context, acc: GoogleSignInAccount, call: (String) -> T): T {
        var tk = token(context, acc)
        return try {
            call(tk)
        } catch (e: UnauthorizedException) {
            GoogleAuthUtil.clearToken(context, tk)
            tk = token(context, acc)
            call(tk)
        }
    }

    private class UnauthorizedException : IOException("401")

    private fun execute(req: Request): String {
        http.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (resp.code == 401) throw UnauthorizedException()
            if (!resp.isSuccessful) {
                val msg = try {
                    JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
                } catch (e: Exception) { "" }
                throw DriveException("Drive ত্রুটি (${resp.code}) ${msg}".trim())
            }
            return body
        }
    }

    // ------------------------------------------------------------------ Drive কল

    private fun findFolderId(token: String, name: String): String? {
        val q = "mimeType='$FOLDER_MIME' and name='${name.replace("'", "\\'")}' and trashed=false"
        val url = API.toHttpUrl().newBuilder()
            .addQueryParameter("q", q)
            .addQueryParameter("fields", "files(id,name)")
            .addQueryParameter("spaces", "drive")
            .build()
        val body = execute(Request.Builder().url(url).header("Authorization", "Bearer $token").build())
        val arr = JSONObject(body).optJSONArray("files") ?: return null
        return if (arr.length() > 0) arr.getJSONObject(0).getString("id") else null
    }

    private fun createFolder(token: String, name: String): String {
        val meta = JSONObject().put("name", name).put("mimeType", FOLDER_MIME).toString()
        val req = Request.Builder().url(API)
            .header("Authorization", "Bearer $token")
            .post(meta.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        return JSONObject(execute(req)).getString("id")
    }

    private data class DriveFile(val id: String, val name: String)

    private fun listChildren(token: String, folderId: String): List<DriveFile> {
        val out = mutableListOf<DriveFile>()
        var pageToken: String? = null
        do {
            val b = API.toHttpUrl().newBuilder()
                .addQueryParameter("q", "'$folderId' in parents and trashed=false")
                .addQueryParameter("fields", "nextPageToken,files(id,name)")
                .addQueryParameter("pageSize", "1000")
                .addQueryParameter("spaces", "drive")
            if (pageToken != null) b.addQueryParameter("pageToken", pageToken)
            val body = execute(Request.Builder().url(b.build()).header("Authorization", "Bearer $token").build())
            val o = JSONObject(body)
            val arr = o.optJSONArray("files")
            if (arr != null) for (i in 0 until arr.length()) {
                val f = arr.getJSONObject(i)
                out.add(DriveFile(f.getString("id"), f.optString("name")))
            }
            pageToken = o.optString("nextPageToken").ifBlank { null }
        } while (pageToken != null)
        return out
    }

    private fun versionOf(prefix: String, fileName: String): Int? =
        Regex("^${Regex.escape(prefix)}_v(\\d+)\\.json$").find(fileName)?.groupValues?.get(1)?.toIntOrNull()

    private fun upload(token: String, folderId: String, fileName: String, json: String) {
        val meta = JSONObject()
            .put("name", fileName)
            .put("parents", org.json.JSONArray().put(folderId))
            .put("mimeType", "application/json")
            .toString()
        val body = MultipartBody.Builder()
            .setType("multipart/related".toMediaType())
            .addPart(meta.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .addPart(json.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        val url = UPLOAD.toHttpUrl().newBuilder().addQueryParameter("uploadType", "multipart").build()
        execute(Request.Builder().url(url).header("Authorization", "Bearer $token").post(body).build())
    }

    // ------------------------------------------------------------------ পাবলিক API

    /** ফোল্ডার না থাকলে তৈরি করে, পরের ভার্সন নম্বরে (_v1, _v2 ...) .json সেভ করে */
    suspend fun backup(context: Context, appName: String, json: String): BackupResult =
        withContext(Dispatchers.IO) {
            val acc = connectedAccount(context) ?: throw DriveException("আগে Connect Google Drive চাপুন")
            val prefix = appName.trim().replace(Regex("\\s+"), "_")
            authed(context, acc) { tk ->
                val folderId = findFolderId(tk, appName) ?: createFolder(tk, appName)
                val last = listChildren(tk, folderId).mapNotNull { versionOf(prefix, it.name) }.maxOrNull() ?: 0
                val next = last + 1
                val fileName = "${prefix}_v$next.json"
                upload(tk, folderId, fileName, json)
                BackupResult(fileName, next)
            }
        }

    /** ফোল্ডারের সবচেয়ে বড় ভার্সনের ফাইল নামিয়ে আনে */
    suspend fun restoreLatest(context: Context, appName: String): RestoreResult =
        withContext(Dispatchers.IO) {
            val acc = connectedAccount(context) ?: throw DriveException("আগে Connect Google Drive চাপুন")
            val prefix = appName.trim().replace(Regex("\\s+"), "_")
            authed(context, acc) { tk ->
                val folderId = findFolderId(tk, appName)
                    ?: throw DriveException("Google Drive এ \"$appName\" ফোল্ডার পাওয়া যায়নি। আগে Backup করুন।")
                val best = listChildren(tk, folderId)
                    .mapNotNull { f -> versionOf(prefix, f.name)?.let { v -> Triple(f, v, f.name) } }
                    .maxByOrNull { it.second }
                    ?: throw DriveException("ফোল্ডারে কোনো ব্যাকআপ ফাইল (${prefix}_v1.json ...) নেই")
                val url = "$API/${best.first.id}".toHttpUrl().newBuilder().addQueryParameter("alt", "media").build()
                val text = execute(Request.Builder().url(url).header("Authorization", "Bearer $tk").build())
                RestoreResult(best.third, best.second, text)
            }
        }
}
