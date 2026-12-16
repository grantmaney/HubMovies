import SwiftUI

// MARK: - Images (memory + disk cache through URLCache)

@MainActor
final class ImageCache {
    static let shared = ImageCache()
    private let memory = NSCache<NSURL, UIImage>()
    private let session: URLSession = {
        let c = URLSessionConfiguration.default
        c.urlCache = URLCache(memoryCapacity: 32 << 20, diskCapacity: 256 << 20)
        c.requestCachePolicy = .returnCacheDataElseLoad
        return URLSession(configuration: c)
    }()
    init() { memory.countLimit = 400 }

    func cached(_ url: URL) -> UIImage? { memory.object(forKey: url as NSURL) }

    func load(_ url: URL) async -> UIImage? {
        if let i = memory.object(forKey: url as NSURL) { return i }
        guard let (d, _) = try? await session.data(from: url), let img = UIImage(data: d) else { return nil }
        memory.setObject(img, forKey: url as NSURL)
        return img
    }
}

struct RemoteImage: View {
    let url: URL?
    var contentMode: ContentMode = .fill
    @State private var image: UIImage?

    /// Fill: takes exactly the space it's given and crops (a wide picture never widens the page).
    @ViewBuilder private var content: some View {
        if contentMode == .fill {
            Rectangle().fill(Hub.surface)
                .overlay {
                    if let image {
                        Image(uiImage: image).resizable().aspectRatio(contentMode: .fill).transition(.opacity)
                    }
                }
                .clipped()
        } else if let image {
            Image(uiImage: image).resizable().aspectRatio(contentMode: .fit).transition(.opacity)
        } else {
            Color.clear
        }
    }

    var body: some View {
        content.task(id: url) {
            guard let url else { image = nil; return }
            if let c = ImageCache.shared.cached(url) { image = c; return }
            let loaded = await ImageCache.shared.load(url)
            withAnimation(.easeOut(duration: 0.2)) { image = loaded }
        }
    }
}

/// The title's own logo lettering, or its name in the serif face when it has none.
struct TitleArt: View {
    let title: Title
    var height: CGFloat = 70
    var fontSize: CGFloat = 40
    @State private var logo: URL?
    @State private var checked = false

    var body: some View {
        Group {
            if let logo {
                RemoteImage(url: logo, contentMode: .fit)
                    .frame(maxWidth: height * 4.2, maxHeight: height, alignment: .leading)
                    .background(Color.clear)
            } else if checked {
                Text(title.displayTitle).font(.display(fontSize)).foregroundStyle(Hub.text)
                    .lineLimit(2).minimumScaleFactor(0.6)
            } else {
                Color.clear.frame(height: height)
            }
        }
        .task(id: title.key) {
            logo = await TMDB.logo(title.kind, title.id)
            checked = true
        }
    }
}

// MARK: - Cards

struct PosterCard: View {
    let title: Title
    var width: CGFloat = 118
    var rank: Int?

    var body: some View {
        HStack(alignment: .bottom, spacing: -14) {
            if let rank {
                Text("\(rank)").font(.display(width * 0.82)).foregroundStyle(Hub.text.opacity(0.92))
                    .shadow(color: .black.opacity(0.6), radius: 6)
                    .frame(minWidth: width * 0.38).offset(y: width * 0.08)
                    .zIndex(1)
            }
            RemoteImage(url: Img.poster(title.posterPath))
                .frame(width: width, height: width * 1.5)
                .overlay(alignment: .bottomLeading) {
                    if title.posterPath == nil {
                        Text(title.displayTitle).font(.body(13, .semibold)).foregroundStyle(Hub.text).padding(8)
                    }
                }
                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).stroke(Hub.line.opacity(0.6), lineWidth: 0.5))
        }
        .contentShape(Rectangle())
        .accessibilityLabel(title.displayTitle)
    }
}

struct WideCard: View {
    let progress: Progress
    var width: CGFloat = 260

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            RemoteImage(url: Img.card(progress.title.backdropPath ?? progress.title.posterPath))
                .frame(width: width, height: width * 9 / 16)
                .overlay(alignment: .bottom) {
                    GeometryReader { g in
                        ZStack(alignment: .leading) {
                            Capsule().fill(.white.opacity(0.25))
                            Capsule().fill(Hub.amber).frame(width: max(6, g.size.width * progress.fraction))
                        }
                    }
                    .frame(height: 4).padding(.horizontal, 12).padding(.bottom, 10)
                }
                .overlay(alignment: .center) {
                    Image(systemName: "play.fill").font(.system(size: 22, weight: .semibold)).foregroundStyle(.white)
                        .frame(width: 48, height: 48).background(.black.opacity(0.45), in: Circle())
                }
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            Text(progress.title.displayTitle).font(.body(15, .semibold)).foregroundStyle(Hub.text).lineLimit(1)
            Text(progress.label).font(.body(13)).foregroundStyle(Hub.textDim).lineLimit(1)
        }
        .frame(width: width)
        .contentShape(Rectangle())
    }
}

// MARK: - Rows

struct Shelf<Content: View>: View {
    let title: String
    var seeAll: Route?
    @ViewBuilder var content: () -> Content

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .firstTextBaseline) {
                SectionTitle(text: title)
                Spacer()
                if let seeAll {
                    NavigationLink(value: seeAll) { Text("See all").font(.body(14, .semibold)).foregroundStyle(Hub.amber) }
                }
            }
            .padding(.horizontal, Metrics.margin)
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(alignment: .top, spacing: 12) { content() }
                    .padding(.horizontal, Metrics.margin)
                    .scrollTargetLayout()
            }
            .scrollTargetBehavior(.viewAligned)
        }
    }
}

@MainActor
enum Metrics {
    static var isPad: Bool { UIDevice.current.userInterfaceIdiom == .pad }
    static var margin: CGFloat { isPad ? 32 : 18 }
    static var poster: CGFloat { isPad ? 150 : 116 }
    static var wide: CGFloat { isPad ? 340 : 260 }
}

/// A row of posters that open the title page.
struct PosterShelf: View {
    let title: String
    let items: [Title]
    var ranked = false
    var seeAll: Route?

    var body: some View {
        if !items.isEmpty {
            Shelf(title: title, seeAll: seeAll) {
                ForEach(Array(items.enumerated()), id: \.element.key) { i, t in
                    NavigationLink(value: Route.title(t)) {
                        PosterCard(title: t, width: Metrics.poster, rank: ranked ? i + 1 : nil)
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }
}

struct LoadingView: View {
    var text = "Loading…"
    var body: some View {
        VStack(spacing: 14) {
            ProgressView().tint(Hub.amber).scaleEffect(1.2)
            Text(text).font(.body(15)).foregroundStyle(Hub.textDim)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}

struct ErrorView: View {
    let message: String
    var retry: (() -> Void)?
    var body: some View {
        VStack(spacing: 14) {
            Image(systemName: "exclamationmark.triangle").font(.system(size: 30)).foregroundStyle(Hub.amber)
            Text(message).font(.body(15)).foregroundStyle(Hub.textDim).multilineTextAlignment(.center)
            if let retry { Button("Try again", action: retry).buttonStyle(HubButtonStyle(primary: false)) }
        }
        .padding(30)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}

/// Navigation destinations inside each tab.
enum Route: Hashable {
    case title(Title)
    case grid(kind: String, genre: String?, sort: SortOption)
}
