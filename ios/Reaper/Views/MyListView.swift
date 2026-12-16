import SwiftUI

/// In-progress titles and saved titles in one place.
struct MyListView: View {
    @ObservedObject private var library = Library.shared

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 26) {
                if !library.continueWatching.isEmpty {
                    Shelf(title: "Continue watching") {
                        ForEach(library.continueWatching, id: \.title.key) { p in
                            Button {
                                Player.shared.play(PlayItem(title: p.title, season: p.season, episode: p.episode,
                                                            episodeName: p.episodeName, startMs: p.finished ? 0 : p.positionMs))
                            } label: { WideCard(progress: p, width: Metrics.wide) }
                            .buttonStyle(.plain)
                            .contextMenu {
                                Button(role: .destructive) { library.remove(p.title) } label: { Label("Remove", systemImage: "xmark") }
                            }
                        }
                    }
                }
                VStack(alignment: .leading, spacing: 12) {
                    SectionTitle(text: "Saved").padding(.horizontal, Metrics.margin)
                    if library.myList.isEmpty {
                        Text("Tap My List on any title to save it here.").font(.body(15)).foregroundStyle(Hub.textDim)
                            .padding(.horizontal, Metrics.margin)
                    } else {
                        LazyVGrid(columns: [GridItem(.adaptive(minimum: Metrics.isPad ? 140 : 104), spacing: 12)], spacing: 16) {
                            ForEach(library.myList, id: \.key) { t in
                                NavigationLink(value: Route.title(t)) {
                                    RemoteImage(url: Img.poster(t.posterPath)).aspectRatio(2 / 3, contentMode: .fit)
                                        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                                }
                                .buttonStyle(.plain)
                                .contextMenu {
                                    Button(role: .destructive) { library.toggleList(t) } label: { Label("Remove from My List", systemImage: "minus.circle") }
                                }
                            }
                        }
                        .padding(.horizontal, Metrics.margin)
                    }
                }
            }
            .padding(.vertical, 12)
        }
        .navigationTitle("My List")
    }
}
