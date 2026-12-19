import Foundation
import UIKit
import WebKit

/// A movie, or one episode of a show.
struct StreamTarget: Hashable {
    let kind: String
    let tmdbId: Int
    var season: Int?
    var episode: Int?
    var isTV: Bool { kind == "tv" }
    var embedPath: String { isTV ? "tv/\(tmdbId)/\(season ?? 1)/\(episode ?? 1)" : "movie/\(tmdbId)" }
    var sitePath: String { isTV ? "watch/tv/\(tmdbId)?season=\(season ?? 1)&episode=\(episode ?? 1)" : "watch/movie/\(tmdbId)" }
}

struct StreamSource: Hashable {
    let height: Int
    let url: URL
    var isHLS: Bool { url.path.lowercased().hasSuffix(".m3u8") || !isDASH }
    /// DASH (.mpd): Apple's player can't play it as it is; StreamProxy turns it into HLS.
    var isDASH: Bool { url.path.lowercased().hasSuffix(".mpd") }
    var label: String {
        switch height {
        case 2160...: "4K"
        case 1080...: "1080p HD"
        case 720...: "720p HD"
        case 1...: "\(height)p"
        default: "Auto"
        }
    }
}

struct FoundStream {
    let sources: [StreamSource]   // best first
    let referer: String
    let foundAt: Date
    /// The order to try sources in: HLS ones first (Apple's player plays them as they are), then
    /// DASH ones (turned into HLS by StreamProxy), best quality first within each.
    var ordered: [StreamSource] { sources.filter(\.isHLS) + sources.filter(\.isDASH) }
    var playable: StreamSource? { ordered.first }
}

/// Finds a title's video the way the TV app does: a hidden web view opens the stream site's
/// player for the title, and a script added to every frame catches the player's decrypted list
/// of video links. Images, fonts and video downloads are refused so it's quick; pop-ups and
/// redirects to other sites are refused too. Links last ~6 hours; a find is reused for 4.
@MainActor
final class StreamFinder: NSObject, WKScriptMessageHandler, WKNavigationDelegate, WKUIDelegate {
    static let shared = StreamFinder()

    private var cache: [StreamTarget: FoundStream] = [:]
    private var web: WKWebView?
    private var continuation: CheckedContinuation<(String, String)?, Never>?
    private var startHost: String?
    private var rules: WKContentRuleList?
    private var busy = false
    private var captureToken = UUID()

    private static let hook = """
    (() => {
      if (window.__hubHooked) return; window.__hubHooked = true;
      const orig = JSON.parse;
      JSON.parse = function (text, reviver) {
        const v = orig.call(this, text, reviver);
        try {
          if (v && typeof v === 'object' && Array.isArray(v.sources) && v.sources.length && window.webkit && window.webkit.messageHandlers.hubBridge) {
            window.webkit.messageHandlers.hubBridge.postMessage(JSON.stringify(v));
          }
        } catch (e) {}
        return v;
      };
    })();
    """

    // Content blocker: images, fonts, media and video segments never load.
    private static let blockRules = """
    [{"trigger":{"url-filter":".*","resource-type":["image","font","media","svg-document"]},"action":{"type":"block"}},
     {"trigger":{"url-filter":"\\\\.(m4s|ts|aac)(\\\\?|$)"},"action":{"type":"block"}},
     {"trigger":{"url-filter":"/seg-"},"action":{"type":"block"}}]
    """

    func cached(_ t: StreamTarget) -> FoundStream? {
        guard let f = cache[t], Date().timeIntervalSince(f.foundAt) < 4 * 3600 else { return nil }
        return f
    }

    func forget(_ t: StreamTarget) { cache[t] = nil }

    /// The stream for [t], or nil if the site doesn't have it (or didn't answer).
    func find(_ t: StreamTarget, fresh: Bool = false) async -> FoundStream? {
        if !fresh, let c = cached(t) { return c }
        while busy { try? await Task.sleep(nanoseconds: 150_000_000) }
        if !fresh, let c = cached(t) { return c }
        busy = true
        defer { busy = false }
        guard let config = AppState.shared.config, config.siteUrl.hasPrefix("http") else { return nil }
        let site = config.siteUrl.trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        var caught: (String, String)?
        if let known = config.playerOrigin {
            caught = await capture(URL(string: "\(known)/\(t.embedPath)?autoplay=true")!, timeout: 12)
        }
        if caught == nil, let watch = URL(string: "\(site)/\(t.sitePath)") {
            caught = await capture(watch, timeout: 25)
            if let c = caught, let siteHost = URL(string: site)?.host, URL(string: c.1)?.host != siteHost, c.1.hasPrefix("http") {
                AppState.shared.setPlayerOrigin(c.1)
            }
        }
        guard let (json, origin) = caught, let found = Self.parse(json, origin: origin) else { return nil }
        cache[t] = found
        return found
    }

