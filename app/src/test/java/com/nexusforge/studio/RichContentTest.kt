package com.nexusforge.studio

import com.nexusforge.studio.richcontent.Align
import com.nexusforge.studio.richcontent.Component
import com.nexusforge.studio.richcontent.ComponentRegistry
import com.nexusforge.studio.richcontent.ComponentStateStore
import com.nexusforge.studio.richcontent.ControlValues
import com.nexusforge.studio.richcontent.FormRules
import com.nexusforge.studio.richcontent.LatexParser
import com.nexusforge.studio.richcontent.LogicSim
import com.nexusforge.studio.richcontent.MathFrac
import com.nexusforge.studio.richcontent.MathRun
import com.nexusforge.studio.richcontent.QuizEngine
import com.nexusforge.studio.richcontent.QuizQuestion
import com.nexusforge.studio.richcontent.RichBlock
import com.nexusforge.studio.richcontent.RichContentParser
import com.nexusforge.studio.richcontent.Script
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RichContentTest {
    private fun comp(json: String): Component? = RichContentParser.parseComponent(json).component

    // ---- block splitting -----------------------------------------------------------------------------
    @Test fun splitsFencesComponentsAndText() {
        val b = RichContentParser.splitBlocks("Intro\n```kotlin\nval a = 1\n```\n```ui\n{\"type\":\"callout\",\"body\":\"x\"}\n```\nOutro")
        assertEquals(4, b.size)
        assertTrue(b[0] is RichBlock.Markdown); assertTrue(b[1] is RichBlock.Code); assertTrue(b[2] is RichBlock.Ui); assertTrue(b[3] is RichBlock.Markdown)
    }
    @Test fun plainJsonFenceIsCodeNotComponent() {
        val b = RichContentParser.splitBlocks("```json\n{\"type\":\"switch\",\"label\":\"x\"}\n```")
        assertTrue(b.single() is RichBlock.Code)
    }
    @Test fun unclosedUiFenceIsOpen() {
        val b = RichContentParser.splitBlocks("```ui\n{\"type\":\"quiz\"")
        assertTrue((b.single() as RichBlock.Ui).open)
    }
    @Test fun displayMathSingleAndMultiLine() {
        assertEquals("A \\cdot B", (RichContentParser.splitBlocks("\$\$A \\cdot B\$\$").single() as RichBlock.DisplayMath).expr)
        val multi = RichContentParser.splitBlocks("before\n\$\$\\frac{a}{b}\n\$\$\nafter")
        assertEquals(3, multi.size); assertEquals("\\frac{a}{b}", (multi[1] as RichBlock.DisplayMath).expr)
    }
    @Test fun displayMathEndingOnNextLine() {
        val b = RichContentParser.splitBlocks("\$\$D_{prop} = x\n\$\$")
        assertEquals("D_{prop} = x", (b.single() as RichBlock.DisplayMath).expr)
    }
    @Test fun imagesBecomeAGallery() {
        val b = RichContentParser.splitBlocks("![a](https://x.io/1.png)\n![b](https://x.io/2.png \"cap\")")
        val imgs = (b.single() as RichBlock.Images).images
        assertEquals(2, imgs.size); assertEquals("cap", imgs[1].caption)
    }
    @Test fun imageInsideTextStaysText() { assertTrue(RichContentParser.splitBlocks("see ![a](https://x.io/1.png) here").single() is RichBlock.Markdown) }

    // ---- tables --------------------------------------------------------------------------------------
    @Test fun tableWithSingleDashSeparator() {
        val t = RichContentParser.parseTable("| A | B |\n|:-:|--:|\n| 1 | 2 |".split("\n"), 0)!!
        assertEquals(listOf(Align.CENTER, Align.RIGHT), t.aligns); assertEquals(listOf("1", "2"), t.rows[0]); assertEquals(3, t.consumed)
    }
    @Test fun tableAlignmentsAllThree() {
        val t = RichContentParser.parseTable(listOf("a|b|c", ":--|:-:|--:", "1|2|3"), 0)!!
        assertEquals(listOf(Align.LEFT, Align.CENTER, Align.RIGHT), t.aligns)
    }
    @Test fun tableKeepsPipesInCodeAndMath() {
        val t = RichContentParser.parseTable(listOf("| x | y |", "|---|---|", "| `a|b` | \$P(A|B)\$ |"), 0)!!
        assertEquals(2, t.rows[0].size); assertEquals("`a|b`", t.rows[0][0])
    }
    @Test fun tablePadsShortRowsAndIgnoresRulesAfterParagraph() {
        val t = RichContentParser.parseTable(listOf("| a | b | c |", "|---|---|---|", "| 1 |"), 0)!!
        assertEquals(listOf("1", "", ""), t.rows[0])
        assertNull(RichContentParser.parseTable(listOf("foo | bar", "---"), 0))
    }
    @Test fun truthTableWithMathCells() {
        val lines = listOf("| \$A\$ | \$B\$ | AND |", "| :-: | :-: | :-: |", "| \$0\$ | \$1\$ | \$0\$ |")
        assertEquals(3, RichContentParser.parseTable(lines, 0)!!.columns)
    }

    // ---- component parsing & validation --------------------------------------------------------------
    @Test fun lenientJsonRepair() {
        assertNotNull(comp("{\"type\":\"callout\", // note\n \"body\":\"hi\",}"))
        assertNotNull(comp("{\"type\":\"choices\",\"options\":[\"a\",\"b\",],}"))
    }
    @Test fun malformedAndUnknownAreRejected() {
        assertNull(comp("{\"type\":\"callout\""))
        assertNull(comp("{\"type\":\"script\",\"code\":\"x\"}"))
        assertNull(comp("[1,2]"))
        assertFalse(RichContentParser.parseComponent("{\"type\":\"nope\"}").problems.isEmpty())
    }
    @Test fun unsupportedVersionRejected() { assertNull(comp("{\"type\":\"callout\",\"v\":2,\"body\":\"x\"}")) }
    @Test fun aliasesMapToCanonicalTypes() {
        assertEquals("dropdown", comp("{\"type\":\"select\",\"options\":[\"a\",\"b\"]}")!!.type)
        assertEquals("switch", comp("{\"type\":\"toggle\",\"label\":\"x\"}")!!.type)
        assertEquals("radio", comp("{\"type\":\"radio_group\",\"options\":[\"a\",\"b\"]}")!!.type)
        assertEquals("expandable", comp("{\"type\":\"details\",\"title\":\"t\",\"body\":\"b\"}")!!.type)
        assertEquals("text", ComponentRegistry.canonical("Text-Input"))
    }
    @Test fun idsAreStableAndUnique() {
        val json = "{\"type\":\"panel\",\"children\":[{\"type\":\"switch\",\"label\":\"a\"},{\"type\":\"switch\",\"label\":\"b\"},{\"type\":\"switch\",\"id\":\"x\",\"label\":\"c\"},{\"type\":\"switch\",\"id\":\"x\",\"label\":\"d\"}]}"
        val ids1 = comp(json)!!.flatten().map { it.id }; val ids2 = comp(json)!!.flatten().map { it.id }
        assertEquals(ids1, ids2); assertEquals(ids1.size, ids1.toSet().size)
    }
    @Test fun nestedComponentsInsideForms() {
        val c = comp("""{"type":"form","title":"Reg","steps":[
          {"title":"Personal","fields":[{"type":"text","id":"name","label":"Name","required":true},{"type":"text","id":"email","label":"Email","format":"email"}]},
          {"title":"Study","fields":[{"type":"dropdown","id":"prog","label":"Programme","options":["CS","IT"]},{"type":"radio","id":"g","label":"Gender","options":["F","M"]},{"type":"date","id":"dob","label":"DOB"}]}]}""")!!
        assertEquals("form", c.type); assertEquals(2, c.children.size)
        assertEquals(listOf("text", "text"), c.children[0].children.map { it.type })
        assertEquals(listOf("dropdown", "radio", "date"), c.children[1].children.map { it.type })
    }
    @Test fun flatFormBecomesOneStep() {
        val c = comp("""{"type":"form","fields":[{"type":"text","label":"Name"},{"type":"switch","label":"Agree"}]}""")!!
        assertEquals(1, c.children.size); assertEquals("step", c.children[0].type)
    }
    @Test fun panelDropsBadChildButKeepsGoodOnes() {
        val r = RichContentParser.parseComponent("""{"type":"panel","children":[{"type":"switch","label":"ok"},{"type":"bogus"},{"type":"slider","min":5,"max":1}]}""")
        assertEquals(1, r.component!!.children.size); assertEquals(2, r.problems.size)
    }
    @Test fun panelWithNoValidChildrenIsRejected() { assertNull(comp("""{"type":"panel","children":[{"type":"bogus"}]}""")) }
    @Test fun depthAndSizeLimits() {
        var deep = "{\"type\":\"callout\",\"body\":\"x\"}"
        repeat(8) { deep = "{\"type\":\"panel\",\"children\":[$deep]}" }
        assertNull(comp(deep))
        val many = (1..100).joinToString(",") { "{\"type\":\"switch\",\"label\":\"s$it\"}" }
        assertTrue(comp("{\"type\":\"panel\",\"children\":[$many]}")!!.children.size <= 30)
    }
    @Test fun quizMultiQuestionNormalizesCorrectFormats() {
        val c = comp("""{"type":"quiz","questions":[
          {"question":"q1","options":["a","b","c"],"correct":2},
          {"question":"q2","options":["a","b"],"answer":"B"},
          {"question":"q3","options":["x","yes"],"correctAnswer":"yes"},
          {"question":"bad","options":["a"],"correct":0}]}""")!!
        val qs = QuizEngine.from(c)
        assertEquals(3, qs.size); assertEquals(listOf(2, 1, 1), qs.map { it.correct })
    }
    @Test fun legacySingleQuizStillWorks() { assertEquals(1, QuizEngine.from(comp("""{"type":"quiz","question":"q","options":["a","b"],"correct":1}""")!!).size) }

    @Test fun chartShapesAreRecognised() {
        // series
        assertEquals("line", comp("""{"type":"chart","kind":"line","labels":["a","b"],"series":[{"name":"s","values":[1,2]}]}""")!!.str("kind"))
        // chart.js style
        val cj = comp("""{"type":"line_chart","labels":["Jan","Feb"],"datasets":[{"label":"A","data":[1,2]},{"label":"B","data":[3,4]}]}""")!!
        assertEquals("line", cj.str("kind")); assertEquals(2, cj.maps("series").size)
        // pie from label/value pairs
        val pie = comp("""{"type":"pie","kind":"pie","data":[{"label":"Pass","value":80},{"label":"Fail","value":20}]}""")
        assertEquals("pie", pie!!.str("kind")); assertEquals(listOf("Pass", "Fail"), pie.strs("labels"))
        // plain values
        assertNotNull(comp("""{"type":"chart","values":[1,2,3]}"""))
        assertNull(comp("""{"type":"chart","series":[{"values":[]}]}"""))
    }
    @Test fun chartDatasetSwitcher() {
        val c = comp("""{"type":"chart","kind":"bar","datasets":[{"name":"2024","labels":["a","b"],"series":[{"name":"x","values":[1,2]}]},{"name":"2025","labels":["a","b"],"series":[{"name":"x","values":[3,4]}]}]}""")!!
        assertEquals(2, c.maps("datasets").size)
    }
    @Test fun flowAcceptsManyEdgeShapes() {
        val c = comp("""{"type":"network","nodes":["Router","Switch",{"id":"pc","label":"PC"}],"edges":[["Router","Switch"],{"source":"Switch","target":"pc","label":"LAN"},"Router->pc"]}""")!!
        assertEquals("network", c.str("kind")); assertEquals(3, c.maps("edges").size)
    }
    @Test fun imageRequiresHttps() {
        assertNull(comp("""{"type":"image","url":"http://x.io/a.png"}"""))
        assertNull(comp("""{"type":"image","url":"javascript:alert(1)"}"""))
        assertNotNull(comp("""{"type":"image","url":"https://x.io/a.png","alt":"a"}"""))
        assertEquals(1, comp("""{"type":"gallery","images":["https://x.io/a.png","ftp://bad"]}""")!!.maps("images").size)
    }
    @Test fun simulationKinds() {
        assertEquals("demux", comp("""{"type":"demux"}""")!!.str("kind"))
        assertEquals("mux", comp("""{"type":"simulation","kind":"mux4to1"}""")!!.str("kind"))
        assertNull(comp("""{"type":"simulation","kind":"radar"}"""))
    }
    @Test fun textVersusParagraph() {
        assertEquals("text", comp("""{"type":"text","label":"IP address"}""")!!.type)
        assertEquals("markdown", comp("""{"type":"text","content":"Hello **there**"}""")!!.type)
    }
    @Test fun buttonActionsAreInferredAndLinksChecked() {
        assertEquals("toggle", comp("""{"type":"button","label":"Connect","toggleLabel":"Disconnect"}""")!!.str("action"))
        assertEquals("send", comp("""{"type":"button","label":"Go","value":"hello"}""")!!.str("action"))
        assertNull(comp("""{"type":"button","label":"Go","action":"open","value":"javascript:x"}"""))
    }

    // ---- state store & streaming ---------------------------------------------------------------------
    @Test fun stateSurvivesReparsingTheSameBlock() {
        val json = "{\"type\":\"panel\",\"children\":[{\"type\":\"switch\",\"label\":\"Wi-Fi\"},{\"type\":\"slider\",\"label\":\"bw\",\"min\":0,\"max\":100}]}"
        val store = ComponentStateStore()
        val first = comp(json)!!
        store.setBool(first.children[0].id, true); store.setNum(first.children[1].id, 42.0)
        val second = comp(json)!!            // same text re-parsed, as happens on every streamed token
        assertTrue(store.getBool(second.children[0].id)); assertEquals(42.0, store.getNum(second.children[1].id, 0.0))
    }
    @Test fun twoInstancesOfTheSameComponentDoNotShareState() {
        val a = ComponentStateStore(); val b = ComponentStateStore()
        a.setBool("sw", true); assertFalse(b.getBool("sw"))
    }
    @Test fun storeRoundTripAndClear() {
        val s = ComponentStateStore(); s.set("a", "1"); s.setList("l", listOf("x", "y")); s.set("q.1", "z")
        val r = ComponentStateStore.restore(s.flat(), HashMap())
        assertEquals(listOf("x", "y"), r.getList("l")); r.clearPrefix("q."); assertFalse(r.has("q.1")); assertTrue(r.has("a"))
    }
    @Test fun incompleteStreamedPayloadIsNotParsed() {
        val partial = "```ui\n{\"type\":\"quiz\",\"questions\":[{\"question\":\"Wh"
        val b = RichContentParser.splitBlocks(partial).single() as RichBlock.Ui
        assertTrue(b.open)            // the UI shows "Preparing…" and never tries to render half a payload
        assertNull(comp(b.raw))       // and it genuinely isn't valid yet
    }
    @Test fun truncatedReplyIsCutBackToBeforeTheOpenBlock() {
        val (text, cut) = RichContentParser.withoutOpenFence("Intro\n\n```ui\n{\"type\":\"chart\",")
        assertTrue(cut); assertEquals("Intro", text)
        assertEquals("a\n```kotlin\nx\n```\nb" to false, RichContentParser.withoutOpenFence("a\n```kotlin\nx\n```\nb"))
    }

    // ---- quiz engine ---------------------------------------------------------------------------------
    private fun engine(store: ComponentStateStore = ComponentStateStore()) = QuizEngine("q", listOf(
        QuizQuestion("1?", listOf("a", "b", "c"), 1, "e1"), QuizQuestion("2?", listOf("a", "b"), 0, "e2"), QuizQuestion("3?", listOf("a", "b"), 1, "")
    ), store)

    @Test fun quizNavigationAnswersAndScoring() {
        val q = engine()
        assertEquals(0, q.index); q.previous(); assertEquals(0, q.index)
        q.select(0, 1); q.next(); q.select(1, 1); q.next(); q.select(2, 1)
        assertEquals(2, q.index); q.next(); assertEquals(2, q.index)
        assertTrue(q.allAnswered); assertEquals(3, q.answeredCount)
        assertEquals(0, q.score)                    // no score before submitting
        assertTrue(q.submit()); assertTrue(q.submitted)
        assertEquals(2, q.score); assertEquals(67, q.percent)
        assertTrue(q.isCorrect(0)); assertFalse(q.isCorrect(1))
    }
    @Test fun quizCannotSubmitIncompleteOrChangeAfterSubmit() {
        val q = engine(); q.select(0, 0)
        assertFalse(q.submit()); assertFalse(q.submitted)
        q.select(1, 0); q.select(2, 0); q.submit()
        q.select(0, 1); assertEquals(0, q.answer(0))    // locked
    }
    @Test fun quizChangingAnAnswerReplacesIt() { val q = engine(); q.select(0, 0); q.select(0, 2); assertEquals(2, q.answer(0)) }
    @Test fun quizAnswersPreservedWhenNavigatingBack() { val q = engine(); q.select(0, 2); q.next(); q.previous(); assertEquals(2, q.answer(0)) }
    @Test fun quizRestartClearsOnlyThisQuiz() {
        val store = ComponentStateStore(); val a = engine(store); store.set("other.x", "keep")
        a.select(0, 1); a.select(1, 0); a.select(2, 1); a.submit(); a.restart()
        assertEquals(0, a.answeredCount); assertFalse(a.submitted); assertEquals(0, a.index); assertEquals("keep", store.get("other.x"))
    }
    @Test fun quizRejectsOutOfRangeOptions() { val q = engine(); q.select(0, 9); q.select(7, 0); assertNull(q.answer(0)) }
    @Test fun quizStateIsSharedThroughTheStoreSoItSurvivesRecomposition() {
        val store = ComponentStateStore(); engine(store).select(0, 2)
        assertEquals(2, engine(store).answer(0))        // a brand-new engine over the same store sees the same answer
    }

    // ---- DEMUX / MUX ---------------------------------------------------------------------------------
    @Test fun demuxEquationsExactly() {
        // Y0 = D·S1'·S0'  Y1 = D·S1'·S0  Y2 = D·S1·S0'  Y3 = D·S1·S0
        assertEquals(listOf(true, false, false, false), LogicSim.demux(true, false, false))
        assertEquals(listOf(false, true, false, false), LogicSim.demux(true, false, true))
        assertEquals(listOf(false, false, true, false), LogicSim.demux(true, true, false))
        assertEquals(listOf(false, false, false, true), LogicSim.demux(true, true, true))
        for (s1 in listOf(false, true)) for (s0 in listOf(false, true)) assertEquals(listOf(false, false, false, false), LogicSim.demux(false, s1, s0))
    }
    @Test fun demuxTableHasAllEightCombinationsInOrder() {
        val t = LogicSim.demuxTable()
        assertEquals(8, t.size)
        assertEquals((0 until 8).toList(), t.map { (if (it.d) 4 else 0) + (if (it.s1) 2 else 0) + (if (it.s0) 1 else 0) })
        assertEquals(8, t.map { Triple(it.d, it.s1, it.s0) }.toSet().size)     // no duplicates
        assertTrue(t.all { r -> r.y.count { it } <= 1 })                       // at most one output is ever high
        assertEquals(4, t.count { it.active != null })                         // only the four D=1 rows drive an output
    }
    @Test fun demuxSelectsAndExplains() {
        assertEquals(2, LogicSim.selected(true, false)); assertEquals(3, LogicSim.selected(true, true))
        assertTrue(LogicSim.explainDemux(true, true, false).contains("Y2"))
        assertTrue(LogicSim.explainDemux(false, true, true).contains("D = 0"))
        assertEquals(4, LogicSim.demuxEquations.size)
    }
    @Test fun muxPicksTheSelectedInput() {
        val ins = listOf(false, true, false, true)
        assertEquals(false, LogicSim.mux(ins, false, false)); assertEquals(true, LogicSim.mux(ins, false, true))
        assertEquals(false, LogicSim.mux(ins, true, false)); assertEquals(true, LogicSim.mux(ins, true, true))
    }

    // ---- LaTeX ---------------------------------------------------------------------------------------
    private fun flat(s: String) = LatexParser.flat(LatexParser.parse(s))
    @Test fun latexBasics() {
        assertEquals("A⋅B", flat("A \\cdot B"))
        assertEquals("A\u0305", flat("\\bar{A}"))
        assertEquals("A\u0305 + B\u0305", flat("\\bar{A} + \\bar{B}"))
        assertEquals("α + β", flat("\\alpha + \\beta"))
        assertTrue(flat("x \\in \\{0, 1\\}").contains("∈"))
    }
    @Test fun latexScripts() {
        val items = LatexParser.parse("x_i^2")
        val runs = items.filterIsInstance<MathRun>()
        assertEquals(listOf(Script.NONE, Script.SUB, Script.SUP), runs.map { it.script })
        assertEquals(Script.SUB, (LatexParser.parse("D_{prop}").filterIsInstance<MathRun>()).last().script)
    }
    @Test fun latexFractionsAndRoots() {
        assertTrue(LatexParser.parse("\\frac{S}{N}").single() is MathFrac)
        assertEquals("(a + b)⁄c", flat("\\frac{a+b}{c}"))
        assertEquals("√(x)", flat("\\sqrt{x}"))
    }
    @Test fun latexTextKeepsItsSpacesAndFunctionsAreUpright() {
        assertTrue(flat("A = 1 \\quad \\text{ only when both } B").contains(" only when both "))
        val log = LatexParser.parse("\\log_2").filterIsInstance<MathRun>()
        assertTrue(log.first().text.startsWith("log")); assertFalse(log.first().italic)
    }
    @Test fun latexLeftRightAndUnknownCommands() {
        assertEquals("(a)", flat("\\left(a\\right)"))
        assertEquals("foo", flat("\\foo"))
        assertEquals("A\u0305⋅B\u0305 = A\u0305 + B\u0305".replace("⋅", "⋅"), flat("\\overline{A} \\cdot \\overline{B} = \\bar{A} + \\bar{B}").replace(" = ", " = ").let { it.replace("A\u0305⋅B\u0305", "A\u0305⋅B\u0305") })
    }
    @Test fun latexLongRealWorldExpression() {
        val out = flat("\\eta_{max} = \\frac{\\sum_{i=1}^{N} \\alpha_i \\cdot x_i}{2^k - 1}")
        assertTrue(out.contains("η")); assertTrue(out.contains("∑")); assertTrue(out.contains("⁄"))
    }
}

