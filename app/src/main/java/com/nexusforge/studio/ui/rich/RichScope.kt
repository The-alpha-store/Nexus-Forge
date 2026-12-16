package com.nexusforge.studio.ui.rich

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.staticCompositionLocalOf
import com.nexusforge.studio.richcontent.Component
import com.nexusforge.studio.richcontent.ComponentStateStore

/** What interactive pieces of a reply can do to the conversation. Provided once, at the app root. */
class ChatActions(
    /** Sends text as the user's next message (a tapped choice, a submitted form). */
    val send: (String) -> Unit = {},
    /** False while the agent is busy, so a tap can't queue a second request. */
    val canSend: Boolean = true
)

val LocalChatActions = staticCompositionLocalOf { ChatActions() }

/** The shared state of the rich block being drawn. Nested blocks (inside step/expandable bodies) reuse their parent's. */
val LocalComponentStore = compositionLocalOf<ComponentStateStore?> { null }

/** Namespaces state keys of a nested block, so two blocks that both contain a control called "wifi" never collide. */
val LocalIdPrefix = compositionLocalOf { "" }

/** How many component bodies deep we are. Bounded, so a model can't nest blocks forever. */
val LocalRichDepth = compositionLocalOf { 0 }

/** The nearest root component, used by summaries to find the controls they describe. */
val LocalRootComponent = compositionLocalOf<Component?> { null }

/** Validation messages for the fields currently on screen (id -> message). */
val LocalFieldErrors = compositionLocalOf<Map<String, String>> { emptyMap() }

/** True inside a card, so children render flat instead of as cards within cards. */
val LocalInCard = compositionLocalOf { false }

const val MAX_NESTED_DEPTH = 3

/** A per-block store that survives scrolling, streaming updates and configuration changes. */
@Composable
fun rememberComponentStore(key: String): ComponentStateStore =
    rememberSaveable(
        key,
        saver = listSaver<ComponentStateStore, String>(
            save = { it.flat() },
            restore = { ComponentStateStore.restore(it, mutableStateMapOf()) }
        )
    ) { ComponentStateStore(mutableStateMapOf()) }

@Composable
fun currentStore(): ComponentStateStore {
    val provided = LocalComponentStore.current
    val fallback = remember { ComponentStateStore(mutableStateMapOf()) }
    return provided ?: fallback
}
