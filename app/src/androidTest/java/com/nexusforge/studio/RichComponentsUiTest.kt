package com.nexusforge.studio

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodes
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nexusforge.studio.ui.rich.ChatActions
import com.nexusforge.studio.ui.rich.LocalChatActions
import com.nexusforge.studio.ui.rich.RichBlockUi
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Interaction tests for the rich components. They check BEHAVIOUR (what changes after a tap), not just that
 * something appeared. Run with: ./gradlew connectedDebugAndroidTest (needs a device or emulator).
 */
@RunWith(AndroidJUnit4::class)
class RichComponentsUiTest {
    @get:Rule val rule = createComposeRule()

    private val sent = mutableListOf<String>()

    private fun show(json: String) {
        sent.clear()
        rule.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalChatActions provides ChatActions(send = { sent += it })) { RichBlockUi(json, open = false) }
            }
        }
    }

    @Test fun switchUpdatesTheLiveSummary() {
        show("""{"type":"panel","summary":true,"children":[{"type":"switch","id":"wifi","label":"Wi-Fi","default":false}]}""")
        rule.onNodeWithText("Off").assertExists()
        rule.onAllNodes(isToggleable())[0].performClick()
        rule.onNodeWithText("On").assertExists()
    }

    @Test fun choicesSendTheTappedOptionOnce() {
        show("""{"type":"choices","options":["Option A","Option B"]}""")
        rule.onNodeWithText("Option A").performClick()
        rule.onNodeWithText("Option B").performClick()      // ignored: one answer per block
        assertEquals(listOf("Option A"), sent)
    }

    @Test fun controlsDoNotSendUnlessTheyHaveASubmitButton() {
        show("""{"type":"panel","children":[{"type":"switch","label":"Wi-Fi"},{"type":"slider","label":"Mbps","min":0,"max":100}]}""")
        rule.onAllNodes(isToggleable())[0].performClick()
        assertEquals(emptyList<String>(), sent)
    }

    @Test fun quizNavigatesScoresAndRestarts() {
        show("""{"type":"quiz","questions":[{"question":"Q1","options":["a","b"],"correct":1},{"question":"Q2","options":["c","d"],"correct":0}]}""")
        rule.onNodeWithText("Question 1 of 2").assertExists()
        rule.onNodeWithText("b").performClick(); rule.onNodeWithText("Next").performClick()
        rule.onNodeWithText("Question 2 of 2").assertExists()
        rule.onNodeWithText("Submit").performClick()                 // not all answered yet: nothing happens
        rule.onNodeWithText("Question 2 of 2").assertExists()
        rule.onNodeWithText("d").performClick()                      // wrong answer
        rule.onNodeWithText("Submit").performClick()
        rule.onNodeWithText("1 / 2").assertExists()                  // one right, one wrong
        rule.onNodeWithText("Restart").performClick()
        rule.onNodeWithText("Question 1 of 2").assertExists()
    }

    @Test fun demuxRoutesDataToTheSelectedOutput() {
        show("""{"type":"demux"}""")
        // switches in order: D, S1, S0
        rule.onAllNodes(isToggleable())[0].performClick()            // D = 1, S1S0 = 00
        rule.onNodeWithText("routed to Y0", substring = true).assertExists()
        rule.onAllNodes(isToggleable())[2].performClick()            // S0 = 1 -> channel 1
        rule.onNodeWithText("routed to Y1", substring = true).assertExists()
        rule.onAllNodes(isToggleable())[1].performClick()            // S1 = 1 -> channel 3
        rule.onNodeWithText("routed to Y3", substring = true).assertExists()
        rule.onNodeWithText("Reset").performClick()
        rule.onNodeWithText("D = 0", substring = true).assertExists()
    }

    @Test fun formBlocksInvalidInputThenShowsASummary() {
        show("""{"type":"form","title":"Reg","steps":[{"title":"Details","fields":[
            {"type":"text","id":"n","label":"Name","required":true},
            {"type":"text","id":"e","label":"Email","format":"email","required":true}]}]}""")
        rule.onNodeWithText("Submit").performClick()
        rule.onNodeWithText("Please fix the highlighted fields.").assertExists()
        rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction())[0].performTextInput("Ada")
        rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction())[1].performTextInput("not-an-email")
        rule.onNodeWithText("Enter a valid email address").assertExists()
        rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction())[1].performTextInput("@x.org")
        rule.onNodeWithText("Submit").performClick()
        rule.onNodeWithText("Submission summary").assertExists()
        rule.onNodeWithText("Ada").assertExists()
    }

    @Test fun stateSurvivesRecompositionWithTheSameBlock() {
        var tick by mutableStateOf(0)
        val json = """{"type":"panel","summary":true,"children":[{"type":"switch","id":"s","label":"Wi-Fi"}]}"""
        rule.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalChatActions provides ChatActions()) {
                    Text("tick $tick")                       // simulates new streamed tokens arriving
                    RichBlockUi(json, open = false)
                }
            }
        }
        rule.onAllNodes(isToggleable())[0].performClick()
        rule.onNodeWithText("On").assertExists()
        tick++; rule.waitForIdle()
        rule.onNodeWithText("On").assertExists()
    }

    @Test fun incompleteStreamedBlockShowsAPlaceholderNotBrokenUi() {
        rule.setContent { MaterialTheme { RichBlockUi("{\"type\":\"quiz\",\"questions\":[{\"quest", open = true) } }
        rule.onNodeWithText("Preparing interactive block…").assertExists()
    }

    @Test fun malformedPayloadFallsBackToCode() {
        show("""{"type":"quiz","questions":""")
        rule.onNodeWithText("Interactive block (couldn't be rendered)").assertExists()
    }

    @Test fun nestedControlsInsideAStepRenderAsControls() {
        show("""{"type":"steps","title":"Setup","steps":[{"title":"Wi-Fi","children":[{"type":"switch","id":"w","label":"Enable Wi-Fi"}]}]}""")
        rule.onNodeWithText("Enable Wi-Fi").assertExists()
        rule.onAllNodes(isToggleable())[0].performClick()
    }
}
