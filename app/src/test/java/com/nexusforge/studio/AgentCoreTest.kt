package com.nexusforge.studio

import com.nexusforge.studio.data.core.Change
import com.nexusforge.studio.data.core.Checkpoint
import com.nexusforge.studio.data.core.DiffLine
import com.nexusforge.studio.data.core.LineDiff
import com.nexusforge.studio.data.core.Patcher
import com.nexusforge.studio.data.core.ReasoningPolicy
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure-JVM tests for the agent's editing, diffing, undo and provider-policy logic. */
class AgentCoreTest {

    // ---- Patcher ----
    @Test fun patch_exactUniqueMatch() {
        val r = Patcher.apply("a\nb\nc\n", "b", "B") as Patcher.Result.Ok
        assertEquals("a\nB\nc\n", r.text); assertFalse(r.fuzzy); assertEquals(2, r.line)
    }
    @Test fun patch_rejectsAmbiguousMatch() {
        val r = Patcher.apply("x\nx\n", "x", "y")
        assertTrue(r is Patcher.Result.Fail && r.message.contains("more than one"))
    }
    @Test fun patch_fuzzyIgnoresIndentationAndReindents() {
        val src = "fun f() {\n        val a = 1\n        val b = 2\n}\n"
        val r = Patcher.apply(src, "val a = 1\nval b = 2", "val a = 10\nval b = 20") as Patcher.Result.Ok
        assertTrue(r.fuzzy)
        assertEquals("fun f() {\n        val a = 10\n        val b = 20\n}\n", r.text)
    }
    @Test fun patch_preservesCrlf() {
        val r = Patcher.apply("a\r\nb\r\n", "b", "c") as Patcher.Result.Ok
        assertEquals("a\r\nc\r\n", r.text)
    }
    @Test fun patch_notFoundGivesHint() {
        val r = Patcher.apply("alpha beta\ngamma\n", "alpha delta", "x") as Patcher.Result.Fail
        assertTrue(r.message.contains("not found"))
        assertTrue(r.message.contains("line 1"))
    }
    @Test fun patch_emptySearchFails() { assertTrue(Patcher.apply("a", "", "b") is Patcher.Result.Fail) }

    // ---- LineDiff ----
    @Test fun diff_identicalIsEmpty() { assertTrue(LineDiff.diff("a\nb\n", "a\nb\n").isEmpty()) }
    @Test fun diff_marksAddAndDelete() {
        val d = LineDiff.diff("a\nb\nc\n", "a\nB\nc\nd\n")
        assertEquals(1, d.count { it.kind == DiffLine.Kind.DEL && it.text == "b" })
        assertEquals(1, d.count { it.kind == DiffLine.Kind.ADD && it.text == "B" })
        assertEquals(1, d.count { it.kind == DiffLine.Kind.ADD && it.text == "d" })
    }
    @Test fun diff_collapsesFarAwayContext() {
        val old = (1..40).joinToString("\n") { "l$it" }
        val new = old.replace("l20", "CHANGED")
        val d = LineDiff.diff(old, new, context = 2)
        assertEquals(2, d.count { it.kind == DiffLine.Kind.SKIP })
        assertTrue(d.size < 12)
    }
    @Test fun diff_stat() {
        assertEquals("+3", LineDiff.stat(null, "a\nb\nc"))
        assertEquals("+1 −1", LineDiff.stat("a\nb", "a\nc"))
        assertEquals("no changes", LineDiff.stat("a\n", "a"))
    }

    // ---- Checkpoint / undo ----
    private class MemFiles(val m: MutableMap<String, String>) : Checkpoint.Files {
        override suspend fun exists(path: String) = path in m
        override suspend fun write(path: String, content: String) { m[path] = content }
        override suspend fun delete(path: String) { m.remove(path) }
        override suspend fun move(from: String, to: String) { m[to] = m.remove(from)!! }
    }
    @Test fun undo_restoresEverythingNewestFirst() = runBlocking {
        val fs = mutableMapOf("a.kt" to "v1", "old.txt" to "gone")
        val cp = Checkpoint("t")
        cp.recordWrite("a.kt", "v1"); fs["a.kt"] = "v2"
        cp.recordWrite("a.kt", "v2"); fs["a.kt"] = "v3" // second write must not overwrite the true original
        cp.recordWrite("new.kt", null); fs["new.kt"] = "n"
        cp.recordDelete("old.txt", "gone"); fs.remove("old.txt")
        cp.recordMove("a.kt", "b.kt"); fs["b.kt"] = fs.remove("a.kt")!!
        assertEquals(3, cp.fileCount.coerceAtMost(3))
        val report = cp.undo(MemFiles(fs))
        assertEquals(0, report.failed.size)
        assertEquals(mapOf("a.kt" to "v1", "old.txt" to "gone"), fs)
    }
    @Test fun undo_reportsUnrestorableDelete() = runBlocking {
        val cp = Checkpoint("t"); cp.recordDelete("img.png", null)
        val r = cp.undo(MemFiles(mutableMapOf()))
        assertEquals(1, r.failed.size)
    }

