import SwiftUI

/// Reaper's look, shared with the TV app: graphite, scoreboard amber, cinema serif headings.
enum Hub {
    static let ink = Color(red: 0.043, green: 0.055, blue: 0.075)        // #0B0E13 background
    static let surface = Color(red: 0.078, green: 0.094, blue: 0.129)    // #141821 cards
    static let surfaceHigh = Color(red: 0.114, green: 0.133, blue: 0.188) // #1D2230 chips, buttons
    static let line = Color(red: 0.165, green: 0.192, blue: 0.251)       // #2A3140 hairlines
    static let text = Color(red: 0.933, green: 0.945, blue: 0.965)       // #EEF1F6
    static let textDim = Color(red: 0.663, green: 0.694, blue: 0.749)    // #A9B1BF
    static let textFaint = Color(red: 0.541, green: 0.576, blue: 0.639)  // #8A93A3
    static let amber = Color(red: 0.949, green: 0.702, blue: 0.239)      // #F2B33D accent
    static let red = Color(red: 0.839, green: 0.227, blue: 0.184)        // #D63A2F errors
}

extension Font {
    /// Instrument Serif: big titles and section headings.
    static func display(_ size: CGFloat) -> Font { .custom("InstrumentSerif-Regular", size: size, relativeTo: .title) }
    static func displayItalic(_ size: CGFloat) -> Font { .custom("InstrumentSerif-Italic", size: size, relativeTo: .title3) }
    /// Manrope: everything else.
    static func body(_ size: CGFloat, _ weight: Font.Weight = .regular) -> Font {
        .custom("Manrope", size: size, relativeTo: .body).weight(weight)
    }
}

/// A primary (white) or secondary (dark) pill button with an optional SF Symbol.
struct HubButtonStyle: ButtonStyle {
    var primary = true
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.body(16, .semibold))
            .padding(.horizontal, 18)
            .frame(minHeight: 46)
            .background(primary ? Hub.text : Hub.surfaceHigh, in: Capsule())
            .foregroundStyle(primary ? Hub.ink : Hub.text)
            .opacity(configuration.isPressed ? 0.75 : 1)
            .scaleEffect(configuration.isPressed ? 0.97 : 1)
            .animation(.easeOut(duration: 0.12), value: configuration.isPressed)
    }
}

/// The scythe mark (same shape as the TV app's logo).
struct LogoMark: View {
    var size: CGFloat = 28
    var body: some View {
        Canvas { ctx, sz in
            let s = sz.width / 100
            func p(_ x: CGFloat, _ y: CGFloat) -> CGPoint { CGPoint(x: x * s, y: y * s) }
            var handle = Path()
            handle.move(to: p(70, 6)); handle.addQuadCurve(to: p(54, 96), control: p(46, 52))
            ctx.stroke(handle, with: .color(Hub.text), style: StrokeStyle(lineWidth: 10 * s, lineCap: .round))
            var grip = Path()
            grip.move(to: p(55, 58)); grip.addQuadCurve(to: p(70, 60), control: p(62, 57))
            ctx.stroke(grip, with: .color(Hub.text), style: StrokeStyle(lineWidth: 8 * s, lineCap: .round))
            var blade = Path()
            blade.move(to: p(72, 8)); blade.addQuadCurve(to: p(2, 64), control: p(22, -10))
            blade.addQuadCurve(to: p(68, 22), control: p(18, 18)); blade.closeSubpath()
            ctx.fill(blade, with: .color(Hub.amber))
        }
        .frame(width: size, height: size)
        .accessibilityHidden(true)
    }
}

/// A section heading in the serif face.
struct SectionTitle: View {
    let text: String
    var body: some View {
        Text(text).font(.display(26)).foregroundStyle(Hub.text).lineLimit(1)
    }
}
