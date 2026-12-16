package com.nexusforge.studio.richcontent

enum class Script { NONE, SUP, SUB }

sealed interface MathItem

/** A piece of math text with its styling. [bar] draws an overline (\bar, \overline). */
data class MathRun(
    val text: String,
    val script: Script = Script.NONE,
    val italic: Boolean = false,
    val bold: Boolean = false,
    val bar: Boolean = false
) : MathItem {
    /** The text with the overline applied as combining characters, which is how it is drawn in a Text. */
    fun shown(): String = if (!bar) text else buildString { for (c in text) { append(c); if (!c.isWhitespace()) append('\u0305') } }
}

data class MathFrac(val num: List<MathItem>, val den: List<MathItem>) : MathItem
data class MathSqrt(val body: List<MathItem>, val index: List<MathItem>? = null) : MathItem
object MathBreak : MathItem

/**
 * A small native LaTeX subset: enough for Boolean algebra, physics and networking notes (Greek letters, fractions,
 * roots, sub/superscripts, overlines, sums, logic and relation symbols, \text{}). Unknown commands degrade to
 * their name instead of failing, so a reply never loses text because of an exotic macro.
 */
object LatexParser {

    private val SYMBOLS: Map<String, String> = mapOf(
        "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ", "epsilon" to "ε", "varepsilon" to "ε", "zeta" to "ζ", "eta" to "η",
        "theta" to "θ", "vartheta" to "ϑ", "iota" to "ι", "kappa" to "κ", "lambda" to "λ", "mu" to "μ", "nu" to "ν", "xi" to "ξ", "pi" to "π",
        "rho" to "ρ", "sigma" to "σ", "tau" to "τ", "upsilon" to "υ", "phi" to "φ", "varphi" to "φ", "chi" to "χ", "psi" to "ψ", "omega" to "ω",
        "Gamma" to "Γ", "Delta" to "Δ", "Theta" to "Θ", "Lambda" to "Λ", "Xi" to "Ξ", "Pi" to "Π", "Sigma" to "Σ", "Phi" to "Φ", "Psi" to "Ψ", "Omega" to "Ω",
        "cdot" to "⋅", "times" to " × ", "div" to " ÷ ", "pm" to " ± ", "mp" to " ∓ ", "ast" to "∗", "star" to "⋆", "circ" to "∘", "bullet" to "•",
        "sum" to "∑", "prod" to "∏", "int" to "∫", "oint" to "∮", "partial" to "∂", "nabla" to "∇", "infty" to "∞", "emptyset" to "∅", "varnothing" to "∅",
        "forall" to "∀", "exists" to "∃", "neg" to "¬", "lnot" to "¬", "land" to " ∧ ", "wedge" to " ∧ ", "lor" to " ∨ ", "vee" to " ∨ ",
        "oplus" to " ⊕ ", "otimes" to " ⊗ ", "cup" to " ∪ ", "cap" to " ∩ ", "setminus" to " ∖ ",
        "in" to " ∈ ", "notin" to " ∉ ", "subset" to " ⊂ ", "subseteq" to " ⊆ ", "supset" to " ⊃ ", "supseteq" to " ⊇ ",
        "leq" to " ≤ ", "le" to " ≤ ", "geq" to " ≥ ", "ge" to " ≥ ", "neq" to " ≠ ", "ne" to " ≠ ", "approx" to " ≈ ", "equiv" to " ≡ ", "sim" to " ∼ ",
        "propto" to " ∝ ", "ll" to " ≪ ", "gg" to " ≫ ",
        "to" to " → ", "rightarrow" to " → ", "leftarrow" to " ← ", "leftrightarrow" to " ↔ ", "Rightarrow" to " ⇒ ", "Leftarrow" to " ⇐ ",
        "Leftrightarrow" to " ⇔ ", "implies" to " ⟹ ", "iff" to " ⟺ ", "mapsto" to " ↦ ", "uparrow" to "↑", "downarrow" to "↓",
        "dots" to "…", "ldots" to "…", "cdots" to "⋯", "vdots" to "⋮", "ddots" to "⋱", "angle" to "∠", "degree" to "°", "prime" to "′",
        "mid" to "∣", "langle" to "⟨", "rangle" to "⟩", "lbrace" to "{", "rbrace" to "}", "lfloor" to "⌊", "rfloor" to "⌋", "lceil" to "⌈", "rceil" to "⌉",
        "quad" to "  ", "qquad" to "    ", "," to " ", ";" to " ", ":" to " ", "!" to "", " " to " ",
        "{" to "{", "}" to "}", "|" to "‖", "%" to "%", "$" to "$", "&" to "&", "#" to "#", "_" to "_"
    )

