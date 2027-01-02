package com.parlor.designsystem.components

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Scrolls the host composable into the viewport whenever it gains focus or the
 * soft keyboard rises while focused — the missing iOS-native behavior where
 * tapping a text field below the keyboard auto-scrolls it into view. Without
 * this, a text field at the bottom of a scrollable column stays hidden behind
 * the keyboard after the user taps it.
 *
 * Apply on any text field that may live below the fold:
 * ```
 * OutlinedTextField(modifier = Modifier.bringIntoViewOnFocus(), ...)
 * ```
 */
@Composable
fun Modifier.bringIntoViewOnFocus(): Modifier {
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    val requester = remember { BringIntoViewRequester() }
    return this
        .bringIntoViewRequester(requester)
        .then(BringIntoViewOnFocusElement(requester, ime, density))
}

private data class BringIntoViewOnFocusElement(
    val requester: BringIntoViewRequester,
    val ime: WindowInsets,
    val density: Density,
) : ModifierNodeElement<BringIntoViewOnFocusNode>() {
    override fun create(): BringIntoViewOnFocusNode =
        BringIntoViewOnFocusNode(requester, ime, density)

    override fun update(node: BringIntoViewOnFocusNode) {
        node.requester = requester
        node.ime = ime
        node.density = density
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "bringIntoViewOnFocus"
    }
}

private class BringIntoViewOnFocusNode(
    var requester: BringIntoViewRequester,
    var ime: WindowInsets,
    var density: Density,
) : Modifier.Node(), FocusEventModifierNode {
    private var observeJob: Job? = null

    override fun onFocusEvent(focusState: FocusState) {
        if (focusState.isFocused) {
            if (observeJob?.isActive != true) {
                observeJob = coroutineScope.launch {
                    val initialBottom = ime.getBottom(density)
                    launch { requester.bringIntoView() }
                    var firstEmission = true
                    snapshotFlow { ime.getBottom(density) }
                        .distinctUntilChanged()
                        .collectLatest { bottom ->
                            val isUnchangedInitial = firstEmission && bottom == initialBottom
                            firstEmission = false
                            if (!isUnchangedInitial && bottom > 0) {
                                requester.bringIntoView()
                            }
                        }
                }
            }
        } else {
            observeJob?.cancel()
            observeJob = null
        }
    }

    override fun onDetach() {
        observeJob?.cancel()
        observeJob = null
    }
}
