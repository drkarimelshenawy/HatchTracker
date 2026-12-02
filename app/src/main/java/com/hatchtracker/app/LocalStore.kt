package com.hatchtracker.app

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class LocalStore(context: Context) {
    private val prefs = context.getSharedPreferences("foundation", Context.MODE_PRIVATE)
    private val root = context.filesDir

    fun read(): Preferences {
        fun storage(prefix: String) = StorageChoice(
            runCatching { StorageTarget.valueOf(prefs.getString(prefix, "LOCAL")!!) }.getOrDefault(StorageTarget.LOCAL),
            prefs.getString(prefix + "_uri", null)
        )
        return Preferences(prefs.getBoolean("arabic", true),
            runCatching { Appearance.valueOf(prefs.getString("appearance", "SYSTEM")!!) }.getOrDefault(Appearance.SYSTEM),
            prefs.getInt("step", 0).coerceIn(0, 5), prefs.getBoolean("completed", false),
            storage("excel"), storage("attachments"))
    }
    fun save(value: Preferences) {
        check(prefs.edit().putBoolean("arabic", value.arabic).putString("appearance", value.appearance.name)
            .putInt("step", value.step).putBoolean("completed", value.completed)
            .putString("excel", value.excel.target.name).putString("excel_uri", value.excel.treeUri)
            .putString("attachments", value.attachments.target.name).putString("attachments_uri", value.attachments.treeUri)
            .commit()) { "Preferences write failed" }
    }
    private fun file(kind: DirectoryKind) = AtomicFile(File(root, "directory_" + kind.name + ".json"))
    fun entries(kind: DirectoryKind): List<DirectoryEntry> {
        val data = try { file(kind).openRead().bufferedReader().use { it.readText() } }
            catch (e: java.io.FileNotFoundException) {
                if (file(kind).baseFile.exists()) throw e
                return emptyList()
            }
        val array = JSONArray(data)
        return List(array.length()) { i -> array.getJSONObject(i).let { DirectoryEntry(it.getString("id"), it.getString("name")) } }
    }
    fun saveEntries(kind: DirectoryKind, values: List<DirectoryEntry>) {
        val array = JSONArray()
        values.forEach { array.put(JSONObject().put("id", it.id).put("name", it.name)) }
        val f = file(kind)
        val stream = f.startWrite()
        try { stream.write(array.toString().toByteArray(Charsets.UTF_8)); f.finishWrite(stream) }
        catch (e: Exception) { f.failWrite(stream); throw e }
    }
}
