package com.anima.app.core.common

private val UnsafeIdRegex = Regex("[^A-Za-z0-9._-]")
private val TrailingSourceRegex = Regex("""\s*\(\s*Source\s*:[^)]+\)\s*$""", RegexOption.IGNORE_CASE)
private val MultipleNewlinesRegex = Regex("\n{3,}")

fun String.sanitizeId(
    fallback: String = "_",
    maxLength: Int? = null,
): String {
    val sanitized = UnsafeIdRegex.replace(this, "_")
    val capped = if (maxLength != null && maxLength > 0) sanitized.take(maxLength) else sanitized
    return capped.ifBlank { fallback }
}

fun cleanSynopsisCopy(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    return raw
        .replace(TrailingSourceRegex, "")
        .replace(MultipleNewlinesRegex, "\n\n")
        .trim()
        .takeIf { it.isNotBlank() }
}
