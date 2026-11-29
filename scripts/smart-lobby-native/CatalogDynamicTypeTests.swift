import Foundation
import XCTest

final class CatalogDynamicTypeTests: XCTestCase {
    override func setUpWithError() throws {
        continueAfterFailure = false
    }

    @MainActor
    func testGhamzaSetupInEnglishAndArabic() throws {
        try measure(
            language: "en", locale: "en_US", openLabel: "Open Ghamza", title: "Ghamza",
            back: "Return to the home screen.",
            host: "Open a room and show a code your friends can join.",
            join: "Enter the host's room code to join their table."
        )
        try measure(
            language: "ar", locale: "ar_EG", openLabel: "افتح غمزة", title: "غمزة",
            back: "العودة إلى الشاشة الرئيسية.",
            host: "افتح غرفة وأظهر الرمز لأصدقائك للانضمام.",
            join: "أدخل رمز المضيف للدخول إلى طاولته."
        )
    }

    @MainActor
    private func measure(
        language: String, locale: String, openLabel: String, title: String, back: String, host: String, join: String
    ) throws {
        let (app, heading) = try openSetup(language: language, locale: locale, openLabel: openLabel, title: title, back: back)
        defer { app.terminate() }
        let frame = heading.frame
        XCTAssertGreaterThan(frame.height, 0)
        XCTAssertGreaterThan(frame.width, 0)

        let hostControl = try reachableButton(app, label: host)
        XCTAssertTrue(hostControl.isEnabled)
        let joinControl = try reachableButton(app, label: join)
        XCTAssertTrue(joinControl.isEnabled)
        let data = try JSONSerialization.data(withJSONObject: [
            "language": language,
            "headingWidthPoints": Double(frame.width),
            "headingHeightPoints": Double(frame.height),
            "hostEnabled": true,
            "joinEnabled": true,
        ], options: [.sortedKeys])
        let receipt = XCTAttachment(data: data, uniformTypeIdentifier: "public.json")
        receipt.name = "catalog-geometry-\(language)"
        receipt.lifetime = .keepAlways
        add(receipt)
    }

    @MainActor
    func testLiveTextSizeChangeWhileSetupRemainsOpen() throws {
        let (app, heading) = try openSetup(
            language: "en", locale: "en_US", openLabel: "Open Ghamza",
            title: "Ghamza", back: "Return to the home screen."
        )
        defer { app.terminate() }
        let before = heading.frame.height
        XCTAssertGreaterThan(before, 0)
        XCTContext.runActivity(named: "PARLOR_LIVE_TEXT_WINDOW_READY") { _ in
            NSLog("PARLOR_LIVE_TEXT_WINDOW_READY")
            let grew = XCTNSPredicateExpectation(predicate: NSPredicate { _, _ in
                heading.exists && heading.frame.height > before
            }, object: nil)
            let result = XCTWaiter.wait(for: [grew], timeout: 40)
            let receipt = XCTAttachment(string: "before=\(before) after=\(heading.exists ? heading.frame.height : 0)")
            receipt.name = "live-heading-measurement"
            receipt.lifetime = .keepAlways
            add(receipt)
            XCTAssertEqual(app.state, .runningForeground)
            XCTAssertEqual(result, .completed, "Setup heading did not grow during the live OS size change")
        }
    }

    @MainActor
    private func openSetup(
        language: String, locale: String, openLabel: String, title: String, back: String
    ) throws -> (XCUIApplication, XCUIElement) {
        let app = XCUIApplication(bundleIdentifier: "me.parlor.ios.debug")
        app.launchArguments = ["-AppleLanguages", "(\(language))", "-AppleLocale", locale]
        if app.state != .notRunning {
            app.terminate()
        }
        app.launch()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 25))

        let game = try reachableButton(app, label: openLabel)
        var previousFrame = CGRect.null
        var unchangedSamples = 0
        let settled = XCTNSPredicateExpectation(predicate: NSPredicate { _, _ in
            let frame = game.frame
            if frame.isEmpty || !game.isHittable || frame != previousFrame {
                unchangedSamples = 0
            } else {
                unchangedSamples += 1
            }
            previousFrame = frame
            return unchangedSamples >= 3
        }, object: nil)
        XCTAssertEqual(XCTWaiter.wait(for: [settled], timeout: 12), .completed, "Catalog card did not settle")
        game.tap()

        let setupBack = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", back)).firstMatch
        XCTAssertTrue(setupBack.waitForExistence(timeout: 15), "Expected the setup screen after the catalog tap")

        // Compose exposes the semantic heading label on iOS. XCTest need not
        // classify that accessibility element as a UIKit static text.
        let headings = app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", title))
        let heading = headings.firstMatch
        XCTAssertTrue(heading.waitForExistence(timeout: 15))
        XCTAssertEqual(headings.count, 1, "Expected one setup heading for " + language)
        return (app, heading)
    }

    @MainActor
    private func reachableButton(_ app: XCUIApplication, label: String) throws -> XCUIElement {
        let button = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", label)).firstMatch
        for attempt in 0...8 {
            if button.waitForExistence(timeout: 1), button.isHittable {
                return button
            }
            if attempt < 8 {
                app.swipeUp(velocity: .slow)
            }
        }
        throw NSError(domain: "Missing reachable public setup control: \(label)", code: 1)
    }
}