    private val FUNCTIONS = setOf("log", "ln", "lg", "sin", "cos", "tan", "cot", "sec", "csc", "arcsin", "arccos", "arctan", "sinh", "cosh", "tanh",
        "min", "max", "lim", "exp", "det", "gcd", "arg", "deg", "dim", "ker", "mod", "sup", "inf")

    private val ACCENTS = mapOf("hat" to "\u0302", "widehat" to "\u0302", "vec" to "\u20D7", "tilde" to "\u0303", "widetilde" to "\u0303", "dot" to "\u0307", "ddot" to "\u0308", "check" to "\u030C")

    fun parse(src: String): List<MathItem> {
        val p = Parser(src.trim())
        return p.sequence(null)
    }

    private class Parser(val s: String) {
        var i = 0

        fun sequence(until: Char?): List<MathItem> {
            val out = ArrayList<MathItem>()
            while (i < s.length) {
                val c = s[i]
                if (until != null && c == until) { i++; return out }
                when {
                    c == '{' -> { i++; out += sequence('}') }
                    c == '}' -> { i++ } // stray
                    c == '^' || c == '_' -> {
                        i++
                        val arg = atom()
                        out += scripted(arg, if (c == '^') Script.SUP else Script.SUB)
                    }
                    c == '\\' -> command(out)
                    c.isWhitespace() -> i++
                    c.isLetter() -> { out += MathRun(c.toString(), italic = true); i++ }
                    c.isDigit() || c == '.' && i + 1 < s.length && s[i + 1].isDigit() -> {
                        val st = i
                        while (i < s.length && (s[i].isDigit() || (s[i] == '.' && i + 1 < s.length && s[i + 1].isDigit()))) i++
                        out += MathRun(s.substring(st, i))
                    }
                    c == '=' || c == '<' || c == '>' -> { out += MathRun(" $c "); i++ }
                    c == '+' -> { out += MathRun(if (out.isEmpty()) "+" else " + "); i++ }
                    c == '-' -> { out += MathRun(if (out.isEmpty()) "−" else " − "); i++ }
                    c == ',' -> { out += MathRun(", "); i++ }
                    c == '\'' -> { out += MathRun("′"); i++ }
                    else -> { out += MathRun(c.toString()); i++ }
                }
            }
            return out
        }

        /** One argument: a {group}, a \command, or a single character. */
        fun atom(): List<MathItem> {
            while (i < s.length && s[i].isWhitespace()) i++
            if (i >= s.length) return emptyList()
            val c = s[i]
            return when {
                c == '{' -> { i++; sequence('}') }
                c == '\\' -> { val tmp = ArrayList<MathItem>(); command(tmp); tmp }
                c.isLetter() -> { i++; listOf(MathRun(c.toString(), italic = true)) }
                c.isDigit() -> { i++; listOf(MathRun(c.toString())) }
                else -> { i++; listOf(MathRun(c.toString())) }
            }
        }

        fun scripted(items: List<MathItem>, sc: Script): List<MathItem> = items.map {
            when (it) {
                is MathRun -> if (it.script == Script.NONE) it.copy(script = sc, italic = it.italic) else it
                is MathFrac -> MathRun(flat(listOf(it)), script = sc)
                is MathSqrt -> MathRun(flat(listOf(it)), script = sc)
                else -> it
            }
        }

