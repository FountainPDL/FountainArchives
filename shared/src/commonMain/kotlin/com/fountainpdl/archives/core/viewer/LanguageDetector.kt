package com.fountainpdl.archives.core.viewer

/**
 * Works out what language a file is written in. Order: well-known file names, extension,
 * a "#!" line, then what the text itself looks like. Returns [Languages.plain] when nothing fits.
 */
object LanguageDetector {
    fun detect(fileName: String, text: CharSequence?): Language {
        Languages.byFilename(fileName)?.let { return it }
        val dot = fileName.lastIndexOf('.')
        if (dot > 0 && dot < fileName.lastIndex) {
            Languages.byExtension(fileName.substring(dot + 1))?.let { if (it !== Languages.plain) return it }
        }
        if (dot == 0) Languages.byExtension(fileName.substring(1))?.let { return it }
        if (text.isNullOrEmpty()) return Languages.plain
        val head = text.take(8192).toString()
        shebang(head)?.let { return it }
        return fromContent(head)
    }

    private fun shebang(head: String): Language? {
        if (!head.startsWith("#!")) return null
        val line = head.lineSequence().first().removePrefix("#!").trim()
        val parts = line.split(' ').filter { it.isNotEmpty() }
        // "/usr/bin/env python3" names the interpreter second; "/bin/sh" names it by its path.
        val program = (if (parts.firstOrNull()?.substringAfterLast('/') == "env") parts.getOrNull(1) else parts.firstOrNull())
            ?.substringAfterLast('/') ?: return null
        val bare = program.trimEnd { it.isDigit() || it == '.' }.ifEmpty { program }
        return Languages.all.firstOrNull { program in it.shebangs || bare in it.shebangs }
    }

    private fun fromContent(head: String): Language {
        val trimmed = head.trimStart()
        val lower = trimmed.lowercase()
        if (lower.startsWith("<?xml")) return named("XML")
        if (lower.startsWith("<!doctype html") || lower.startsWith("<html")) return named("HTML")
        if (lower.startsWith("<?php")) return named("PHP")
        if ((trimmed.startsWith("{") || trimmed.startsWith("[")) && trimmed.count { it == '"' } >= 2 && looksLikeJson(trimmed)) return named("JSON")
        if (trimmed.startsWith("<") && trimmed.contains("</") && trimmed.contains(">")) return named("XML")
        if (head.startsWith("diff --git") || head.startsWith("--- a/") || head.startsWith("Index: ")) return named("Diff / patch")
        var best: Language? = null
        var bestScore = 1 // needs at least two matching hints
        for (language in Languages.all) {
            if (language.signatures.isEmpty()) continue
            val score = language.signatures.count { head.contains(it, ignoreCase = language.caseInsensitive || it.first() == '<') }
            if (score > bestScore) {
                best = language
                bestScore = score
            }
        }
        return best ?: Languages.plain
    }

    /** Light check that avoids calling a bracketed list of words "JSON". */
    private fun looksLikeJson(text: String): Boolean {
        val first = text.firstOrNull { !it.isWhitespace() }
        val second = text.drop(1).firstOrNull { !it.isWhitespace() }
        return when (first) {
            '{' -> second == '"' || second == '}'
            '[' -> second == '"' || second == '{' || second == '[' || second == ']' || second?.isDigit() == true || second == '-'
            else -> false
        }
    }

    private fun named(name: String) = Languages.all.first { it.name == name }
}
