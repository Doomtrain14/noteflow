import SwiftUI
import UIKit

extension UIFont {
    /// Resolves the bundled Outfit variable font at the requested weight (falls back to system font in previews/tests).
    static func noteflow(_ size: CGFloat, weight: UIFont.Weight = .regular) -> UIFont {
        let descriptor = UIFontDescriptor(fontAttributes: [
            .family: "Outfit",
            .traits: [UIFontDescriptor.TraitKey.weight: weight],
        ])
        let font = UIFont(descriptor: descriptor, size: size)
        if font.familyName.localizedCaseInsensitiveContains("Outfit") {
            return font
        }
        return UIFont(name: "Outfit-Regular", size: size) ?? UIFont.systemFont(ofSize: size, weight: weight)
    }
}

/// Centralized keyboard dismissal + non-interfering tap-outside-inputs recognizer.
@MainActor
enum NFKeyboard {
    private static let keepZones = NSHashTable<UIView>.weakObjects()
    private static var installedWindows = NSHashTable<UIWindow>.weakObjects()
    private static var coordinators: [ObjectIdentifier: DismissCoordinator] = [:]

    static func dismiss() {
        UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
    }

    fileprivate static func registerKeepZone(_ view: UIView) {
        keepZones.add(view)
    }

    fileprivate static func unregisterKeepZone(_ view: UIView) {
        keepZones.remove(view)
    }

    fileprivate static func installIfNeeded(on window: UIWindow) {
        guard !installedWindows.contains(window) else { return }
        installedWindows.add(window)
        let coordinator = DismissCoordinator()
        let tap = UITapGestureRecognizer(target: coordinator, action: #selector(DismissCoordinator.handleTap))
        tap.cancelsTouchesInView = false
        tap.delaysTouchesBegan = false
        tap.delaysTouchesEnded = false
        tap.delegate = coordinator
        window.addGestureRecognizer(tap)
        coordinators[ObjectIdentifier(window)] = coordinator
    }

    fileprivate static func shouldIgnoreTouch(_ touch: UITouch) -> Bool {
        var current = touch.view
        while let v = current {
            if v is UITextInput || v is UISearchBar {
                return true
            }
            current = v.superview
        }
        for zone in keepZones.allObjects {
            guard zone.window === touch.window, !zone.isHidden, zone.alpha > 0.01 else { continue }
            let pt = touch.location(in: zone)
            if zone.bounds.contains(pt) {
                return true
            }
        }
        return false
    }

    private final class DismissCoordinator: NSObject, UIGestureRecognizerDelegate {
        @objc func handleTap() {
            NFKeyboard.dismiss()
        }

        func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer, shouldReceive touch: UITouch) -> Bool {
            !NFKeyboard.shouldIgnoreTouch(touch)
        }

        func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer, shouldRecognizeSimultaneouslyWith otherGestureRecognizer: UIGestureRecognizer) -> Bool {
            true
        }
    }
}

private final class NFKeepZoneUIView: UIView {
    override func didMoveToWindow() {
        super.didMoveToWindow()
        if window != nil {
            NFKeyboard.registerKeepZone(self)
        } else {
            NFKeyboard.unregisterKeepZone(self)
        }
    }
}

private struct NFKeepKeyboardZoneView: UIViewRepresentable {
    func makeUIView(context: Context) -> NFKeepZoneUIView {
        let v = NFKeepZoneUIView()
        v.isUserInteractionEnabled = false
        v.backgroundColor = .clear
        return v
    }

    func updateUIView(_ uiView: NFKeepZoneUIView, context: Context) {}

    static func dismantleUIView(_ uiView: NFKeepZoneUIView, coordinator: ()) {
        NFKeyboard.unregisterKeepZone(uiView)
    }
}

private final class NFKeyboardInstallerUIView: UIView {
    override func didMoveToWindow() {
        super.didMoveToWindow()
        if let window {
            NFKeyboard.installIfNeeded(on: window)
        }
    }
}

