import SwiftUI

@MainActor
final class SearchModel: ObservableObject {
    @Published var text = ""
    @Published var results: [Title] = []
    @Published var searching = false
    @Published var popular: [Title] = []
    @Published var recent: [String] = UserDefaults.standard.stringArray(forKey: "recent_searches") ?? []
    private var task: Task<Void, Never>?

    func changed() {
        task?.cancel()
        let q = text.trimmingCharacters(in: .whitespaces)
        guard q.count >= 2 else { results = []; searching = false; return }
        searching = true
        task = Task {
            try? await Task.sleep(nanoseconds: 300_000_000)   // results as you type, without a request per letter
            guard !Task.isCancelled else { return }
            let r = (try? await TMDB.search(q)) ?? []
            guard !Task.isCancelled else { return }
            results = r
            searching = false
        }
    }

    func remember(_ q: String) {
        let q = q.trimmingCharacters(in: .whitespaces)
        guard !q.isEmpty else { return }
        recent = [q] + recent.filter { $0.lowercased() != q.lowercased() }.prefix(7)
        UserDefaults.standard.set(recent, forKey: "recent_searches")
    }

    func clearRecent() {
        recent = []
        UserDefaults.standard.removeObject(forKey: "recent_searches")
    }

    func loadPopular() async {
        guard popular.isEmpty else { return }
        async let s = TopTen.load("tv")
        async let m = TopTen.load("movie")
        let (a, b) = await (s, m)
        popular = Array(zip(a, b).flatMap { [$0, $1] }.prefix(12))
    }
}

struct SearchView: View {
    @StateObject private var model = SearchModel()

    var body: some View {
        ScrollView {
            if model.text.trimmingCharacters(in: .whitespaces).count < 2 {
                VStack(alignment: .leading, spacing: 22) {
                    if !model.recent.isEmpty {
                        VStack(alignment: .leading, spacing: 10) {
                            HStack {
                                SectionTitle(text: "Recent searches")
                                Spacer()
                                Button("Clear") { model.clearRecent() }.font(.body(14, .semibold))
                            }
                            FlowChips(items: model.recent) { model.text = $0; model.changed() }
                        }
                        .padding(.horizontal, Metrics.margin)
                    }
                    if !model.popular.isEmpty {
                        VStack(alignment: .leading, spacing: 10) {
                            SectionTitle(text: "Popular searches").padding(.horizontal, Metrics.margin)
                            grid(model.popular)
                        }
                    }
                }
                .padding(.top, 8)
            } else if model.results.isEmpty && model.searching {
                LoadingView(text: "Searching…").frame(height: 240)
            } else if model.results.isEmpty {
                Text("Nothing found for “\(model.text)”.").font(.body(15)).foregroundStyle(Hub.textDim).padding(.top, 60)
            } else {
                grid(model.results).padding(.top, 8)
            }
        }
        .scrollDismissesKeyboard(.immediately)
        .navigationTitle("Search")
        .searchable(text: $model.text, placement: .navigationBarDrawer(displayMode: .always), prompt: "Movies and shows")
        .onChange(of: model.text) { _, _ in model.changed() }
        .onSubmit(of: .search) { model.remember(model.text) }
        .task {
            if AppState.shared.demo && Demo.screen == "search" && model.text.isEmpty { model.text = "star" }
            await model.loadPopular()
        }
    }

    private func grid(_ items: [Title]) -> some View {
        LazyVGrid(columns: [GridItem(.adaptive(minimum: Metrics.isPad ? 140 : 104), spacing: 12)], spacing: 16) {
            ForEach(items, id: \.key) { t in
                NavigationLink(value: Route.title(t)) {
                    VStack(alignment: .leading, spacing: 6) {
                        RemoteImage(url: Img.poster(t.posterPath))
                            .aspectRatio(2 / 3, contentMode: .fit)
                            .overlay(alignment: .bottomLeading) {
                                if t.posterPath == nil { Text(t.displayTitle).font(.body(12, .semibold)).padding(6) }
                            }
                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                        Text(t.displayTitle).font(.body(12, .semibold)).foregroundStyle(Hub.text).lineLimit(1)
                        Text([t.year, t.isTV ? "Series" : "Movie"].compactMap { $0 }.joined(separator: " · "))
                            .font(.body(11)).foregroundStyle(Hub.textFaint).lineLimit(1)
                    }
                }
                .buttonStyle(.plain)
                .simultaneousGesture(TapGesture().onEnded { model.remember(model.text) })
            }
        }
        .padding(.horizontal, Metrics.margin)
    }
}

/// Recent searches as tappable chips that wrap.
struct FlowChips: View {
    let items: [String]
    let onTap: (String) -> Void
    var body: some View {
        WrapLayout(spacing: 8) {
            ForEach(items, id: \.self) { s in
                Button { onTap(s) } label: {
                    Text(s).font(.body(14, .medium)).padding(.horizontal, 14).padding(.vertical, 8)
                        .background(Hub.surfaceHigh, in: Capsule()).foregroundStyle(Hub.text)
                }
            }
        }
    }
}

struct WrapLayout: SwiftUI.Layout {
    var spacing: CGFloat = 8
    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let width = proposal.width ?? 400
        var x: CGFloat = 0, y: CGFloat = 0, row: CGFloat = 0
        for v in subviews {
            let s = v.sizeThatFits(.unspecified)
            if x + s.width > width && x > 0 { x = 0; y += row + spacing; row = 0 }
            x += s.width + spacing; row = max(row, s.height)
        }
        return CGSize(width: width, height: y + row)
    }
    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        var x = bounds.minX, y = bounds.minY, row: CGFloat = 0
        for v in subviews {
            let s = v.sizeThatFits(.unspecified)
            if x + s.width > bounds.maxX && x > bounds.minX { x = bounds.minX; y += row + spacing; row = 0 }
            v.place(at: CGPoint(x: x, y: y), proposal: ProposedViewSize(s))
            x += s.width + spacing; row = max(row, s.height)
        }
    }
}
