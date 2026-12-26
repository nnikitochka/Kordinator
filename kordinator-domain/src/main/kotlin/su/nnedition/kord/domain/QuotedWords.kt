package su.nnedition.kord.domain

import java.util.ArrayList
import java.util.regex.Pattern

/** Разделяет слова, сохраняя содержимое двойных кавычек как единый элемент. */
object QuotedWords {
    private val SPLIT_PATTERN = Pattern.compile("\"([^\"]*)\"|(\\S+)")

    fun split(input: String?): Array<String> {
        if (input == null) return emptyArray()
        val result = ArrayList<String>()
        val matcher = SPLIT_PATTERN.matcher(input)
        while (matcher.find()) result.add(matcher.group(1) ?: matcher.group(2))
        return result.toTypedArray()
    }
}
