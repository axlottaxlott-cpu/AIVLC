package com.example.aivlc

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** User-defined Neo tools: a name that runs one or more ordinary Neo commands in order. */
object CustomTools {
    private const val KEY = "neo_tools"

    sealed class Result {
        data class Message(val text: String) : Result()
        data class Run(val name: String, val steps: List<String>) : Result()
    }

    private fun load(p: SharedPreferences): JSONObject =
        try { JSONObject(p.getString(KEY, "{}") ?: "{}") } catch (_: Exception) { JSONObject() }

    fun names(p: SharedPreferences): List<String> = load(p).keys().asSequence().toList().sorted()

    fun handle(p: SharedPreferences, input: String): Result? {
        val raw = input.trim()
        val t = raw.lowercase().replace(Regex("^(?:hey |hi |ok |okay )?neo[,:]?\\s*"), "").trimEnd('.', '!', '?')

        Regex("^(?:add|create|new|make|teach)\\s+(?:a\\s+)?(?:tool|shortcut|routine)?\\s*(.+?)\\s*=\\s*(.+)$").find(t)?.let { m ->
            val name = m.groupValues[1].trim()
            val steps = m.groupValues[2].split(";", " then ").map { it.trim() }.filter { it.isNotEmpty() }
            if (name.length < 2 || steps.isEmpty()) return Result.Message("Use: add tool NAME = command; command")
            if (steps.any { it.lowercase().startsWith("add tool") }) return Result.Message("A tool cannot create another tool.")
            val all = load(p)
            all.put(name, JSONArray(steps))
            p.edit().putString(KEY, all.toString()).apply()
            return Result.Message("Tool \"$name\" saved with ${steps.size} step${if (steps.size == 1) "" else "s"}. Say \"$name\" to run it.")
        }

        Regex("^(?:delete|remove|forget)\\s+(?:the\\s+)?(?:tool|shortcut|routine)\\s+(.+)$").find(t)?.let { m ->
            val name = m.groupValues[1].trim()
            val all = load(p)
            val key = all.keys().asSequence().firstOrNull { it.equals(name, true) }
                ?: return Result.Message("I have no tool called \"$name\".")
            all.remove(key)
            p.edit().putString(KEY, all.toString()).apply()
            return Result.Message("Tool \"$key\" deleted.")
        }

        if (t in setOf("list tools", "my tools", "show tools", "show my tools", "list my tools", "what tools do i have")) {
            val all = load(p)
            if (all.length() == 0) return Result.Message("You have no custom tools yet. Try: add tool morning = play Sun News; volume 40")
            val lines = names(p).joinToString("\n") { n ->
                val steps = all.getJSONArray(n)
                "- $n: " + (0 until steps.length()).joinToString("; ") { steps.getString(it) }
            }
            return Result.Message("Your tools:\n$lines")
        }

        val all = load(p)
        val runName = t.removePrefix("run ").removePrefix("do ").removePrefix("start ").trim()
        val key = all.keys().asSequence().firstOrNull { it.equals(t, true) || it.equals(runName, true) } ?: return null
        val arr = all.getJSONArray(key)
        return Result.Run(key, (0 until arr.length()).map { arr.getString(it) })
    }
}