class FormRulesTest {
    private fun c(json: String) = RichContentParser.parseComponent(json).component!!
    private val V = FormRules

    @Test fun requiredText() {
        val f = c("""{"type":"text","label":"Name","required":true}""")
        assertEquals("Required", V.validate(f, "")); assertEquals("Required", V.validate(f, "   ")); assertNull(V.validate(f, "Ada"))
    }
    @Test fun optionalEmptyIsFine() { assertNull(V.validate(c("""{"type":"text","label":"Nick","format":"email"}"""), "")) }
    @Test fun emailFormat() {
        val f = c("""{"type":"text","label":"Email","format":"email","required":true}""")
        assertNull(V.validate(f, "ada@lovelace.org")); assertNotNull(V.validate(f, "ada@")); assertNotNull(V.validate(f, "ada lovelace@x.org")); assertNotNull(V.validate(f, "no-at.org"))
    }
    @Test fun ipv4Format() {
        val f = c("""{"type":"text","label":"IP","format":"ip"}""")
        assertNull(V.validate(f, "192.168.1.10")); assertNotNull(V.validate(f, "256.1.1.1")); assertNotNull(V.validate(f, "1.2.3")); assertNotNull(V.validate(f, "a.b.c.d")); assertNotNull(V.validate(f, "1.2.3.4.5"))
    }
    @Test fun numberIntegerPhoneUrl() {
        assertNull(V.validate(c("""{"type":"text","label":"n","format":"number"}"""), "3.14")); assertNotNull(V.validate(c("""{"type":"text","label":"n","format":"number"}"""), "x"))
        assertNull(V.validate(c("""{"type":"text","label":"n","format":"integer"}"""), "42")); assertNotNull(V.validate(c("""{"type":"text","label":"n","format":"integer"}"""), "4.2"))
        assertNull(V.validate(c("""{"type":"text","label":"p","format":"phone"}"""), "+255 712 345 678")); assertNotNull(V.validate(c("""{"type":"text","label":"p","format":"phone"}"""), "12"))
        assertNull(V.validate(c("""{"type":"text","label":"u","format":"url"}"""), "https://a.dev")); assertNotNull(V.validate(c("""{"type":"text","label":"u","format":"url"}"""), "ftp://a"))
    }
    @Test fun lengthLimits() {
        val f = c("""{"type":"text","label":"x","minLength":3,"maxLength":5}""")
        assertNotNull(V.validate(f, "ab")); assertNull(V.validate(f, "abcd")); assertNotNull(V.validate(f, "abcdef"))
    }
    @Test fun dateRangeAndRequired() {
        val f = c("""{"type":"date","label":"DOB","required":true,"min":"2000-01-01","max":"2010-12-31"}""")
        assertEquals("Choose a date", V.validate(f, "")); assertNotNull(V.validate(f, "1999-12-31")); assertNotNull(V.validate(f, "2011-01-01")); assertNull(V.validate(f, "2005-06-15"))
    }
    @Test fun choiceControlsRequired() {
        assertNotNull(V.validate(c("""{"type":"radio","label":"G","options":["a","b"],"required":true}"""), null))
        assertNull(V.validate(c("""{"type":"radio","label":"G","options":["a","b"],"required":true}"""), "a"))
        assertNotNull(V.validate(c("""{"type":"checkbox","label":"Agree","required":true}"""), "false")); assertNull(V.validate(c("""{"type":"checkbox","label":"Agree","required":true}"""), "true"))
        assertNotNull(V.validate(c("""{"type":"checkbox","options":["a","b"],"required":true}"""), ""))
    }
    @Test fun valuesReadDefaultsThenStoredState() {
        val sw = c("""{"type":"switch","id":"w","label":"Wi-Fi","default":true}""")
        val st = ComponentStateStore()
        assertEquals("On", ControlValues.display(sw, st)); st.setBool("w", false); assertEquals("Off", ControlValues.display(sw, st))
        val sl = c("""{"type":"slider","id":"bw","min":0,"max":100,"default":40,"unit":"Mbps"}""")
        assertEquals("40 Mbps", ControlValues.display(sl, st)); st.setNum("bw", 75.5); assertEquals("75.50 Mbps", ControlValues.display(sl, st))
        val cb = c("""{"type":"checkbox","id":"svc","options":["SSH","HTTP","FTP"],"selected":["SSH"]}""")
        assertEquals("SSH", ControlValues.display(cb, st)); st.setList("svc", listOf("HTTP", "FTP")); assertEquals("HTTP, FTP", ControlValues.display(cb, st)); st.setList("svc", emptyList()); assertEquals("None", ControlValues.display(cb, st))
    }
    @Test fun validateAllUsesPrefixAndReportsPerField() {
        val form = c("""{"type":"form","steps":[{"title":"s","fields":[{"type":"text","id":"n","label":"N","required":true},{"type":"text","id":"e","label":"E","format":"email"}]}]}""")
        val controls = form.flatten().filter { it.type == "text" }
        val st = ComponentStateStore(); st.set("p/e", "bad")
        val errs = FormRules.validateAll(controls, st, "p/")
        assertEquals(setOf("n", "e"), errs.keys); st.set("p/n", "Ada"); st.set("p/e", "a@b.co")
        assertTrue(FormRules.validateAll(controls, st, "p/").isEmpty())
    }
    @Test fun ipHelper() { assertTrue(FormRules.isIPv4("0.0.0.0")); assertFalse(FormRules.isIPv4("01.2.3.-1")) }
}

