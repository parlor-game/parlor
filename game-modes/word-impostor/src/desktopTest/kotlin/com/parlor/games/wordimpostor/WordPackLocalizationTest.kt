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
            assertDistinctItems(ids.map(english::getValue), 20, "${topic.id} English words")
            assertDistinctItems(ids.map(arabic::getValue), 20, "${topic.id} Arabic words")
        }
    }

    @Test
    fun every_pack_has_distinct_normalized_topics_and_questions_in_both_languages() {
        val englishTopics = topicsIn("values")
        val arabicTopics = topicsIn("values-ar")
        val expectedTopics = WordTopic.entries.map { it.id }.toSet()
        assertEquals(expectedTopics, englishTopics.keys)
        assertEquals(expectedTopics, arabicTopics.keys)
        assertDistinctItems(englishTopics.values.toList(), WordTopic.entries.size, "English topics")
        assertDistinctItems(arabicTopics.values.toList(), WordTopic.entries.size, "Arabic topics")

        val englishQuestions = questionsIn("values")
        val arabicQuestions = questionsIn("values-ar")
        val expectedQuestions = WordTopic.entries.flatMap { topic -> WordTopicBank.questions(topic) }.toSet()
        assertEquals(216, expectedQuestions.size)
        assertEquals(expectedQuestions, englishQuestions.keys)
        assertEquals(expectedQuestions, arabicQuestions.keys)
        for (topic in WordTopic.entries) {
            val ids = WordTopicBank.questions(topic)
            assertDistinctItems(ids.map(englishQuestions::getValue), ids.size, "${topic.id} English questions")
            assertDistinctItems(ids.map(arabicQuestions::getValue), ids.size, "${topic.id} Arabic questions")
        }
    }

    private fun assertDistinctItems(items: List<String>, expectedCount: Int, label: String) {
        val normalized = items.map(::normalize)
        assertTrue(normalized.all { it.isNotEmpty() }, label)
        assertEquals(expectedCount, normalized.toSet().size, label)
    }

    private fun normalize(text: String): String = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFKD)
        .replace(Regex("[\\p{M}ـ]"), "")
        .replace('ٱ', 'ا')
        .replace('ى', 'ي')
        .replace('ة', 'ه')
        .replace(Regex("[\\p{P}\\s]+"), " ")
        .trim()

    private fun wordsIn(qualifier: String): Map<String, String> {
        val bankPrefix = "wi_word_"
        val words = stringElementsIn(qualifier)
            .filter { element -> WordTopic.entries.any { element.getAttribute("name").startsWith("$bankPrefix${it.id}_") } }
            .map { it.getAttribute("name").removePrefix(bankPrefix) to it.textContent }
        assertEquals(240, words.size)
        return words.toMap()
    }

    private fun questionsIn(qualifier: String): Map<String, String> {
        val questionPrefix = "wi_question_"
        val questions = stringElementsIn(qualifier)
            .filter { element -> WordTopic.entries.any { element.getAttribute("name").startsWith("$questionPrefix${it.id}_") } }
            .map { it.getAttribute("name").removePrefix(questionPrefix) to it.textContent }
        assertEquals(216, questions.size)
        return questions.toMap()
    }

    private fun topicsIn(qualifier: String): Map<String, String> {
        val topicPrefix = "wi_topic_"
        val topics = stringElementsIn(qualifier)
            .filter { element -> element.getAttribute("name").startsWith(topicPrefix) }
            .map { it.getAttribute("name").removePrefix(topicPrefix) to it.textContent }
        assertEquals(WordTopic.entries.size, topics.size)
        return topics.toMap()
    }

    private fun stringElementsIn(qualifier: String): List<Element> {
        val relative = "src/commonMain/composeResources/$qualifier/strings.xml"
        val file = File(relative).takeIf(File::isFile) ?: File("game-modes/word-impostor", relative)
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val strings = document.getElementsByTagName("string")
        return (0 until strings.length).map { strings.item(it) as Element }
    }
}