private struct NFKeyboardInstallerView: UIViewRepresentable {
    func makeUIView(context: Context) -> NFKeyboardInstallerUIView {
        let v = NFKeyboardInstallerUIView()
        v.isUserInteractionEnabled = false
        v.backgroundColor = .clear
        return v
    }

    func updateUIView(_ uiView: NFKeyboardInstallerUIView, context: Context) {}
}

extension View {
    /// Protects an input or toolbar zone from triggering tap-outside keyboard dismissal.
    func nfKeepKeyboardZone() -> some View {
        background(NFKeepKeyboardZoneView().allowsHitTesting(false))
    }

    /// Ensures taps on non-input areas within the window dismiss the keyboard cleanly.
    func nfDismissKeyboardOnTap() -> some View {
        background(NFKeyboardInstallerView().allowsHitTesting(false))
    }
}

/// Shared corner radius scale (matches web `--r-*` tokens and Android radii).
enum NFRadius {
    static let xs: CGFloat = 4
    static let sm: CGFloat = 6
    static let chip: CGFloat = 8
    static let button: CGFloat = 10
    static let card: CGFloat = 12
    static let xl: CGFloat = 14
}

extension NoteFlowColors {
    static let borderStrong = Color(uiColor: UIColor { tc in
        tc.userInterfaceStyle == .dark
            ? UIColor(red: 0xAB / 255.0, green: 0xB2 / 255.0, blue: 0xBF / 255.0, alpha: 0.26)
            : UIColor(red: 0x0F / 255.0, green: 0x13 / 255.0, blue: 0x1A / 255.0, alpha: 0.15)
    })
    static let warningAmber = Color(hex: "#F59E0B")
}

private struct NFAccentKey: EnvironmentKey {
    static let defaultValue: Color = Color(hex: NoteFlowColors.defaultAccentHex)
}

extension EnvironmentValues {
    var nfAccent: Color {
        get { self[NFAccentKey.self] }
        set { self[NFAccentKey.self] = newValue }
    }
}

// MARK: - Buttons (flat Sanka styles: no gradient, no sheen, no glow)

/// Press feedback without the system highlight: a quick spring scale.
struct NFPressStyle: ButtonStyle {
    var scale: CGFloat = 0.96

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed ? scale : 1)
            .opacity(configuration.isPressed ? 0.88 : 1)
            .animation(NFMotion.snappy, value: configuration.isPressed)
    }
}

/// Solid accent fill, white semibold text, radius 10.
struct NFPrimaryButtonStyle: ButtonStyle {
    var tint: Color? = nil
    var height: CGFloat = 44
    var fullWidth: Bool = true

    @Environment(\.nfAccent) private var accent
    @Environment(\.isEnabled) private var isEnabled

    func makeBody(configuration: Configuration) -> some View {
        let shape = RoundedRectangle(cornerRadius: NFRadius.button, style: .continuous)
        let fill: Color = tint ?? accent
        return configuration.label
            .font(.noteflow(height < 40 ? 13.5 : 14.5, weight: .semibold))
            .foregroundStyle(Color.white)
            .lineLimit(1)
            .padding(.horizontal, 14)
            .frame(maxWidth: fullWidth ? .infinity : nil)
            .frame(height: height)
            .background(fill, in: shape)
            .contentShape(shape)
            .opacity(isEnabled ? (configuration.isPressed ? 0.88 : 1) : 0.5)
            .scaleEffect(configuration.isPressed ? 0.97 : 1)
            .animation(NFMotion.snappy, value: configuration.isPressed)
    }
}

/// Elevated fill + 1 px outline, radius 10. Pass a red tint for destructive actions.
struct NFSecondaryButtonStyle: ButtonStyle {
    var tint: Color? = nil
    var height: CGFloat = 44
    var fullWidth: Bool = true

    @Environment(\.isEnabled) private var isEnabled

