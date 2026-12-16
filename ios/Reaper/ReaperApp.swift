import AVFoundation
import SwiftUI

final class AppDelegate: NSObject, UIApplicationDelegate {
    /// Which ways the screen may turn (the iPhone player locks it sideways).
    static var orientations: UIInterfaceOrientationMask = .allButUpsideDown

    func application(_ application: UIApplication, supportedInterfaceOrientationsFor window: UIWindow?) -> UIInterfaceOrientationMask {
        UIDevice.current.userInterfaceIdiom == .pad ? .all : Self.orientations
    }

    func application(_ application: UIApplication, didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        // Sound keeps playing with the silent switch on, in Picture in Picture and over AirPlay.
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback, policy: .longFormVideo, options: [])
        Cast.setUp()
        StreamProxy.shared.start()
        let nav = UINavigationBarAppearance()
        nav.configureWithOpaqueBackground()
        nav.backgroundColor = UIColor(Hub.ink)
        nav.shadowColor = .clear
        let serif = UIFont(name: "InstrumentSerif-Regular", size: 36) ?? .systemFont(ofSize: 34, weight: .bold)
        nav.largeTitleTextAttributes = [.font: serif, .foregroundColor: UIColor(Hub.text)]
        nav.titleTextAttributes = [.font: UIFont(name: "Manrope", size: 17) ?? .systemFont(ofSize: 17, weight: .semibold),
                                   .foregroundColor: UIColor(Hub.text)]
        UINavigationBar.appearance().standardAppearance = nav
        UINavigationBar.appearance().compactAppearance = nav
        let edge = UINavigationBarAppearance()
        edge.configureWithTransparentBackground()
        edge.largeTitleTextAttributes = nav.largeTitleTextAttributes
        edge.titleTextAttributes = nav.titleTextAttributes
        UINavigationBar.appearance().scrollEdgeAppearance = edge
        let tab = UITabBarAppearance()
        tab.configureWithDefaultBackground()
        tab.backgroundColor = UIColor(Hub.ink).withAlphaComponent(0.92)
        UITabBar.appearance().standardAppearance = tab
        UITabBar.appearance().scrollEdgeAppearance = tab
        return true
    }
}

@main
struct ReaperApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var delegate

    var body: some Scene {
        WindowGroup {
            RootView()
                .onAppear { Self.demoSetup() }
        }
    }

    /// CI screenshots: `-demo -screen <name>` opens a page by itself.
    @MainActor static func demoSetup() {
        guard AppState.shared.demo else { return }
        let args = ProcessInfo.processInfo.arguments
        if let i = args.firstIndex(of: "-screen"), i + 1 < args.count {
            UserDefaults.standard.set(args[i + 1], forKey: "demo_screen")
        } else {
            UserDefaults.standard.removeObject(forKey: "demo_screen")
        }
    }
}
