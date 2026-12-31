package com.alberfdezbell.talk.asr

import org.json.JSONArray
import org.json.JSONObject

data class AsrDelta(
    val committedWords: List<Pair<String, Boolean>>,
    val partialWords: List<Pair<String, Boolean>>?
)

object TinyAsrEventParser {
    fun parse(jsonStr: String): AsrDelta {
        if (jsonStr.isBlank() || jsonStr == "[]") {
            return AsrDelta(emptyList(), null)
        }
        val committed = mutableListOf<Pair<String, Boolean>>()
        var partial: MutableList<Pair<String, Boolean>>? = null

        val arr = JSONArray(jsonStr)
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            when (obj.optString("type")) {
                "commit" -> {
                    extractWords(obj.optJSONArray("words"), committed)
                }
                "partial" -> {
                    val list = mutableListOf<Pair<String, Boolean>>()
                    extractWords(obj.optJSONArray("open"), list)
                    extractWords(obj.optJSONArray("tail"), list)
                    partial = list
                }
            }
        }
        return AsrDelta(committed, partial)
    }

    private fun extractWords(arr: JSONArray?, out: MutableList<Pair<String, Boolean>>) {
        if (arr == null) return
        for (i in 0 until arr.length()) {
            val w: JSONObject = arr.optJSONObject(i) ?: continue
            val text = w.optString("text", "")
            val join = w.optBoolean("join", false)
            if (text.isNotEmpty()) {
                out.add(text to join)
            }
        }
    }

    fun appendWords(base: String, words: List<Pair<String, Boolean>>): String {
        if (words.isEmpty()) return base
        val sb = StringBuilder(base)
        for ((word, join) in words) {
            if (!join && sb.isNotEmpty() && !sb.last().isWhitespace()) {
                sb.append(' ')
            }
            sb.append(word)
        }
        return sb.toString()
    }
}