    func makeBody(configuration: Configuration) -> some View {
        let shape = RoundedRectangle(cornerRadius: NFRadius.button, style: .continuous)
        return configuration.label
            .font(.noteflow(height < 40 ? 13.5 : 14.5, weight: .semibold))
            .foregroundStyle(tint ?? NoteFlowColors.ink)
            .lineLimit(1)
            .padding(.horizontal, 14)
            .frame(maxWidth: fullWidth ? .infinity : nil)
            .frame(height: height)
            .background(NoteFlowColors.bgElevated, in: shape)
            .overlay(shape.strokeBorder(NoteFlowColors.borderStrong, lineWidth: 1))
            .contentShape(shape)
            .opacity(isEnabled ? (configuration.isPressed ? 0.88 : 1) : 0.5)
            .scaleEffect(configuration.isPressed ? 0.97 : 1)
            .animation(NFMotion.snappy, value: configuration.isPressed)
    }
}

/// Text-only accent action ("Add item", "Clear done", "Cancel").
struct NFGhostButtonStyle: ButtonStyle {
    var height: CGFloat = 30
    var fontSize: CGFloat = 13

    @Environment(\.nfAccent) private var accent

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.noteflow(fontSize, weight: .semibold))
            .foregroundStyle(accent)
            .padding(.horizontal, 6)
            .frame(height: height)
            .contentShape(Rectangle())
            .opacity(configuration.isPressed ? 0.6 : 1)
    }
}

/// 44×44 radius-12 header button used where Liquid Glass isn't available.
struct NFSquareButtonStyle: ButtonStyle {
    var prominent: Bool

    @Environment(\.nfAccent) private var accent

    func makeBody(configuration: Configuration) -> some View {
        let shape = RoundedRectangle(cornerRadius: NFRadius.card, style: .continuous)
        let fill: Color = prominent ? accent : NoteFlowColors.bgElevated
        let border: Color = prominent ? Color.clear : NoteFlowColors.borderStrong
        return configuration.label
            .frame(minWidth: 44, minHeight: 44)
            .background(fill, in: shape)
            .overlay(shape.strokeBorder(border, lineWidth: 1))
            .contentShape(shape)
            .opacity(configuration.isPressed ? 0.88 : 1)
            .scaleEffect(configuration.isPressed ? 0.97 : 1)
            .animation(NFMotion.snappy, value: configuration.isPressed)
    }
}

struct NFIconButton: View {
    let systemImage: String
    var tint: Color? = nil
    var size: CGFloat = 34
    var label: String = ""
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: systemImage)
                .font(.system(size: size * 0.46, weight: .semibold))
                .foregroundStyle(tint ?? NoteFlowColors.muted)
                .frame(width: size, height: size)
                .contentShape(Rectangle())
        }
        .buttonStyle(NFPressStyle(scale: 0.86))
        .accessibilityLabel(label)
    }
}

// MARK: - Inputs

/// Sanka `styledField` look: radius 12, chrome fill (white in light mode), separator hairline, accent focus ring.
struct NFTextField: View {
    let placeholder: String
    @Binding var text: String
    var systemImage: String? = nil
    var secure: Bool = false
    var clearable: Bool = false
    var keyboard: UIKeyboardType = .default
    var height: CGFloat = 44
    var identifier: String? = nil
    var submitLabel: SubmitLabel = .done
    /// Lets a parent move focus between fields (e.g. username → password).
    var externalFocus: FocusState<Bool>.Binding? = nil
    var onSubmit: () -> Void = {}

    @FocusState private var internalFocus: Bool
    @State private var reveal = false
    @Environment(\.nfAccent) private var accent

    private var focused: Bool { externalFocus?.wrappedValue ?? internalFocus }