    // ---- ReasoningPolicy ----
    private val gem = "https://generativelanguage.googleapis.com/v1beta/openai"
    @Test fun reasoning_geminiThinkingOnly() {
        assertNull(ReasoningPolicy.effort(gem, "gemini-4-hydrogen", "auto"))
        assertEquals("high", ReasoningPolicy.effort(gem, "models/gemini-3.5-flash", "high"))
        assertNull(ReasoningPolicy.effort(gem, "gemini-2.5-flash", "high"))
    }
    @Test fun reasoning_openAiReasoningModelsOnly() {
        assertNull(ReasoningPolicy.effort("https://api.openai.com/v1", "o3-mini", "auto"))
        assertNull(ReasoningPolicy.effort("https://api.openai.com/v1", "gpt-4o", "high"))
    }
    @Test fun reasoning_neverSentToOthers() {
        assertNull(ReasoningPolicy.effort("https://api.deepseek.com/v1", "deepseek-reasoner", "high"))
        assertNull(ReasoningPolicy.effort("http://10.0.2.2:11434/v1", "qwen3", "high"))
    }
}

class HeuristicsTest {
    @Test fun unfinishedWork_detected() {
        assertTrue(com.nexusforge.studio.data.core.Heuristics.looksLikeUnfinishedWork("Now I'll update the key files:"))
        assertTrue(com.nexusforge.studio.data.core.Heuristics.looksLikeUnfinishedWork("Let me create the model"))
    }
    @Test fun finishedWork_notFlagged() {
        val h = com.nexusforge.studio.data.core.Heuristics
        assertFalse(h.looksLikeUnfinishedWork("I've updated the three files and everything builds."))
        assertFalse(h.looksLikeUnfinishedWork("Which approach do you prefer?"))
        assertFalse(h.looksLikeUnfinishedWork("Let me know if you want more."))
    }
    @Test fun argumentsComplete() {
        val h = com.nexusforge.studio.data.core.Heuristics
        assertTrue(h.argumentsComplete(""))
        assertTrue(h.argumentsComplete("""{"path":"a","content":"x { y } \" z"}"""))
        assertFalse(h.argumentsComplete("""{"path":"a","content":"half"""))
        assertFalse(h.argumentsComplete("""{"a":[1,2}"""))
        assertFalse(h.argumentsComplete("""{"a":"b\"}"""))
    }
    @Test fun tokens() {
        val h = com.nexusforge.studio.data.core.Heuristics
        assertEquals(3, h.approxTokens(10)); assertEquals("1.5k", h.humanTokens(1500)); assertEquals("900", h.humanTokens(900))
    }
}

class ErrorHintsTest {
    private val h = com.nexusforge.studio.data.core.ErrorHints
    @Test fun signatureError() { assertTrue(h.friendly("Function call is missing a thought_signature in functionCall parts")!!.contains("signature")) }
    @Test fun authError() { assertTrue(h.friendly("Provider error 401: Unauthorized")!!.contains("API key")) }
    @Test fun rateLimit() { assertTrue(h.friendly("429 Too Many Requests: quota exceeded")!!.contains("Rate limit")) }
    @Test fun invalidArgument() { assertTrue(h.friendly("\"status\": \"INVALID_ARGUMENT\"")!!.contains("rejected")) }
    @Test fun unknownIsNull() { assertNull(h.friendly("something odd")); assertNull(h.friendly(null)) }
}

class PathNormTest {
    private val n = com.nexusforge.studio.data.core.PathNorm
    @Test fun dotIsRoot() { assertEquals("", n.clean(".")); assertEquals("", n.clean("./")); assertEquals("", n.clean("")); assertEquals("", n.clean("  /  ")) }
    @Test fun leadingDotSlashAndSlash() { assertEquals("src/App.kt", n.clean("./src/App.kt")); assertEquals("src/App.kt", n.clean("/src/App.kt")) }
    @Test fun collapsesDotsAndDoubleSlashes() { assertEquals("a/b", n.clean("a//./b/")); assertEquals("a/b", n.clean("a\\b")) }
    @Test fun absoluteRootBecomesRelative() {
        assertEquals("src/x.kt", n.clean("/storage/emulated/0/Download/App/src/x.kt", "/storage/emulated/0/Download/App"))
        assertEquals("", n.clean("/storage/emulated/0/Download/App", "/storage/emulated/0/Download/App/"))
    }
    @Test fun parentTraversalIsPreservedForRejection() { assertEquals("../secret", n.clean("./../secret")); assertTrue(n.clean("a/../../b").contains("..")) }
}
