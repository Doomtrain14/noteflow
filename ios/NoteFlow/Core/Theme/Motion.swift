import SwiftUI
import UIKit

/// Shared motion vocabulary. Durations and springs match the web (`--nf-motion-*`) and Android (`NfMotion`) tokens.
enum NFMotion {
    /// Color / opacity changes.
    static let quick: Animation = .easeOut(duration: 0.15)
    /// Enter / exit of regular content.
    static let standard: Animation = .easeInOut(duration: 0.24)
    static let standardEnter: Animation = .easeOut(duration: 0.24)
    static let snappy: Animation = .spring(response: 0.28, dampingFraction: 0.82)
    static let bouncy: Animation = .spring(response: 0.38, dampingFraction: 0.64)
    /// Items leaving a list (delete / restore / move to trash).
    static let exit: Animation = .easeIn(duration: 0.21)
    static let layoutFade: Animation = .easeInOut(duration: 0.18)

    static let tabSlideDistance: CGFloat = 24

    /// Horizontal start offset of the incoming tab: content comes from the side of the tapped tab.
    static func tabSlideOffset(from old: Int, to new: Int) -> CGFloat {
        if new == old { return 0 }
        return new > old ? tabSlideDistance : -tabSlideDistance
    }

    static func tabSlideOffset(from old: NoteFlowTab, to new: NoteFlowTab) -> CGFloat {
        let tabs = NoteFlowTab.allCases
        return tabSlideOffset(from: tabs.firstIndex(of: old) ?? 0, to: tabs.firstIndex(of: new) ?? 0)
    }

    /// Cross-fades the whole window into its next appearance (theme / accent switches).
    @MainActor
    static func crossFadeWindow(reduceMotion: Bool) {
        let window = UIApplication.shared.connectedScenes
            .compactMap { $0 as? UIWindowScene }
            .flatMap(\.windows)
            .first(where: \.isKeyWindow)
        guard let window else { return }
        UIView.transition(
            with: window,
            duration: reduceMotion ? 0.15 : 0.2,
            options: [.transitionCrossDissolve, .allowUserInteraction],
            animations: nil
        )
    }
}

// MARK: - Bubble reveal (port of Piks `PiksBubbleRevealModifier`)

enum NFRevealStyle: Equatable {
    /// Piks grid reveal: scale 0.62 → 1 with a bouncy spring.
    case bubble
    /// Settings rows: scale 0.96 → 1.
    case subtle
    /// Group headers: fade + rise 8 pt.
    case slideUp
}

enum NFReveal {
    static let maxStaggerIndex = 14
    static let staggerStep: TimeInterval = 0.024
    /// Items that appear this long after a reveal started are scrolling into view (fast variant).
    static let lateAppearance: TimeInterval = 0.9

    /// Flat position among visible items → stagger index. Like Piks, positions past 14 reveal without delay.
    static func staggerIndex(forPosition position: Int) -> Int {
        (position > 0 && position <= maxStaggerIndex) ? position : 0
    }

    static func staggerDelay(_ index: Int) -> TimeInterval {
        (index > 0 && index <= maxStaggerIndex) ? Double(index) * staggerStep : 0
    }

    static func initialScale(_ style: NFRevealStyle, fast: Bool) -> CGFloat {
        switch style {
        case .bubble: return fast ? 0.86 : 0.62
        case .subtle: return fast ? 0.98 : 0.96
        case .slideUp: return 1
        }
    }

    static func initialOpacity(fast: Bool) -> Double {
        fast ? 0.25 : 0
    }

    static func positionKey(group: String, item: String) -> String {
        "\(group)|\(item)"
    }

    /// Flat display positions of every item across groups (in order), keyed by `positionKey`.
    static func flatPositions(_ groups: [(id: String, items: [String])]) -> [String: Int] {
        var result: [String: Int] = [:]
        var position = 0
        for group in groups {
            for item in group.items {
                let key = positionKey(group: group.id, item: item)
                if result[key] == nil {
                    result[key] = position
                    position += 1
                }
            }
        }
        return result
    }
}

/// Tracks list scrolling without causing view updates; read lazily when an item reveals.
final class NFScrollActivity {
    var isScrolling = false
    private var currentKey: String?
    private var keyStarted = Date.distantPast

    /// Fast variant while the list scrolls or when an item shows up well after its reveal started.
    func isFast(revealKey: String, now: Date = Date()) -> Bool {
        if revealKey != currentKey {
            currentKey = revealKey
            keyStarted = now
        }
        return isScrolling || now.timeIntervalSince(keyStarted) > NFReveal.lateAppearance
    }
}

struct NFBubbleRevealModifier: ViewModifier {
    let itemKey: String
    let revealKey: String
    let staggerIndex: Int
    let style: NFRevealStyle
    let isFastScrolling: () -> Bool
    let isDeleting: Bool

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var revealed = false
    @State private var fastReveal = false
    @State private var shownKey: String?

    private var taskKey: String { "\(itemKey)_\(revealKey)" }

    func body(content: Content) -> some View {
        let shown = revealed || reduceMotion
        let scale: CGFloat
        let opacity: Double
        let rise: CGFloat
        if isDeleting {
            scale = reduceMotion ? 1 : 0.42
            opacity = 0
            rise = 0
        } else if shown {
            scale = 1
            opacity = 1
            rise = 0
        } else {
            scale = NFReveal.initialScale(style, fast: fastReveal)
            opacity = NFReveal.initialOpacity(fast: fastReveal)
            rise = style == .slideUp ? 8 : 0
        }
        let scaleAnimation: Animation = fastReveal
            ? .spring(response: 0.22, dampingFraction: 0.85)
            : (style == .slideUp ? NFMotion.snappy : NFMotion.bouncy)
        let fadeAnimation: Animation = .easeOut(duration: fastReveal ? 0.12 : 0.22)

        return content
            .scaleEffect(scale)
            .offset(y: rise)
            .animation(scaleAnimation, value: revealed)
            .opacity(opacity)
            .animation(fadeAnimation, value: revealed)
            .animation(reduceMotion ? NFMotion.quick : NFMotion.exit, value: isDeleting)
            .task(id: taskKey) {
                await reveal()
            }
    }