    private func focus() {
        if let externalFocus {
            externalFocus.wrappedValue = true
        } else {
            internalFocus = true
        }
    }

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: NFRadius.card, style: .continuous)
        HStack(spacing: 8) {
            if let systemImage {
                Image(systemName: systemImage)
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(focused ? accent : NoteFlowColors.muted)
            }
            field
            trailingAccessory
        }
        .padding(.horizontal, 12)
        .frame(height: height)
        .background(NoteFlowColors.bgChrome, in: shape)
        .overlay(shape.strokeBorder(focused ? accent : Color(.separator), lineWidth: focused ? 1.5 : 1))
        .contentShape(shape)
        .onTapGesture { focus() }
        .nfKeepKeyboardZone()
        .animation(.easeOut(duration: 0.15), value: focused)
    }

    @ViewBuilder
    private var field: some View {
        let prompt = Text(placeholder).foregroundColor(NoteFlowColors.muted)
        Group {
            if secure && !reveal {
                SecureField("", text: $text, prompt: prompt)
            } else {
                TextField("", text: $text, prompt: prompt)
            }
        }
        .font(.noteflow(15))
        .foregroundStyle(NoteFlowColors.ink)
        .tint(accent)
        .focused(externalFocus ?? $internalFocus)
        .textInputAutocapitalization(.never)
        .autocorrectionDisabled()
        .keyboardType(keyboard)
        .submitLabel(submitLabel)
        .onSubmit(onSubmit)
        .accessibilityLabel(placeholder)
        .accessibilityIdentifier(identifier ?? "")
    }

    @ViewBuilder
    private var trailingAccessory: some View {
        if secure {
            Button {
                reveal.toggle()
            } label: {
                Image(systemName: reveal ? "eye.slash" : "eye")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(NoteFlowColors.muted)
                    .frame(width: 28, height: 28)
            }
            .buttonStyle(NFPressStyle(scale: 0.85))
            .accessibilityLabel(reveal ? "Hide password" : "Show password")
        } else if clearable && !text.isEmpty {
            Button {
                text = ""
            } label: {
                Image(systemName: "xmark.circle.fill")
                    .font(.system(size: 15))
                    .foregroundStyle(NoteFlowColors.muted)
                    .frame(width: 24, height: 24)
            }
            .buttonStyle(NFPressStyle(scale: 0.85))
            .accessibilityLabel("Clear")
        }
    }
}

struct NFFieldLabel: View {
    let text: String

    var body: some View {
        Text(text)
            .font(.noteflow(12.5, weight: .semibold))
            .foregroundStyle(NoteFlowColors.muted)
            .frame(maxWidth: .infinity, alignment: .leading)
    }
}

// MARK: - Display

struct NFChip: View {
    let text: String
    var systemImage: String? = nil
    var tint: Color? = nil

    var body: some View {
        HStack(spacing: 4) {
            if let systemImage {
                Image(systemName: systemImage)
                    .font(.system(size: 9.5, weight: .bold))
            }
            Text(text)
                .font(.noteflow(11.5, weight: .semibold))
                .lineLimit(1)
        }
        .foregroundStyle(tint ?? NoteFlowColors.muted)
        .padding(.horizontal, 8)
        .frame(height: 22)
        .background(tint.map { $0.opacity(0.14) } ?? NoteFlowColors.bgElevated, in: RoundedRectangle(cornerRadius: NFRadius.chip, style: .continuous))
    }
}

/// Selectable filter chip (quick filters).
struct NFFilterChip: View {
    let text: String
    var systemImage: String? = nil
    var active: Bool = false
    let action: () -> Void

    @Environment(\.nfAccent) private var accent

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: NFRadius.chip, style: .continuous)
        Button(action: action) {
            HStack(spacing: 5) {
                if let systemImage {
                    Image(systemName: systemImage)
                        .font(.system(size: 11, weight: .semibold))
                }
                Text(text)
                    .font(.noteflow(12.5, weight: .semibold))
                    .lineLimit(1)
            }
            .foregroundStyle(active ? Color.white : NoteFlowColors.muted)
            .padding(.horizontal, 11)
            .frame(height: 30)
            .background(active ? accent : NoteFlowColors.bgSurface, in: shape)
            .overlay(shape.strokeBorder(active ? accent : NoteFlowColors.borderStrong, lineWidth: 1))
            .animation(NFMotion.quick, value: active)
        }
        .buttonStyle(NFPressStyle(scale: 0.94))
        .accessibilityAddTraits(active ? .isSelected : [])
    }
}

