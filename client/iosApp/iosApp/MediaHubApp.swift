import SwiftUI
import MediaHubShared

@main
struct MediaHubApp: App {
    var body: some Scene {
        WindowGroup {
            ComposeView().ignoresSafeArea(.all)
        }
    }
}

struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        #if DEBUG
        return MainViewControllerKt.createMainViewController(debug: true)
        #else
        return MainViewControllerKt.createMainViewController(debug: false)
        #endif
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
