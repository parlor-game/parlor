package com.parlor.app.share

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.uikit.LocalUIViewController
import com.parlor.app.shell.results.PlatformShareBridge
import com.parlor.app.shell.results.PublicSharePayload
import com.parlor.app.shell.results.ShareResult
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CompletableDeferred
import platform.UIKit.UIActivityViewController
import platform.UIKit.UINavigationController
import platform.UIKit.UISceneActivationStateForegroundActive
import platform.UIKit.UITabBarController
import platform.UIKit.UIViewController
import platform.UIKit.popoverPresentationController

@OptIn(ExperimentalForeignApi::class)
@Composable
internal actual fun rememberPlatformShareBridge(): PlatformShareBridge {
    val controller = LocalUIViewController.current
    return remember(controller) { PlatformShareBridge { payload, _ -> presentShare(controller, payload) } }
}

@OptIn(ExperimentalForeignApi::class)
@Suppress("RedundantSuspendModifier") // CompletableDeferred.await is a real suspension point; KMP Detekt false-positive.
private suspend fun presentShare(controller: UIViewController, payload: PublicSharePayload): ShareResult {
    val window = controller.viewIfLoaded?.window ?: return ShareResult.Unavailable
    if (window.windowScene?.activationState != UISceneActivationStateForegroundActive) return ShareResult.Unavailable
    val presenter = window.rootViewController?.visiblePresenter() ?: return ShareResult.Unavailable
    val source = presenter.viewIfLoaded?.takeIf { it.window == window } ?: return ShareResult.Unavailable
    if (presenter is UIActivityViewController || presenter.isBeingDismissed() || presenter.isBeingPresented()) {
        return ShareResult.Unavailable
    }
    val sheet = UIActivityViewController(activityItems = listOf(payload.text), applicationActivities = null)
    sheet.popoverPresentationController?.apply {
        sourceView = source
        sourceRect = source.bounds
    }
    val completion = CompletableDeferred<ShareResult>()
    sheet.completionWithItemsHandler = { _, _, _, error ->
        completion.complete(if (error == null) ShareResult.Finished else ShareResult.Unavailable)
    }
    presenter.presentViewController(sheet, animated = true, completion = null)
    if (sheet.presentingViewController == null && !completion.isCompleted) return ShareResult.Unavailable
    return completion.await()
}

private tailrec fun UIViewController.visiblePresenter(): UIViewController {
    val next = presentedViewController ?: when (this) {
        is UINavigationController -> visibleViewController
        is UITabBarController -> selectedViewController
        else -> null
    }
    return if (next == null) this else next.visiblePresenter()
}
