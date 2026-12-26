import SwiftUI
import UIKit
import ComposeApp

/// Hosts the Kotlin Compose Multiplatform root view inside a SwiftUI scene.
///
/// `MainViewController()` is exported from `:composeApp` (see
/// `composeApp/src/iosMain/.../MainViewController.kt`). It builds a
/// `UIViewController` that wraps the shared `App()` composable and
/// starts Koin on first call.
struct ContentView: View {
    @Environment(\.scenePhase) private var scenePhase

    var body: some View {
        ZStack {
            ComposeView()
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .accessibilityHidden(scenePhase != .active)

            // iOS snapshots the scene for the app switcher after it becomes
            // inactive. Cover roles and private actions before that snapshot,
            // but do not suspend the LAN session until true background.
            if scenePhase != .active {
                Color.black
                    .accessibilityHidden(true)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        // Compose owns both system and IME insets, including focused-field
        // scrolling. SwiftUI must not resize its host for the keyboard too.
        .ignoresSafeArea(.all, edges: .all)
        .onOpenURL { url in
            MainViewControllerKt.AcceptJoinLink(url: url.absoluteString)
        }
        .onAppear {
            reportScenePhase(scenePhase)
        }
        .onChange(of: scenePhase) { phase in
            reportScenePhase(phase)
        }
    }

    private func reportScenePhase(_ phase: ScenePhase) {
        switch phase {
        case .active:
            MainViewControllerKt.NotifyAppForegrounded()
        case .inactive:
            MainViewControllerKt.NotifyAppInactive()
        case .background:
            MainViewControllerKt.NotifyAppBackgrounded()
        @unknown default:
            // An unknown state is privacy-covered but is not evidence that the
            // process entered background, so keep transport state unchanged.
            MainViewControllerKt.NotifyAppInactive()
        }
    }
}

private struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        weak var containerRef: ComposeContainerViewController?
        var pendingStatusBarStyle: UIStatusBarStyle = .default
        let content = MainViewControllerKt.MainViewController(onStatusBarStyleChange: { style in
            let resolved = ComposeContainerViewController.statusBarStyle(from: style)
            pendingStatusBarStyle = resolved
            containerRef?.updateStatusBarStyle(resolved)
        })
        let container = ComposeContainerViewController(contentController: content)
        containerRef = container
        container.updateStatusBarStyle(pendingStatusBarStyle)
        return container
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {
        // Keep the same container and Compose child; Kotlin owns application state.
    }
}
