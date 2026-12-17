import XCTest

final class MediaHubUITests: XCTestCase {
    override func setUpWithError() throws {
        continueAfterFailure = false
    }

    func testInspectEntryScreen() throws {
        let app = XCUIApplication(bundleIdentifier: "io.github.kry4onok.mediahub.client")
        app.launch()
        let hasHeading = app.staticTexts["Рады видеть вас"].waitForExistence(timeout: 40)
        print("MEDIAHUB_ACCESSIBILITY_BEGIN\n\(app.debugDescription)\nMEDIAHUB_ACCESSIBILITY_END")
        let shot = XCTAttachment(screenshot: app.screenshot())
        shot.name = "ios-01-login"
        shot.lifetime = .keepAlways
        add(shot)
        XCTAssertTrue(hasHeading)
    }
}
