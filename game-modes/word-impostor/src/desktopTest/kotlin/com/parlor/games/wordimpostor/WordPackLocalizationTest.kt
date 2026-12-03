package com.parlor.games.wordimpostor

import com.parlor.games.wordimpostor.domain.WordTopic
import com.parlor.games.wordimpostor.domain.WordTopicBank
import org.w3c.dom.Element
import java.io.File
import java.text.Normalizer
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WordPackLocalizationTest {
    @Test
    fun every_pack_has_twenty_distinct_normalized_words_in_both_languages() {
        val english = wordsIn("values")
        val arabic = wordsIn("values-ar")
        val expected = WordTopic.entries.flatMap { topic -> WordTopicBank.words(topic).map { it.id } }.toSet()
        assertEquals(240, expected.size)
        assertEquals(expected, english.keys)
        assertEquals(expected, arabic.keys)
        for (topic in WordTopic.entries) {
            val ids = WordTopicBank.words(topic).map { it.id }
            assertDistinctWords(ids.map(english::getValue), "${topic.id} English")
            assertDistinctWords(ids.map(arabic::getValue), "${topic.id} Arabic")
        }
    }

    private fun assertDistinctWords(words: List<String>, pack: String) {
        val normalized = words.map(::normalize)
        assertTrue(normalized.all { it.isNotEmpty() }, pack)
        assertEquals(20, normalized.toSet().size, pack)
    }

    private fun normalize(text: String): String = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFKD)
        .replace(Regex("[\\p{M}ـ]"), "")
        .replace('ٱ', 'ا')
        .replace('ى', 'ي')
        .replace('ة', 'ه')
        .replace(Regex("[\\p{P}\\s]+"), " ")
        .trim()

    private fun wordsIn(qualifier: String): Map<String, String> {
        val relative = "src/commonMain/composeResources/$qualifier/strings.xml"
        val file = File(relative).takeIf(File::isFile) ?: File("game-modes/word-impostor", relative)
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val strings = document.getElementsByTagName("string")
        val bankPrefix = "wi_word_"
        val words = (0 until strings.length).map { strings.item(it) as Element }
            .filter { element -> WordTopic.entries.any { element.getAttribute("name").startsWith("$bankPrefix${it.id}_") } }
            .map { it.getAttribute("name").removePrefix(bankPrefix) to it.textContent }
        assertEquals(240, words.size)
        return words.toMap()
    }
}
