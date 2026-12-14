package com.nexivo.allinone

/** Built-in self-test: sentences the checker must catch, and correct sentences it must leave alone. */
object GTest {
    private val CATCH = listOf(
        "Technology have changed our life." to "has", "She don't like tea." to "doesn't", "He go to school." to "goes",
        "They was late." to "were", "The information are useful." to "is", "Students has a test." to "have",
        "I has a pen." to "have", "She have a book." to "has", "People is happy." to "are",
        "Neither of them are ready." to "is", "One of the students are absent." to "is", "Each of the boys have a book." to "has",
        "The teacher don't know." to "doesn't", "My brother have a bike." to "has", "The students was tired." to "were",
        "Education are important." to "is", "A student have to study." to "has", "This are good." to "is",
        "Knowledge are power." to "is", "The new technology have helped us." to "has", "Children is playing." to "are",
        "There is many problems here." to "are", "Yesterday I go to the market." to "went", "Last year she visit Delhi." to "visited",
        "Two days ago he buy a book." to "bought", "I have went there." to "gone", "She has ate lunch." to "eaten",
        "They have saw it." to "seen", "I seen him." to "saw", "He done his work." to "did",
        "He goes to school everyday." to "every day", "Did he went home?" to "go", "Does she goes there?" to "go",
        "Yesterday he is sick." to "was", "Yesterday they are late." to "were", "Last week we do homework." to "did",
        "I think students has too much work." to "have", "The weather are nice." to "is", "Our school have a library." to "has",
        "Everyone have a pen." to "has", "He don't know." to "doesn't", "We was happy." to "were", "She do her work." to "does",
        "They does their work." to "do", "My parents is at home." to "are", "The books is on the table." to "are",
        "Last year my brother visit Delhi." to "visited", "Yesterday the students watch a film." to "watched", "The bus were slow." to "was"
    )
    private val CLEAN = listOf(
        "Does he have a pen?", "Does she want tea?", "Did he go home?", "Can he help us?", "What does she want?", "Where did he go?",
        "Technology has changed our life.", "Students have a test.", "People are happy.", "The students are tired.",
        "The information is useful.", "Neither of them is ready.", "The government have decided.", "The team are winning.",
        "The staff have left.", "Technology and education are important.", "The rich are not always happy.", "The poor have little.",
        "I think the students are ready.", "What technology do you use?", "Yesterday I went to the market.", "She goes to school every day.",
        "He will go to school.", "I have gone there.", "They have seen it.", "The news is good.", "Mathematics is hard.",
        "The data are clear.", "Our teachers are kind.", "James has a book.", "Vikas is my friend.", "Chris was late.",
        "Every student has a book.", "Each student is responsible.", "The people who live here are kind.", "The book that I have is old.",
        "It is a good day.", "The number of students is high.", "A lot of people are here.", "There are many problems.",
        "There is a problem.", "Whenever I go there, I eat.", "Let technology help us.", "Where do the students live?",
        "The students who have passed are happy.", "If he goes home, I will go.", "Is technology good?", "Has she finished?",
        "The children are playing in the park.", "He said he had gone.", "My teacher does not know.", "She doesn't know.",
        "They don't know.", "Does everyone have a pen?", "Did you use to play cricket?", "Can she come with us?", "Will he go tomorrow?",
        "Should we have a test?", "Do you have a pen?", "I do my homework every day.", "We have a big garden.", "The cat has a toy.",
        "My mother is a teacher.", "My brother and sister are at school.", "The school has a big ground.", "Time is money.",
        "Health is wealth.", "She works hard and he plays well.", "Last year I visited Delhi.", "Yesterday we were at home.",
        "He is going to school now.", "They are playing outside.", "What do they want?", "How are the students today?",
        "Why is technology important?", "The teacher gave us homework.", "She has been ill for a week.", "I have eaten my lunch.",
        "He has done his work.", "We have written the essay.", "Many people are afraid of exams.", "Most students are hard-working.",
        "All the students have passed.", "Yesterday the teacher gave a test.", "Yesterday my friend came home.", "A year ago the shop was closed.",
        "Yesterday the students watched a film.", "The campus is big.", "The class are quiet.", "Two years ago the school had a rule that students wear uniforms.", "Some of the books are old.", "The man and his wife are here.", "Both of them are tired."
    )

    fun run(): String {
        val bad = ArrayList<String>()
        for ((t, fix) in CATCH) {
            val r = GRules.check(t, emptySet(), emptySet())
            if (r.none { fix in it.fixes }) bad.add("MISSED: $t  (want \"$fix\")")
        }
        for (t in CLEAN) {
            val r = GRules.check(t, emptySet(), emptySet()).filter { it.kind != GKind.STYLE }
            if (r.isNotEmpty()) bad.add("FALSE ALARM: $t  -> " + r.joinToString { "'${t.substring(it.start, it.end)}'=${it.fixes.firstOrNull()}" })
        }
        val total = CATCH.size + CLEAN.size
        return "Self-test: ${total - bad.size}/$total passed" + if (bad.isEmpty()) "" else "\n" + bad.joinToString("\n")
    }
}
