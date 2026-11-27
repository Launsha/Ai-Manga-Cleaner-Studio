package com.example.data.remote

import com.example.data.model.BlockTranslationItem
import com.example.data.model.ProposedGlossaryTerm
import org.json.JSONArray
import org.json.JSONObject

class TranslationJsonParseException(message: String) : Exception(message)

object TranslationJsonParser {

    fun stripMarkdownFences(raw: String): String {
        var text = raw.trim()
        // Remove leading ```json or ``` and trailing ```
        val fenceRegex = Regex("^```(?:json|JSON)?\\s*\\n?([\\s\\S]*?)\\n?```$")
        val fullMatch = fenceRegex.find(text)
        if (fullMatch != null) {
            text = fullMatch.groupValues[1].trim()
        } else {
            text = text.replace(Regex("```(?:json|JSON)?"), "").replace("```", "").trim()
        }
        return text
    }

    fun extractFirstJsonArray(raw: String): String {
        val cleaned = stripMarkdownFences(raw)
        val startIdx = cleaned.indexOf('[')
        if (startIdx < 0) {
            throw TranslationJsonParseException("Respons AI tidak mengandung array JSON [...].")
        }

        var depth = 0
        var inString = false
        var escaped = false

        for (i in startIdx until cleaned.length) {
            val ch = cleaned[i]
            if (escaped) {
                escaped = false
                continue
            }
            if (ch == '\\' && inString) {
                escaped = true
                continue
            }
            if (ch == '"') {
                inString = !inString
                continue
            }
            if (!inString) {
                if (ch == '[') depth++
                else if (ch == ']') {
                    depth--
                    if (depth == 0) {
                        return cleaned.substring(startIdx, i + 1)
                    }
                }
            }
        }
        throw TranslationJsonParseException("Array JSON pada respons AI tidak tertutup dengan benar.")
    }

    fun parseTranslations(
        rawText: String,
        expectedIds: Set<String>
    ): List<BlockTranslationItem> {
        val arrayText = extractFirstJsonArray(rawText)
        val jsonArray = try {
            JSONArray(arrayText)
        } catch (e: Exception) {
            throw TranslationJsonParseException("JSON tidak valid: ${e.localizedMessage ?: "format rusak"}")
        }

        val results = ArrayList<BlockTranslationItem>(jsonArray.length())
        for (i in 0 until jsonArray.length()) {
            val obj = jsonArray.optJSONObject(i)
                ?: throw TranslationJsonParseException("Elemen array JSON ke-${i + 1} bukan objek.")
            if (!obj.has("id") || !obj.has("translation")) {
                throw TranslationJsonParseException("Elemen JSON ke-${i + 1} tidak memiliki field 'id' atau 'translation'.")
            }
            val id = obj.optString("id", "").trim()
            if (id.isBlank()) {
                throw TranslationJsonParseException("Field 'id' kosong pada elemen JSON ke-${i + 1}.")
            }
            val translation = obj.optString("translation", "")
            results.add(BlockTranslationItem(id = id, translation = translation))
        }

        if (expectedIds.isNotEmpty()) {
            if (results.isEmpty()) {
                throw TranslationJsonParseException("AI mengembalikan array terjemahan kosong.")
            }
            val matchedCount = results.count { it.id in expectedIds }
            if (matchedCount == 0) {
                throw TranslationJsonParseException("Tidak ada ID blok dalam respons AI yang cocok dengan blok OCR halaman.")
            }
        }
        return results
    }

    fun parseGlossaryTerms(rawText: String): List<ProposedGlossaryTerm> {
        val arrayText = extractFirstJsonArray(rawText)
        val jsonArray = try {
            JSONArray(arrayText)
        } catch (e: Exception) {
            throw TranslationJsonParseException("JSON glosarium tidak valid: ${e.localizedMessage ?: "format rusak"}")
        }

        val items = ArrayList<ProposedGlossaryTerm>(jsonArray.length())
        for (i in 0 until jsonArray.length()) {
            val obj = jsonArray.optJSONObject(i) ?: continue
            val source = obj.optString("sourceTerm", obj.optString("source", "")).trim()
            val target = obj.optString("targetTerm", obj.optString("target", "")).trim()
            val note = obj.optString("note", "").trim()
            if (source.isNotBlank() && target.isNotBlank()) {
                items.add(ProposedGlossaryTerm(sourceTerm = source, targetTerm = target, note = note))
            }
        }
        return items
    }

    fun extractErrorMessage(errorBody: String?): String? {
        if (errorBody.isNullOrBlank()) return null
        return runCatching {
            val root = JSONObject(errorBody)
            val errObj = root.optJSONObject("error")
            errObj?.optString("message")?.takeIf { it.isNotBlank() }
                ?: root.optString("message").takeIf { it.isNotBlank() }
        }.getOrNull()
    }
}
