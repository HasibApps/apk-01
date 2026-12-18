package com.example.data

import android.content.Context
import android.content.SharedPreferences
import com.example.model.Chapter
import com.example.model.Lecture
import com.example.model.Paper
import com.example.model.StudyUtils
import com.example.model.Subject
import com.example.model.ThemeMode
import org.json.JSONArray
import org.json.JSONObject

data class FavoriteItem(
    val subjectId: String,
    val subjectName: String,
    val paperName: String,
    val chapterName: String,
    val lecture: Lecture
)

/** অ্যাকাউন্ট/প্রোফাইল বাটন (Main, FRB'24, FRB'25, FRB'26 ...) */
data class Profile(val id: String, val name: String)

class StudyRepository(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("hsc_study_tracker_prefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_SUBJECTS_JSON = "subjects_data_json"
        private const val KEY_THEME_MODE = "theme_mode_pref"
        private const val KEY_PROFILES = "profiles_list_json"
        private const val KEY_ACTIVE_PROFILE = "active_profile_id"
        private const val KEY_ADMIN_HIDDEN = "admin_ui_hidden_v1"
        private const val KEY_NO_DEFAULT_LECTURES = "migrated_no_default_lectures_v1"
        const val MAIN_PROFILE_ID = "main"
        private val PLACEHOLDER_TITLE = Regex("^লেকচার\\s*[0-9০-৯]*$")
    }

    private var activeProfileId: String = prefs.getString(KEY_ACTIVE_PROFILE, MAIN_PROFILE_ID) ?: MAIN_PROFILE_ID

    private fun keyFor(profileId: String): String =
        if (profileId == MAIN_PROFILE_ID) KEY_SUBJECTS_JSON else "${KEY_SUBJECTS_JSON}_$profileId"

    /** আগে অটো-যোগ হওয়া ফাঁকা "লেকচার ১/২" (কোনো লিংক/নোট/সম্পন্ন চিহ্ন ছাড়া) */
    private fun isBlankPlaceholder(lec: Lecture): Boolean =
        lec.link.isBlank() && lec.sheetLink.isBlank() && lec.localVideoPath.isBlank() &&
                lec.videoNote.isBlank() && lec.lectureTag.isBlank() && !lec.completed && !lec.isFavorite &&
                PLACEHOLDER_TITLE.matches(lec.title.trim())

    private fun stripPlaceholders(subjects: List<Subject>): List<Subject> =
        subjects.map { sub ->
            sub.copy(papers = sub.papers.map { paper ->
                paper.copy(chapters = paper.chapters.map { ch ->
                    ch.copy(lectures = ch.lectures.filterNot { isBlankPlaceholder(it) })
                })
            })
        }

    fun loadSubjects(): List<Subject> {
        if (activeProfileId != MAIN_PROFILE_ID) return loadProfileSubjects(activeProfileId)
        val jsonString = prefs.getString(KEY_SUBJECTS_JSON, null)
        if (jsonString.isNullOrBlank()) {
            val defaults = StudyUtils.getDefaultSubjects()
            saveSubjects(defaults)
            return defaults
        }
        val loaded = try {
            parseSubjectsJson(jsonString)
        } catch (e: Exception) {
            e.printStackTrace()
            val defaults = StudyUtils.getDefaultSubjects()
            saveSubjects(defaults)
            return defaults
        }

        // Ensure Higher Math 2nd paper and vibrant colors are up to date
        val defaultHM = StudyUtils.getDefaultSubjects().find { it.id == "sub_7" }
        val defaultHM2ndPaper = defaultHM?.papers?.getOrNull(1)
        var needsSave = false

        val updated = loaded.map { sub ->
            val defaultSub = StudyUtils.getDefaultSubjects().find { it.id == sub.id }
            var subCopy = sub
            if (defaultSub != null && (sub.colorStart != defaultSub.colorStart || sub.colorEnd != defaultSub.colorEnd)) {
                subCopy = subCopy.copy(colorStart = defaultSub.colorStart, colorEnd = defaultSub.colorEnd)
                needsSave = true
            }
            if (sub.id == "sub_7" && defaultHM2ndPaper != null) {
                val papersCopy = subCopy.papers.mapIndexed { pIdx, paper ->
                    if (pIdx == 1 || paper.paperName.contains("দ্বিতীয়") || paper.paperName.contains("2nd")) {
                        val hasLinearProgramming = paper.chapters.any { it.name.contains("যোগাশ্রয়ী") || it.name.contains("রৈখিক") }
                        if (!hasLinearProgramming) {
                            needsSave = true
                            defaultHM2ndPaper
                        } else {
                            paper
                        }
                    } else {
                        paper
                    }
                }
                subCopy = subCopy.copy(papers = papersCopy)
            }

            // Automatically upgrade chapter names to include Cy: cycle prefixes if missing
            if (defaultSub != null) {
                val papersWithCycles = subCopy.papers.mapIndexed { pIdx, paper ->
                    val defaultPaper = defaultSub.papers.getOrNull(pIdx)
                    if (defaultPaper != null && defaultPaper.chapters.size == paper.chapters.size) {
                        val newChapters = paper.chapters.mapIndexed { cIdx, ch ->
                            val defCh = defaultPaper.chapters[cIdx]
                            if (defCh.name.startsWith("Cy:", ignoreCase = true) && !ch.name.startsWith("Cy:", ignoreCase = true)) {
                                needsSave = true
                                ch.copy(name = defCh.name)
                            } else {
                                ch
                            }
                        }
                        paper.copy(chapters = newChapters)
                    } else {
                        paper
                    }
                }
                subCopy = subCopy.copy(papers = papersWithCycles)
            }
            // নতুন নিয়ম: কোনো অধ্যায়ে ডিফল্ট "লেকচার ১/২" থাকবে না — একবার পুরোনো ফাঁকা প্লেসহোল্ডার মুছে ফেলা
            if (!prefs.getBoolean(KEY_NO_DEFAULT_LECTURES, false)) {
                val prunedPapers = subCopy.papers.map { paper ->
                    paper.copy(chapters = paper.chapters.map { ch ->
                        val kept = ch.lectures.filterNot { isBlankPlaceholder(it) }
                        if (kept.size != ch.lectures.size) {
                            needsSave = true
                            ch.copy(lectures = kept)
                        } else ch
                    })
                }
                subCopy.copy(papers = prunedPapers)
            } else {
                subCopy
            }
        }

        if (needsSave) {
            saveSubjects(updated)
        }
        prefs.edit().putBoolean(KEY_NO_DEFAULT_LECTURES, true).apply()
        return updated
    }

    fun saveSubjects(subjects: List<Subject>) {
        try {
            val jsonArray = subjectsToJson(subjects)
            prefs.edit().putString(keyFor(activeProfileId), jsonArray.toString()).apply()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /** ব্যাকআপ: সব প্রোফাইল বাটন (নামসহ), সব বিষয়/অধ্যায়/লিংক/নোট — একটি .json ফাইলে */
    fun getExportJson(@Suppress("UNUSED_PARAMETER") subjects: List<Subject>): String {
        val root = JSONObject()
        root.put("format", "study_tracker_backup")
        root.put("version", 2)
        root.put("activeProfileId", activeProfileId)
        val arr = JSONArray()
        for (p in getProfiles()) {
            val o = JSONObject()
            o.put("id", p.id)
            o.put("name", p.name)
            val subs: List<Subject>? = when {
                p.id == MAIN_PROFILE_ID -> loadMainRaw()
                prefs.contains(keyFor(p.id)) -> loadProfileSubjects(p.id)
                else -> null
            }
            if (subs != null) o.put("subjects", subjectsToJson(subs))
            arr.put(o)
        }
        root.put("profiles", arr)
        return root.toString(2)
    }

    /** নতুন (v2, প্রোফাইলসহ) ও পুরোনো (শুধু বিষয়ের অ্যারে) দুই ধরনের ব্যাকআপই রিস্টোর হয় */
    fun importFromJson(jsonString: String): List<Subject>? {
        return try {
            val t = jsonString.trim()
            if (t.startsWith("[")) {
                // পুরোনো ফরম্যাট = আগের অ্যাপের একক ডেটা → Main প্রোফাইলে
                val subjects = stripPlaceholders(parseSubjectsJson(t))
                if (subjects.isEmpty()) return null
                activeProfileId = MAIN_PROFILE_ID
                prefs.edit().putString(KEY_ACTIVE_PROFILE, MAIN_PROFILE_ID).apply()
                saveSubjects(subjects)
                subjects
            } else {
                val root = JSONObject(t)
                val arr = root.optJSONArray("profiles") ?: return null
                val newProfiles = mutableListOf<Profile>()
                val staged = mutableMapOf<String, List<Subject>>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val id = o.optString("id", "").trim()
                    if (id.isBlank()) continue
                    newProfiles.add(Profile(id, o.optString("name", id)))
                    val subArr = o.optJSONArray("subjects")
                    if (subArr != null) {
                        val subs = parseSubjectsJson(subArr.toString())
                        if (subs.isNotEmpty()) staged[id] = subs
                    }
                }
                if (newProfiles.isEmpty()) return null
                if (newProfiles.none { it.id == MAIN_PROFILE_ID }) newProfiles.add(0, Profile(MAIN_PROFILE_ID, "Main"))
                val ed = prefs.edit()
                for (p in getProfiles()) if (p.id != MAIN_PROFILE_ID) ed.remove(keyFor(p.id))
                for ((id, subs) in staged) ed.putString(keyFor(id), subjectsToJson(subs).toString())
                val active = root.optString("activeProfileId", MAIN_PROFILE_ID)
                    .takeIf { id -> newProfiles.any { it.id == id } } ?: MAIN_PROFILE_ID
                ed.putString(KEY_PROFILES, profilesToJson(newProfiles).toString())
                ed.putString(KEY_ACTIVE_PROFILE, active)
                ed.apply()
                activeProfileId = active
                loadSubjects()
            }
        } catch (e: Exception) {
            null
        }
    }

    /** বর্তমান প্রোফাইল রিসেট: Main → ডিফল্ট; অন্যগুলো → Main এর কাঠামো, লিংক/নোট ছাড়া */
    fun resetToDefaults(): List<Subject> {
        val fresh = if (activeProfileId == MAIN_PROFILE_ID) StudyUtils.getDefaultSubjects()
        else blankCopyOf(loadMainRaw())
        saveSubjects(fresh)
        return fresh
    }

    // ---------------------------------------------------------------- প্রোফাইল (অ্যাকাউন্ট বাটন)

    private fun defaultProfiles() = listOf(
        Profile(MAIN_PROFILE_ID, "Main"),
        Profile("frb24", "FRB'24"),
        Profile("frb25", "FRB'25"),
        Profile("frb26", "FRB'26")
    )

    private fun profilesToJson(list: List<Profile>): JSONArray {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("id", it.id).put("name", it.name)) }
        return arr
    }

    fun getProfiles(): List<Profile> {
        val raw = prefs.getString(KEY_PROFILES, null)
        if (raw.isNullOrBlank()) return defaultProfiles()
        return try {
            val arr = JSONArray(raw)
            val list = (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                Profile(o.getString("id"), o.optString("name", o.getString("id")))
            }.toMutableList()
            if (list.none { it.id == MAIN_PROFILE_ID }) list.add(0, Profile(MAIN_PROFILE_ID, "Main"))
            list
        } catch (e: Exception) {
            defaultProfiles()
        }
    }

    private fun saveProfiles(list: List<Profile>) {
        prefs.edit().putString(KEY_PROFILES, profilesToJson(list).toString()).apply()
    }

    fun getActiveProfileId(): String {
        if (getProfiles().none { it.id == activeProfileId }) activeProfileId = MAIN_PROFILE_ID
        return activeProfileId
    }

    fun profileHasData(id: String): Boolean = id == MAIN_PROFILE_ID || prefs.contains(keyFor(id))

    /** প্রোফাইলে প্রথমবার ঢুকলে: Main এর সব বিষয়/অধ্যায়ের ক্লোন — লিংক, নোট, প্রগ্রেস সব ফাঁকা */
    fun createBlankCloneFromMain(id: String) {
        if (id == MAIN_PROFILE_ID) return
        val blank = blankCopyOf(loadMainRaw())
        prefs.edit().putString(keyFor(id), subjectsToJson(blank).toString()).apply()
    }

    fun setActiveProfile(id: String) {
        activeProfileId = id
        prefs.edit().putString(KEY_ACTIVE_PROFILE, id).apply()
    }

    fun addProfile(name: String): Profile {
        val p = Profile("p_" + System.currentTimeMillis(), name.trim())
        saveProfiles(getProfiles() + p)
        return p
    }

    fun renameProfile(id: String, name: String) {
        saveProfiles(getProfiles().map { if (it.id == id) it.copy(name = name.trim()) else it })
    }

    /** Main মোছা যায় না। মুছলে ওই প্রোফাইলের সব ডেটা চলে যায়। */
    fun deleteProfile(id: String) {
        if (id == MAIN_PROFILE_ID) return
        saveProfiles(getProfiles().filterNot { it.id == id })
        prefs.edit().remove(keyFor(id)).apply()
        if (activeProfileId == id) setActiveProfile(MAIN_PROFILE_ID)
    }

    private fun loadProfileSubjects(id: String): List<Subject> {
        val raw = prefs.getString(keyFor(id), null) ?: return emptyList()
        return try { parseSubjectsJson(raw) } catch (e: Exception) { emptyList() }
    }

    private fun loadMainRaw(): List<Subject> {
        val raw = prefs.getString(KEY_SUBJECTS_JSON, null)
        if (raw.isNullOrBlank()) return StudyUtils.getDefaultSubjects()
        return try { parseSubjectsJson(raw) } catch (e: Exception) { StudyUtils.getDefaultSubjects() }
    }

    private fun blankCopyOf(subjects: List<Subject>): List<Subject> =
        subjects.map { sub ->
            sub.copy(
                notes = "",
                activePaperIndex = 0,
                activeChapterIndex = 0,
                papers = sub.papers.map { paper ->
                    paper.copy(chapters = paper.chapters.map { ch -> ch.copy(lectures = emptyList()) })
                }
            )
        }

    /** "Edit Admin" আইকন: true হলে সব অ্যাডমিন/এডিট বাটন লুকানো থাকে (সব প্রোফাইলের জন্য এক সেটিং) */
    fun isAdminHidden(): Boolean = prefs.getBoolean(KEY_ADMIN_HIDDEN, false)

    fun setAdminHidden(hidden: Boolean) {
        prefs.edit().putBoolean(KEY_ADMIN_HIDDEN, hidden).apply()
    }

    fun getThemeMode(): ThemeMode {
        val modeStr = prefs.getString(KEY_THEME_MODE, ThemeMode.DARK.name) ?: ThemeMode.DARK.name
        return try {
            ThemeMode.valueOf(modeStr)
        } catch (e: Exception) {
            ThemeMode.DARK
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
    }

    private fun subjectsToJson(subjects: List<Subject>): JSONArray {
        val jsonArray = JSONArray()
        for (sub in subjects) {
            val subObj = JSONObject().apply {
                put("id", sub.id)
                put("name", sub.name)
                put("icon", sub.icon)
                put("isTextIcon", sub.isTextIcon)
                put("colorStart", sub.colorStart)
                put("colorEnd", sub.colorEnd)
                put("activePaperIndex", sub.activePaperIndex)
                put("activeChapterIndex", sub.activeChapterIndex)
                put("notes", sub.notes)

                val papersArr = JSONArray()
                for (p in sub.papers) {
                    val pObj = JSONObject().apply {
                        put("paperName", p.paperName)
                        val chArr = JSONArray()
                        for (ch in p.chapters) {
                            val chObj = JSONObject().apply {
                                put("name", ch.name)
                                val lecArr = JSONArray()
                                for (lec in ch.lectures) {
                                    val lecObj = JSONObject().apply {
                                        put("id", lec.id)
                                        put("title", lec.title)
                                        put("link", lec.link)
                                        put("sheetLink", lec.sheetLink)
                                        put("localVideoPath", lec.localVideoPath)
                                        put("completed", lec.completed)
                                        put("isFavorite", lec.isFavorite)
                                        put("lectureTag", lec.lectureTag)
                                        put("videoNote", lec.videoNote)
                                    }
                                    lecArr.put(lecObj)
                                }
                                put("lectures", lecArr)
                            }
                            chArr.put(chObj)
                        }
                        put("chapters", chArr)
                    }
                    papersArr.put(pObj)
                }
                put("papers", papersArr)
            }
            jsonArray.put(subObj)
        }
        return jsonArray
    }

    private fun parseSubjectsJson(jsonString: String): List<Subject> {
        val list = mutableListOf<Subject>()
        val jsonArray = JSONArray(jsonString)
        for (i in 0 until jsonArray.length()) {
            val subObj = jsonArray.getJSONObject(i)
            val id = subObj.optString("id", "sub_$i")
            val name = subObj.optString("name", "বিষয় $i")
            val icon = subObj.optString("icon", "fa-book")
            val isTextIcon = subObj.optBoolean("isTextIcon", false)
            val colorStart = subObj.optLong("colorStart", 0xFF059669)
            val colorEnd = subObj.optLong("colorEnd", 0xFF14B8A6)
            val activePaperIndex = subObj.optInt("activePaperIndex", 0)
            val activeChapterIndex = subObj.optInt("activeChapterIndex", 0)
            val notes = subObj.optString("notes", "")

            val papers = mutableListOf<Paper>()
            val papersArr = subObj.optJSONArray("papers")
            if (papersArr != null) {
                for (pIdx in 0 until papersArr.length()) {
                    val pObj = papersArr.getJSONObject(pIdx)
                    val paperName = pObj.optString("paperName", "পত্র ${pIdx + 1}")
                    val chapters = mutableListOf<Chapter>()
                    val chArr = pObj.optJSONArray("chapters")
                    if (chArr != null) {
                        for (cIdx in 0 until chArr.length()) {
                            val chObj = chArr.getJSONObject(cIdx)
                            val chName = chObj.optString("name", "অধ্যায় ${cIdx + 1}")
                            val lectures = mutableListOf<Lecture>()
                            val lecArr = chObj.optJSONArray("lectures")
                            if (lecArr != null) {
                                for (lIdx in 0 until lecArr.length()) {
                                    val lecObj = lecArr.getJSONObject(lIdx)
                                    lectures.add(
                                        Lecture(
                                            id = lecObj.optInt("id", lIdx + 1),
                                            title = lecObj.optString("title", "লেকচার ${lIdx + 1}"),
                                            link = lecObj.optString("link", ""),
                                            sheetLink = lecObj.optString("sheetLink", ""),
                                            localVideoPath = lecObj.optString("localVideoPath", ""),
                                            completed = lecObj.optBoolean("completed", false),
                                            isFavorite = lecObj.optBoolean("isFavorite", false),
                                            lectureTag = lecObj.optString("lectureTag", ""),
                                            videoNote = lecObj.optString("videoNote", "")
                                        )
                                    )
                                }
                            }
                            chapters.add(Chapter(name = chName, lectures = lectures))
                        }
                    }
                    papers.add(Paper(paperName = paperName, chapters = chapters))
                }
            }

            list.add(
                Subject(
                    id = id,
                    name = name,
                    icon = icon,
                    isTextIcon = isTextIcon,
                    colorStart = colorStart,
                    colorEnd = colorEnd,
                    papers = papers,
                    activePaperIndex = activePaperIndex,
                    activeChapterIndex = activeChapterIndex,
                    notes = notes
                )
            )
        }
        return list
    }
}
