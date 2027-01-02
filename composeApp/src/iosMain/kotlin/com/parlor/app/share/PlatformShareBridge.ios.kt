package com.parlor.app.share

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.uikit.LocalUIViewController
import com.parlor.app.shell.results.PlatformShareBridge
import com.parlor.app.shell.results.PublicSharePayload
import com.parlor.app.shell.results.ShareResult
import kotlin.coroutines.resume
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.CoreGraphics.CGRectGetMidX
import platform.CoreGraphics.CGRectGetMidY
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSOperationQueue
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
@Suppress("RedundantSuspendModifier") // suspendCancellableCoroutine is a real suspension point; KMP Detekt false-positive.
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
        sourceRect = CGRectMake(
            CGRectGetMidX(source.bounds),
            CGRectGetMidY(source.bounds),
            POPOVER_ANCHOR_SIZE,
            POPOVER_ANCHOR_SIZE,
        )
        permittedArrowDirections = NO_POPOVER_ARROW_DIRECTIONS
    }
    return suspendCancellableCoroutine { continuation ->
        sheet.completionWithItemsHandler = { _, _, _, error ->
            sheet.completionWithItemsHandler = null
            if (continuation.isActive) {
                continuation.resume(if (error == null) ShareResult.Finished else ShareResult.Unavailable)
            }
        }
        continuation.invokeOnCancellation {
            NSOperationQueue.mainQueue.addOperationWithBlock {
                sheet.completionWithItemsHandler = null
                if (sheet.presentingViewController != null && !sheet.isBeingDismissed()) {
                    sheet.dismissViewControllerAnimated(flag = true, completion = null)
                }
            }
        }
        presenter.presentViewController(sheet, animated = true, completion = null)
        if (sheet.presentingViewController == null && continuation.isActive) {
            sheet.completionWithItemsHandler = null
            continuation.resume(ShareResult.Unavailable)
        }
    }
}

private tailrec fun UIViewController.visiblePresenter(): UIViewController {
    val next = presentedViewController ?: when (this) {
        is UINavigationController -> visibleViewController
        is UITabBarController -> selectedViewController
        else -> null
    }
    return if (next == null) this else next.visiblePresenter()
}

private const val POPOVER_ANCHOR_SIZE = 1.0
private const val NO_POPOVER_ARROW_DIRECTIONS: ULong = 0uL