struct NFTile: View {
    let systemImage: String
    var tint: Color
    var size: CGFloat = 40

    var body: some View {
        Image(systemName: systemImage)
            .font(.system(size: size * 0.42, weight: .semibold))
            .foregroundStyle(tint)
            .frame(width: size, height: size)
            .background(tint.opacity(0.14), in: RoundedRectangle(cornerRadius: NFRadius.button, style: .continuous))
    }
}

struct NFProgressBar: View {
    let value: Double
    var tint: Color

    var body: some View {
        GeometryReader { geo in
            ZStack(alignment: .leading) {
                Capsule().fill(NoteFlowColors.bgElevated)
                Capsule()
                    .fill(tint)
                    .frame(width: geo.size.width * CGFloat(max(0, min(1, value))))
            }
        }
        .frame(height: 4)
        .animation(.spring(response: 0.4, dampingFraction: 0.8), value: value)
    }
}

struct NFEmptyState: View {
    let systemImage: String
    var tint: Color
    let title: String
    let message: String
    var actionTitle: String? = nil
    var action: (() -> Void)? = nil
    var secondaryTitle: String? = nil
    var secondaryImage: String? = nil
    var secondaryAction: (() -> Void)? = nil

    var body: some View {
        VStack(spacing: 12) {
            NFTile(systemImage: systemImage, tint: tint, size: 52)
            Text(title)
                .font(.noteflow(17, weight: .bold))
                .foregroundStyle(NoteFlowColors.ink)
                .multilineTextAlignment(.center)
            Text(message)
                .font(.noteflow(13.5))
                .foregroundStyle(NoteFlowColors.muted)
                .multilineTextAlignment(.center)
            if actionTitle != nil || secondaryTitle != nil {
                HStack(spacing: 10) {
                    if let actionTitle, let action {
                        Button(actionTitle, action: action)
                            .buttonStyle(NFPrimaryButtonStyle(height: 40, fullWidth: false))
                    }
                    if let secondaryTitle, let secondaryAction {
                        Button(action: secondaryAction) {
                            HStack(spacing: 6) {
                                if let secondaryImage { Image(systemName: secondaryImage) }
                                Text(secondaryTitle)
                            }
                        }
                        .buttonStyle(NFSecondaryButtonStyle(height: 40, fullWidth: false))
                    }
                }
                .padding(.top, 4)
            }
        }
        .padding(24)
        .frame(maxWidth: 420)
        .nfCard()
        .nfEntrance(offset: CGSize(width: 0, height: 8), animation: NFMotion.standardEnter)
    }
}

/// Screen title used by every tab (matches web/Android headers).
struct NFScreenHeader<Trailing: View>: View {
    let title: String
    var subtitle: String? = nil
    @ViewBuilder var trailing: () -> Trailing

    var body: some View {
        HStack(alignment: .center, spacing: 10) {
            VStack(alignment: .leading, spacing: 2) {
                Text(title)
                    .font(.noteflow(28, weight: .bold))
                    .foregroundStyle(NoteFlowColors.ink)
                    .lineLimit(1)
                if let subtitle {
                    Text(subtitle)
                        .font(.noteflow(13, weight: .medium))
                        .foregroundStyle(NoteFlowColors.muted)
                        .lineLimit(1)
                }
            }
            Spacer(minLength: 8)
            trailing()
        }
    }
}

extension NFScreenHeader where Trailing == EmptyView {
    init(title: String, subtitle: String? = nil) {
        self.init(title: title, subtitle: subtitle) { EmptyView() }
    }
}

/// Sanka card: radius 12, surface fill, hairline border and a soft 6 % shadow.
struct NFCardModifier: ViewModifier {
    var background: Color = NoteFlowColors.bgSurface
    var border: Color = NoteFlowColors.borderSubtle
    var lineWidth: CGFloat = 1
    var stripe: Color? = nil

    @Environment(\.colorScheme) private var colorScheme

