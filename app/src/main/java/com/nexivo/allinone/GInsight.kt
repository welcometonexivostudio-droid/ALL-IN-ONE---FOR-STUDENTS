package com.nexivo.allinone

object GInsight {
    private val STOP = setOf("that", "this", "with", "from", "have", "been", "were", "will", "would", "could", "should", "their",
        "there", "they", "them", "then", "than", "what", "when", "which", "your", "about", "into", "also", "more", "some", "such",
        "only", "very", "just", "like", "over", "each", "many", "much", "other", "because", "these", "those", "does", "don't")
    private fun lens(t: String) = Regex("[^.!?\\n]+").findAll(t).map { GText.words(it.value) }.filter { it > 0 }.toList()
    fun avg(t: String): Int = lens(t).let { if (it.isEmpty()) 0 else it.sum() / it.size }
    fun longest(t: String): Int = lens(t).maxOrNull() ?: 0
    fun overused(t: String): List<Pair<String, Int>> =
        Regex("[A-Za-z']{4,}").findAll(t.lowercase()).map { it.value }.filter { it !in STOP }
            .groupingBy { it }.eachCount().filter { it.value >= 4 }.toList().sortedByDescending { it.second }.take(5)
}
