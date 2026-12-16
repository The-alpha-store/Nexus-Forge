package com.nexusforge.studio.richcontent

data class QuizQuestion(val question: String, val options: List<String>, val correct: Int, val explanation: String)

/**
 * The quiz state machine. All of its state lives in a [ComponentStateStore] under the quiz id, so it survives
 * recomposition, streaming updates and scrolling, and two quizzes in one message never interfere.
 */
class QuizEngine(private val quizId: String, val questions: List<QuizQuestion>, private val store: ComponentStateStore) {
    private val kIndex get() = "$quizId.i"
    private val kSubmitted get() = "$quizId.done"
    private fun kAnswer(q: Int) = "$quizId.a.$q"

    val total: Int get() = questions.size
    var index: Int
        get() = store.getInt(kIndex, 0).coerceIn(0, (total - 1).coerceAtLeast(0))
        private set(v) { store.setInt(kIndex, v.coerceIn(0, (total - 1).coerceAtLeast(0))) }

    val submitted: Boolean get() = store.getBool(kSubmitted)
    fun answer(q: Int): Int? = store.get(kAnswer(q))?.toIntOrNull()?.takeIf { it in questions.getOrNull(q)?.options?.indices ?: IntRange.EMPTY }
    val answeredCount: Int get() = questions.indices.count { answer(it) != null }
    val allAnswered: Boolean get() = total > 0 && answeredCount == total

    /** Choosing is only allowed until the quiz is submitted. Choosing again replaces the earlier choice. */
    fun select(q: Int, option: Int) {
        if (submitted || q !in questions.indices || option !in questions[q].options.indices) return
        store.setInt(kAnswer(q), option)
    }
    fun next() { if (index < total - 1) index += 1 }
    fun previous() { if (index > 0) index -= 1 }
    fun goTo(q: Int) { index = q }

    fun submit(): Boolean { if (!allAnswered) return false; store.setBool(kSubmitted, true); return true }
    fun isCorrect(q: Int): Boolean = answer(q) == questions.getOrNull(q)?.correct
    val score: Int get() = if (submitted) questions.indices.count { isCorrect(it) } else 0
    val percent: Int get() = if (total == 0) 0 else (score * 100.0 / total).let { Math.round(it).toInt() }

    fun restart() { store.clearPrefix("$quizId.") }

    companion object {
        fun from(c: Component): List<QuizQuestion> = c.maps("questions").map { q ->
            QuizQuestion(q.s("question").orEmpty(), q.strs("options"), q.n("correct")?.toInt() ?: 0, q.s("explanation").orEmpty())
        }
    }
}

/** Combinational logic for the MUX / DEMUX simulations, computed locally from the same equations that are displayed. */
object LogicSim {

    data class DemuxRow(val d: Boolean, val s1: Boolean, val s0: Boolean, val y: List<Boolean>) {
        /** Index of the one output carrying D, or null when D = 0 (all outputs low). */
        val active: Int? get() = y.indexOfFirst { it }.takeIf { it >= 0 }
    }

    /** 1-to-4 demultiplexer:  Y0 = D·S1'·S0'   Y1 = D·S1'·S0   Y2 = D·S1·S0'   Y3 = D·S1·S0 */
    fun demux(d: Boolean, s1: Boolean, s0: Boolean): List<Boolean> = listOf(
        d && !s1 && !s0,
        d && !s1 && s0,
        d && s1 && !s0,
        d && s1 && s0
    )

    /** All eight (D, S1, S0) combinations in binary counting order, D as the most significant bit. */
    fun demuxTable(): List<DemuxRow> = (0 until 8).map { n ->
        val d = n and 4 != 0; val s1 = n and 2 != 0; val s0 = n and 1 != 0
        DemuxRow(d, s1, s0, demux(d, s1, s0))
    }

    val demuxEquations: List<String> = listOf(
        "Y0 = D · S1' · S0'", "Y1 = D · S1' · S0", "Y2 = D · S1 · S0'", "Y3 = D · S1 · S0"
    )

    /** The selected channel number, 0..3, from S1 (high bit) and S0 (low bit). */
    fun selected(s1: Boolean, s0: Boolean): Int = (if (s1) 2 else 0) + (if (s0) 1 else 0)

    fun bin(b: Boolean): String = if (b) "1" else "0"

    fun explainDemux(d: Boolean, s1: Boolean, s0: Boolean): String {
        val sel = selected(s1, s0)
        return if (d) "S1S0 = ${bin(s1)}${bin(s0)} selects channel $sel, so D = 1 is routed to Y$sel. The other outputs stay 0."
        else "D = 0, so every output stays 0, whatever the select lines (S1S0 = ${bin(s1)}${bin(s0)}) choose."
    }

    // ---- 4-to-1 multiplexer ----

    /** Y = I0·S1'·S0' + I1·S1'·S0 + I2·S1·S0' + I3·S1·S0 */
    fun mux(inputs: List<Boolean>, s1: Boolean, s0: Boolean): Boolean = inputs.getOrElse(selected(s1, s0)) { false }

    val muxEquation: String = "Y = I0·S1'·S0' + I1·S1'·S0 + I2·S1·S0' + I3·S1·S0"

    fun explainMux(inputs: List<Boolean>, s1: Boolean, s0: Boolean): String {
        val sel = selected(s1, s0)
        return "S1S0 = ${bin(s1)}${bin(s0)} selects input I$sel (= ${bin(inputs.getOrElse(sel) { false })}), so Y = ${bin(mux(inputs, s1, s0))}."
    }
}