        fun rawGroup(): String {
            while (i < s.length && s[i].isWhitespace()) i++
            if (i >= s.length) return ""
            if (s[i] != '{') { val c = s[i]; i++; return c.toString() }
            i++
            var depth = 1
            val st = i
            while (i < s.length && depth > 0) {
                if (s[i] == '{') depth++ else if (s[i] == '}') depth--
                i++
            }
            return s.substring(st, (i - 1).coerceAtLeast(st))
        }

        fun command(out: MutableList<MathItem>) {
            i++ // the backslash
            if (i >= s.length) return
            if (!s[i].isLetter()) { // \, \{ \\ …
                val ch = s[i]; i++
                if (ch == '\\') { out += MathBreak; return }
                out += MathRun(SYMBOLS[ch.toString()] ?: ch.toString())
                return
            }
            val st = i
            while (i < s.length && s[i].isLetter()) i++
            val name = s.substring(st, i)
            when (name) {
                "frac", "dfrac", "tfrac" -> { val a = atom(); val b = atom(); out += MathFrac(a, b) }
                "sqrt" -> {
                    var index: List<MathItem>? = null
                    if (i < s.length && s[i] == '[') { val e = s.indexOf(']', i); if (e > 0) { index = Parser(s.substring(i + 1, e)).sequence(null); i = e + 1 } }
                    out += MathSqrt(atom(), index)
                }
                "text", "mbox", "textrm", "textit" -> out += MathRun(rawGroup())            // keeps its spaces: \text{ and }
                "mathrm", "operatorname", "mathit" -> out += MathRun(rawGroup().trim())
                "textbf", "mathbf", "boldsymbol", "bm" -> out += Parser(rawGroup()).sequence(null).map { if (it is MathRun) it.copy(bold = true) else it }
                "bar", "overline" -> out += atom().map { if (it is MathRun) it.copy(bar = true) else it }
                "underline" -> out += atom()
                "left", "right", "big", "Big", "bigg", "Bigg" -> {
                    while (i < s.length && s[i].isWhitespace()) i++
                    if (i < s.length) {
                        if (s[i] == '.') i++
                        else if (s[i] == '\\') { val tmp = ArrayList<MathItem>(); command(tmp); out += tmp }
                        else { out += MathRun(s[i].toString()); i++ }
                    }
                }
                "begin", "end" -> rawGroup() // environments aren't supported; their text still shows
                else -> when {
                    name in ACCENTS -> out += atom().map { if (it is MathRun) it.copy(text = it.text + ACCENTS[name]) else it }
                    name in FUNCTIONS -> out += MathRun(name + if (name in setOf("lim", "min", "max", "sup", "inf")) "" else "\u2009")
                    name in SYMBOLS -> out += MathRun(SYMBOLS.getValue(name))
                    else -> out += MathRun(name)
                }
            }
        }

    }

    /** Flattens items to one string, as inline text would show them (fractions become a/b, roots √(…)). */
    fun flat(items: List<MathItem>): String = buildString {
        for (it in items) when (it) {
            is MathRun -> append(it.shown())
            is MathFrac -> {
                val n = flat(it.num); val d = flat(it.den)
                append(if (n.length > 1) "($n)" else n).append('⁄').append(if (d.length > 1) "($d)" else d)
            }
            is MathSqrt -> append("√(").append(flat(it.body)).append(')')
            MathBreak -> append('\n')
        }
    }

    /** Inline math as runs only (fractions and roots flattened into text runs). */
    fun inlineRuns(items: List<MathItem>): List<MathRun> = items.flatMap {
        when (it) {
            is MathRun -> listOf(it)
            is MathFrac -> listOf(MathRun(flat(listOf(it))))
            is MathSqrt -> listOf(MathRun(flat(listOf(it))))
            MathBreak -> listOf(MathRun(" "))
        }
    }
}
