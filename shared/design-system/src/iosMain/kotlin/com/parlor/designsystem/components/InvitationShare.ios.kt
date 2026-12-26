package com.parlor.designsystem.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.uikit.LocalUIViewController
import kotlinx.cinterop.ExperimentalForeignApi
import platform.UIKit.UIActivityViewController
import platform.UIKit.UINavigationController
import platform.UIKit.UISceneActivationStateForegroundActive
import platform.UIKit.UITabBarController
import platform.UIKit.UIViewController
import platform.UIKit.popoverPresentationController

@Composable
internal actual fun rememberInvitationSharer(): (String) -> Unit {
    val controller = LocalUIViewController.current
    return remember(controller) { { invite -> showInvitationActivities(controller, invite) } }
}

@OptIn(ExperimentalForeignApi::class)
private fun showInvitationActivities(controller: UIViewController, invite: String) {
    val window = controller.viewIfLoaded?.window ?: return
    if (window.windowScene?.activationState != UISceneActivationStateForegroundActive) return
    val presenter = window.rootViewController?.visiblePresenter() ?: return
    val source = presenter.viewIfLoaded?.takeIf { it.window == window } ?: return
    if (
        presenter is UIActivityViewController ||
        presenter.isBeingDismissed() ||
        presenter.isBeingPresented()
    ) {
        return
    }
    val sheet = UIActivityViewController(activityItems = listOf(invite), applicationActivities = null)
    sheet.popoverPresentationController?.apply {
        sourceView = source
        sourceRect = source.bounds
    }
    presenter.presentViewController(sheet, animated = true, completion = null)
}

private tailrec fun UIViewController.visiblePresenter(): UIViewController {
    val next = presentedViewController ?: when (this) {
        is UINavigationController -> visibleViewController
        is UITabBarController -> selectedViewController
        else -> null
    }
    return if (next == null || next === this) this else next.visiblePresenter()
}