    private func reveal() async {
        if reduceMotion {
            revealed = true
            return
        }
        // Already played for this key (e.g. coming back from the editor): stay put.
        if shownKey == taskKey && revealed { return }
        let fast = isFastScrolling()
        var instant = Transaction()
        instant.disablesAnimations = true
        withTransaction(instant) {
            fastReveal = fast
            revealed = false
        }
        // Let the hidden state render before springing back in.
        let delay = max(fast ? 0 : NFReveal.staggerDelay(staggerIndex), 0.016)
        try? await Task.sleep(nanoseconds: UInt64(delay * 1_000_000_000))
        guard !Task.isCancelled else { return }
        revealed = true
        shownKey = taskKey
    }
}

extension View {
    /// Piks bubble-grow reveal. Replays whenever `revealKey` changes; stays revealed otherwise.
    func nfBubbleReveal(
        itemKey: String,
        revealKey: String,
        staggerIndex: Int = 0,
        style: NFRevealStyle = .bubble,
        isFastScrolling: @escaping () -> Bool = { false },
        isDeleting: Bool = false
    ) -> some View {
        modifier(NFBubbleRevealModifier(
            itemKey: itemKey,
            revealKey: revealKey,
            staggerIndex: staggerIndex,
            style: style,
            isFastScrolling: isFastScrolling,
            isDeleting: isDeleting
        ))
    }

    /// Feeds `NFScrollActivity.isScrolling` from the scroll phase (iOS 18+).
    func nfTrackScrolling(_ activity: NFScrollActivity) -> some View {
        modifier(NFScrollPhaseTracker(activity: activity))
    }

    /// Fades and slides the view in the first time it appears.
    func nfEntrance(offset: CGSize, delay: Double = 0, animation: Animation = NFMotion.snappy) -> some View {
        modifier(NFAppearEntranceModifier(offset: offset, delay: delay, animation: animation))
    }

    /// Incoming tab content fades in and slides from the side of the tapped tab.
    func nfTabEntrance(_ tab: NoteFlowTab, transition: NFTabTransition) -> some View {
        modifier(NFTabEntranceModifier(tab: tab, transition: transition))
    }

    /// Scale pop (1 → 1.18 → 1) whenever `trigger` changes.
    func nfPop<Trigger: Equatable>(trigger: Trigger) -> some View {
        modifier(NFPopModifier(trigger: trigger))
    }
}

struct NFScrollPhaseTracker: ViewModifier {
    let activity: NFScrollActivity

    func body(content: Content) -> some View {
        if #available(iOS 18.0, *) {
            content.onScrollPhaseChange { _, phase in
                switch phase {
                case .idle:
                    activity.isScrolling = false
                default:
                    activity.isScrolling = true
                }
            }
        } else {
            content
        }
    }
}

// MARK: - Entrances

private struct NFRevealEpochKey: EnvironmentKey {
    static let defaultValue: Int = 0
}

extension EnvironmentValues {
    /// Bumped each time a tab is selected so its cards replay the reveal.
    var nfRevealEpoch: Int {
        get { self[NFRevealEpochKey.self] }
        set { self[NFRevealEpochKey.self] = newValue }
    }
}

struct NFTabTransition: Equatable {
    var tab: NoteFlowTab
    var offset: CGFloat
    var serial: Int
}

struct NFTabEntranceModifier: ViewModifier {
    let tab: NoteFlowTab
    let transition: NFTabTransition

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var shift: CGFloat = 0
    @State private var opacity: Double = 1

    func body(content: Content) -> some View {
        content
            .offset(x: shift)
            .opacity(opacity)
            .onChange(of: transition) { _, next in
                guard next.tab == tab else { return }
                play(next.offset)
            }
    }

    private func play(_ dx: CGFloat) {
        var instant = Transaction()
        instant.disablesAnimations = true
        withTransaction(instant) {
            shift = reduceMotion ? 0 : dx
            opacity = 0
        }
        let animation = reduceMotion ? NFMotion.quick : NFMotion.snappy
        Task { @MainActor in
            // One frame so the hidden state renders before animating back in.
            try? await Task.sleep(nanoseconds: 16_000_000)
            withAnimation(animation) {
                shift = 0
                opacity = 1
            }
        }
    }
}

struct NFAppearEntranceModifier: ViewModifier {
    let offset: CGSize
    var delay: Double = 0
    var animation: Animation = NFMotion.snappy

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var shown = false

    func body(content: Content) -> some View {
        content
            .offset(shown || reduceMotion ? .zero : offset)
            .opacity(shown ? 1 : 0)
            .onAppear {
                guard !shown else { return }
                let chosen = reduceMotion ? NFMotion.quick : animation.delay(delay)
                withAnimation(chosen) { shown = true }
            }
    }
}

struct NFPopModifier<Trigger: Equatable>: ViewModifier {
    let trigger: Trigger

    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func body(content: Content) -> some View {
        if reduceMotion {
            content
        } else {
            content.keyframeAnimator(initialValue: CGFloat(1), trigger: trigger) { view, scale in
                view.scaleEffect(scale)
            } keyframes: { _ in
                KeyframeTrack {
                    CubicKeyframe(1.18, duration: 0.1)
                    CubicKeyframe(1.0, duration: 0.12)
                }
            }
        }
    }
}
