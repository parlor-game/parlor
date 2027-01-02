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
    @StateObject private var backgroundTask = BackgroundTaskKeeper()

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
            let keeper = backgroundTask
            MainViewControllerKt.RegisterBackgroundWorkSettledCallback { [weak keeper] in
                DispatchQueue.main.async {
                    keeper?.endIfActive()
                }
            }
            reportScenePhase(scenePhase)
        }
        .modifier(ScenePhaseObserverModifier(scenePhase: scenePhase) { phase in
            reportScenePhase(phase)
        })
        .onReceive(NotificationCenter.default.publisher(for: UIApplication.willTerminateNotification)) { _ in
            MainViewControllerKt.NotifyAppBackgrounded()
            backgroundTask.endIfActive()
        }
    }

    private func reportScenePhase(_ phase: ScenePhase) {
        switch phase {
        case .active:
            backgroundTask.endIfActive()
            MainViewControllerKt.NotifyAppForegrounded()
        case .inactive:
            MainViewControllerKt.NotifyAppInactive()
        case .background:
            if MainViewControllerKt.HasActiveMultiplayerRoom() {
                backgroundTask.beginForGrace()
            }
            MainViewControllerKt.NotifyAppBackgrounded()
        @unknown default:
            // An unknown state is privacy-covered but is not evidence that the
            // process entered background, so keep transport state unchanged.
            MainViewControllerKt.NotifyAppInactive()
        }
    }
}

private struct ScenePhaseObserverModifier: ViewModifier {
    let scenePhase: ScenePhase
    let onChange: (ScenePhase) -> Void

    func body(content: Content) -> some View {
        if #available(iOS 17, *) {
            content.onChange(of: scenePhase) { _, newPhase in
                onChange(newPhase)
            }
        } else {
            content.onChange(of: scenePhase) { newPhase in
                onChange(newPhase)
            }
        }
    }
}

@MainActor
private final class BackgroundTaskKeeper: ObservableObject {
    private var taskId: UIBackgroundTaskIdentifier = .invalid
    private var generation: UInt64 = 0

    func beginForGrace() {
        guard taskId == .invalid else { return }
        generation &+= 1
        let currentGeneration = generation
        let id = UIApplication.shared.beginBackgroundTask(withName: "me.parlor.p2p.background-grace") { [weak self] in
            if Thread.isMainThread {
                MainActor.assumeIsolated {
                    self?.handleExpiration(for: currentGeneration)
                }
            } else {
                DispatchQueue.main.sync {
                    MainActor.assumeIsolated {
                        self?.handleExpiration(for: currentGeneration)
                    }
                }
            }
        }
        taskId = id
    }

    private func handleExpiration(for expectedGeneration: UInt64) {
        guard taskId != .invalid, generation == expectedGeneration else { return }
        let expiredTaskId = taskId
        taskId = .invalid
        MainViewControllerKt.NotifyAppBackgroundTimeExpiring()
        // UIKit requires endBackgroundTask synchronously before the expiration
        // handler returns; deferring it risks Watchdog termination (0x8badf00d).
        UIApplication.shared.endBackgroundTask(expiredTaskId)
    }

    func endIfActive() {
        guard taskId != .invalid else { return }
        let ending = taskId
        taskId = .invalid
        UIApplication.shared.endBackgroundTask(ending)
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
