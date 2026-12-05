package com.example.data.local.prefs

import android.content.Context
import com.example.data.repository.CallerIdRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CallerNotesStore @Inject constructor(
    @ApplicationContext context: Context
) {
    private val prefs = context.getSharedPreferences("nihad_caller_sticky_notes", Context.MODE_PRIVATE)
    private val _notesMap = MutableStateFlow<Map<String, String>>(loadAll())
    val notesMap: StateFlow<Map<String, String>> = _notesMap.asStateFlow()

    private fun loadAll(): Map<String, String> {
        return prefs.all.mapNotNull { (k, v) ->
            val str = v as? String ?: return@mapNotNull null
            if (str.isBlank()) null else k to str
        }.toMap()
    }

    fun getNote(rawNumber: String): String? {
        val norm = CallerIdRepository.normalizeNumber(rawNumber)
        if (norm.isBlank()) return null
        val map = _notesMap.value
        return map[norm] ?: if (norm.length >= 11) map[norm.takeLast(11)] else null
    }

    fun saveNote(rawNumber: String, note: String) {
        val norm = CallerIdRepository.normalizeNumber(rawNumber)
        if (norm.isBlank()) return
        val clean = note.trim()
        if (clean.isEmpty()) {
            prefs.edit().remove(norm).apply()
        } else {
            prefs.edit().putString(norm, clean).apply()
        }
        _notesMap.value = loadAll()
    }
}