    static func parse(_ json: String, origin: String) -> FoundStream? {
        guard let data = json.data(using: .utf8),
              let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let list = root["sources"] as? [[String: Any]] else { return nil }
        let base = URL(string: origin.hasSuffix("/") ? origin : origin + "/")
        var seen = Set<String>()
        var sources: [StreamSource] = []
        for o in list {
            guard let u = (o["url"] as? String) ?? (o["file"] as? String),
                  let url = URL(string: u, relativeTo: base)?.absoluteURL, seen.insert(url.absoluteString).inserted else { continue }
            let q = (o["quality"] as? String) ?? (o["label"] as? String) ?? ""
            let h = q.range(of: "\\d{3,4}", options: .regularExpression).flatMap { Int(q[$0]) } ?? 0
            sources.append(StreamSource(height: h, url: url))
        }
        guard !sources.isEmpty else { return nil }
        return FoundStream(sources: sources.sorted { $0.height > $1.height }, referer: base?.absoluteString ?? origin, foundAt: Date())
    }

    // MARK: Hidden web view

    private func capture(_ url: URL, timeout: Double) async -> (String, String)? {
        if rules == nil {
            rules = try? await WKContentRuleListStore.default().compileContentRuleList(forIdentifier: "reaper-block", encodedContentRuleList: Self.blockRules)
        }
        let cfg = WKWebViewConfiguration()
        cfg.websiteDataStore = .default()
        cfg.mediaTypesRequiringUserActionForPlayback = []
        cfg.allowsInlineMediaPlayback = true
        let ucc = WKUserContentController()
        ucc.addUserScript(WKUserScript(source: Self.hook, injectionTime: .atDocumentStart, forMainFrameOnly: false))
        ucc.add(self, name: "hubBridge")
        if let rules { ucc.add(rules) }
        cfg.userContentController = ucc
        cfg.preferences.javaScriptCanOpenWindowsAutomatically = false
        let w = WKWebView(frame: CGRect(x: 0, y: 0, width: 2, height: 2), configuration: cfg)
        // The desktop page, as the TV gets (its player is the one Reaper knows).
        w.customUserAgent = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Safari/605.1.15"
        w.navigationDelegate = self
        w.uiDelegate = self
        w.alpha = 0.01
        w.isUserInteractionEnabled = false
        // Attached to the window (tiny, nearly invisible) so the page runs at full speed.
        if let win = UIApplication.shared.connectedScenes.compactMap({ ($0 as? UIWindowScene)?.keyWindow }).first {
            win.addSubview(w)
        }
        web = w
        startHost = url.host
        let token = UUID()
        captureToken = token
        let result: (String, String)? = await withCheckedContinuation { cont in
            continuation = cont
            w.load(URLRequest(url: url))
            Task { @MainActor in
                try? await Task.sleep(nanoseconds: UInt64(timeout * 1_000_000_000))
                if self.captureToken == token { self.finish(nil) }
            }
        }
        w.stopLoading()
        w.configuration.userContentController.removeAllScriptMessageHandlers()
        w.removeFromSuperview()
        web = nil
        return result
    }

    private func finish(_ r: (String, String)?) {
        guard let c = continuation else { return }
        continuation = nil
        c.resume(returning: r)
    }

    func userContentController(_ ucc: WKUserContentController, didReceive message: WKScriptMessage) {
        guard let body = message.body as? String else { return }
        let o = message.frameInfo.securityOrigin
        let origin = o.port > 0 && o.port != 443 && o.port != 80 ? "\(o.protocol)://\(o.host):\(o.port)" : "\(o.protocol)://\(o.host)"
        finish((body, origin))
    }

    // The page can't leave for another site (ad redirects) or open other apps.
    func webView(_ webView: WKWebView, decidePolicyFor action: WKNavigationAction, decisionHandler: @escaping @MainActor @Sendable (WKNavigationActionPolicy) -> Void) {
        let scheme = action.request.url?.scheme ?? ""
        guard ["http", "https", "about", "blob", "data"].contains(scheme) else { decisionHandler(.cancel); return }
        if let frame = action.targetFrame, frame.isMainFrame, let host = action.request.url?.host, host != startHost {
            decisionHandler(.cancel)
        } else {
            decisionHandler(.allow)
        }
    }

    // Pop-ups (ads) never open.
    func webView(_ webView: WKWebView, createWebViewWith configuration: WKWebViewConfiguration, for action: WKNavigationAction, windowFeatures: WKWindowFeatures) -> WKWebView? { nil }

    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) {
        finish(nil)
    }
}