class SafetyTest {
    @Test fun urlPolicy() {
        val u = com.nexusforge.studio.richcontent.UrlPolicy
        assertEquals("https://a.dev/x?y=1", u.safe(" https://a.dev/x?y=1 ")); assertEquals("mailto:a@b.c", u.safe("mailto:a@b.c"))
        assertNull(u.safe("javascript:alert(1)")); assertNull(u.safe("file:///etc/passwd")); assertNull(u.safe("https:///x")); assertNull(u.safe("https://a b.com")); assertNull(u.safe("intent://x")); assertNull(u.safe("data:text/html,x"))
    }
    @Test fun flowLayersByLongestPathAndSurviveCycles() {
        val L = com.nexusforge.studio.richcontent.FlowLayout
        assertEquals(listOf(listOf("a"), listOf("b"), listOf("c")), L.layers(listOf("a", "b", "c"), listOf("a" to "b", "b" to "c", "a" to "c")))
        assertEquals(listOf(listOf("sw"), listOf("a", "b", "c")), L.layers(listOf("sw", "a", "b", "c"), listOf("sw" to "a", "sw" to "b", "sw" to "c")))
        assertTrue(L.layers(listOf("a", "b", "c"), listOf("a" to "b", "b" to "c", "c" to "a")).isNotEmpty())
    }
}