    func body(content: Content) -> some View {
        let shape = RoundedRectangle(cornerRadius: NFRadius.card, style: .continuous)
        let dark = colorScheme == .dark
        let shadowColor: Color = dark ? Color.black.opacity(0.24) : Color(hex: "#0F131A").opacity(0.06)
        return content
            .background(background)
            .overlay(alignment: .leading) {
                if let stripe {
                    Rectangle().fill(stripe).frame(width: 3)
                }
            }
            .clipShape(shape)
            .overlay(shape.strokeBorder(border, lineWidth: lineWidth))
            .background(
                shape
                    .fill(NoteFlowColors.bgSurface)
                    .shadow(color: shadowColor, radius: dark ? 8 : 6, y: 2)
            )
    }
}

extension View {
    func nfCard(background: Color = NoteFlowColors.bgSurface, border: Color = NoteFlowColors.borderSubtle, lineWidth: CGFloat = 1, stripe: Color? = nil) -> some View {
        modifier(NFCardModifier(background: background, border: border, lineWidth: lineWidth, stripe: stripe))
    }

    /// Collapses a header after ~40 pt of continuous scrolling down; expands on scroll up or at the top (iOS 18+).
    func nfCollapseOnScroll(_ collapsed: Binding<Bool>, scrolled: Binding<Bool>) -> some View {
        modifier(NFCollapseOnScroll(collapsed: collapsed, scrolled: scrolled))
    }
}

struct NFHeaderHeightKey: PreferenceKey {
    static let defaultValue: CGFloat = 0

    static func reduce(value: inout CGFloat, nextValue: () -> CGFloat) {
        value = max(value, nextValue())
    }
}

struct NFScrollMetrics: Equatable {
    var offset: CGFloat
    var contentHeight: CGFloat
    var containerHeight: CGFloat
}

struct NFCollapseOnScroll: ViewModifier {
    @Binding var collapsed: Bool
    @Binding var scrolled: Bool
    @State private var lastOffset: CGFloat = 0
    @State private var travel: CGFloat = 0
    @State private var lastToggle: Date = .distantPast

    func body(content: Content) -> some View {
        if #available(iOS 18.0, *) {
            content.onScrollGeometryChange(for: NFScrollMetrics.self, of: { geo in
                NFScrollMetrics(
                    offset: geo.contentOffset.y + geo.contentInsets.top,
                    contentHeight: geo.contentSize.height,
                    containerHeight: geo.containerSize.height - geo.contentInsets.top - geo.contentInsets.bottom
                )
            }, action: { _, metrics in
                handle(metrics)
            })
        } else {
            content
        }
    }

    private func handle(_ metrics: NFScrollMetrics) {
        let isScrolled = metrics.offset > 2
        if scrolled != isScrolled { scrolled = isScrolled }
        let maxOffset = max(0, metrics.contentHeight - metrics.containerHeight)
        // Clamp so rubber-banding at either end doesn't count as scrolling.
        let y = min(max(metrics.offset, 0), maxOffset)
        let delta = y - lastOffset
        lastOffset = y
        if metrics.offset <= 4 {
            travel = 0
            setCollapsed(false)
            return
        }
        if !collapsed && maxOffset < 80 { return }
        if Date().timeIntervalSince(lastToggle) < 0.3 {
            travel = 0
            return
        }
        if (delta > 0) != (travel > 0) { travel = 0 }
        travel += delta
        if travel > 40 {
            travel = 0
            setCollapsed(true)
        } else if travel < -40 {
            travel = 0
            setCollapsed(false)
        }
    }

    private func setCollapsed(_ value: Bool) {
        guard collapsed != value else { return }
        lastToggle = Date()
        withAnimation(.spring(response: 0.35, dampingFraction: 0.86)) {
            collapsed = value
        }
    }
}

/// Horizontal shake used for wrong PIN feedback.
struct NFShake: GeometryEffect {
    var animatableData: CGFloat

    func effectValue(size: CGSize) -> ProjectionTransform {
        ProjectionTransform(CGAffineTransform(translationX: 9 * sin(animatableData * .pi * 4), y: 0))
    }
}
