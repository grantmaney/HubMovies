import Foundation
import Security

/// What the app needs to work, received once from Reaper on the TV when pairing: the TMDB
/// token and the stream site. Kept in the Keychain (never logged or shown).
struct LinkConfig: Codable, Equatable {
    var tmdbToken: String
    var siteUrl: String
    var playerOrigin: String?
    /// The paired TV, for Send to TV.
    var tvName: String
    var tvKey: String
}

enum Keychain {
    private static let service = "com.grant.reaper"

    static func load<T: Decodable>(_ type: T.Type, account: String) -> T? {
        let q: [String: Any] = [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: service,
                                kSecAttrAccount as String: account, kSecReturnData as String: true,
                                kSecMatchLimit as String: kSecMatchLimitOne]
        var out: AnyObject?
        guard SecItemCopyMatching(q as CFDictionary, &out) == errSecSuccess, let data = out as? Data else { return nil }
        return try? JSONDecoder().decode(T.self, from: data)
    }

    static func save<T: Encodable>(_ value: T?, account: String) {
        let base: [String: Any] = [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: service,
                                   kSecAttrAccount as String: account]
        SecItemDelete(base as CFDictionary)
        guard let value, let data = try? JSONEncoder().encode(value) else { return }
        var add = base
        add[kSecValueData as String] = data
        add[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlock
        SecItemAdd(add as CFDictionary, nil)
    }
}

/// App-wide state: the link config and demo mode (screenshots in CI use saved TMDB data).
@MainActor
final class AppState: ObservableObject {
    static let shared = AppState()

    @Published private(set) var config: LinkConfig?
    /// `-demo` launch argument: TMDB answers come from the app's Fixtures folder, no pairing.
    let demo = ProcessInfo.processInfo.arguments.contains("-demo")

    private init() {
        config = Keychain.load(LinkConfig.self, account: "link")
    }

    var isReady: Bool { demo || config != nil }

    func setConfig(_ c: LinkConfig?) {
        config = c
        Keychain.save(c, account: "link")
    }

    func setPlayerOrigin(_ origin: String?) {
        guard var c = config, c.playerOrigin != origin else { return }
        c.playerOrigin = origin
        setConfig(c)
    }
}
