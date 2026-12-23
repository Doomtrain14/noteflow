import SwiftUI
import UIKit

/// Shared corner radius scale (matches web `--r-*` tokens and Android `NfRadius`).
enum NFRadius {
    static let xs: CGFloat = 4
    static let sm: CGFloat = 6
    static let md: CGFloat = 8
    static let lg: CGFloat = 10
    static let xl: CGFloat = 14
    static let bar: CGFloat = 16
}

extension NoteFlowColors {
    static let borderStrong = Color(uiColor: UIColor { tc in
        tc.userInterfaceStyle == .dark
            ? UIColor(red: 0xAB / 255.0, green: 0xB2 / 255.0, blue: 0xBF / 255.0, alpha: 0.26)
            : UIColor(red: 0x0F / 255.0, green: 0x13 / 255.0, blue: 0x1A / 255.0, alpha: 0.15)
    })
    static let segmentThumb = Color(uiColor: UIColor { tc in
        tc.userInterfaceStyle == .dark
            ? UIColor(red: 0x3A / 255.0, green: 0x41 / 255.0, blue: 0x4D / 255.0, alpha: 1.0)
            : UIColor.white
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

// MARK: - Buttons

/// Press feedback without the system highlight: a quick spring scale.
struct NFPressStyle: ButtonStyle {
    var scale: CGFloat = 0.96

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed ? scale : 1)
            .animation(.spring(response: 0.25, dampingFraction: 0.7), value: configuration.isPressed)
    }
}

enum NFButtonKind {
    case primary, secondary, danger, ghost
}

struct NFButtonStyle: ButtonStyle {
    var kind: NFButtonKind = .primary
    var height: CGFloat = 44
    var fullWidth: Bool = false
    var horizontalPadding: CGFloat = 16
    var fontSize: CGFloat = 14.5

    @Environment(\.nfAccent) private var accent
    @Environment(\.isEnabled) private var isEnabled

    func makeBody(configuration: Configuration) -> some View {
        let shape = RoundedRectangle(cornerRadius: NFRadius.md, style: .continuous)
        let palette = colors()
        return configuration.label
            .font(.noteflow(fontSize, weight: .semibold))
            .lineLimit(1)
            .padding(.horizontal, horizontalPadding)
            .frame(maxWidth: fullWidth ? .infinity : nil)
            .frame(height: height)
            .foregroundStyle(palette.fg)
            .background(palette.bg, in: shape)
            .overlay {
                if kind == .primary {
                    shape.fill(LinearGradient(colors: [.white.opacity(0.18), .clear], startPoint: .top, endPoint: .center))
                        .allowsHitTesting(false)
                }
            }
            .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
            .shadow(color: kind == .primary && isEnabled ? accent.opacity(0.28) : .clear, radius: 8, y: 3)
            .contentShape(shape)
            .scaleEffect(configuration.isPressed ? 0.97 : 1)
            .opacity(isEnabled ? 1 : 0.5)
            .animation(.spring(response: 0.25, dampingFraction: 0.7), value: configuration.isPressed)
    }

    private func colors() -> (fg: Color, bg: Color, border: Color) {
        switch kind {
        case .primary:
            return (.white, accent, accent.opacity(0.0))
        case .secondary:
            return (NoteFlowColors.ink, NoteFlowColors.bgElevated, NoteFlowColors.borderStrong)
        case .danger:
            return (NoteFlowColors.dangerRed, NoteFlowColors.dangerRed.opacity(0.10), NoteFlowColors.dangerRed.opacity(0.35))
        case .ghost:
            return (accent, Color.clear, Color.clear)
        }
    }
}

struct NFIconButton: View {
    let systemImage: String
    var tint: Color? = nil
    var active: Bool = false
    var size: CGFloat = 34
    var label: String = ""
    let action: () -> Void

    @Environment(\.nfAccent) private var accent

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: NFRadius.md, style: .continuous)
        Button(action: action) {
            Image(systemName: systemImage)
                .font(.system(size: size * 0.46, weight: .semibold))
                .foregroundStyle(active ? accent : (tint ?? NoteFlowColors.muted))
                .symbolEffect(.bounce, value: active)
                .frame(width: size, height: size)
                .background(active ? accent.opacity(0.14) : Color.clear, in: shape)
                .contentShape(shape)
        }
        .buttonStyle(NFPressStyle(scale: 0.86))
        .accessibilityLabel(label)
    }
}

/// Floating quick-create button (square-ish, radius 14, like web `.nf-fab`).
struct NFFab: View {
    let action: () -> Void
    @Environment(\.nfAccent) private var accent

    var body: some View {
        Button {
            NoteFlowHaptics.tap()
            action()
        } label: {
            Image(systemName: "plus")
                .font(.system(size: 22, weight: .bold))
                .foregroundStyle(.white)
                .frame(width: 54, height: 54)
                .background(accent, in: RoundedRectangle(cornerRadius: NFRadius.xl, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: NFRadius.xl, style: .continuous)
                        .fill(LinearGradient(colors: [.white.opacity(0.22), .clear], startPoint: .top, endPoint: .center))
                        .allowsHitTesting(false)
                )
                .shadow(color: accent.opacity(0.38), radius: 12, y: 6)
        }
        .buttonStyle(NFPressStyle(scale: 0.9))
        .accessibilityLabel("New note")
    }
}

// MARK: - Inputs

struct NFTextField: View {
    let placeholder: String
    @Binding var text: String
    var systemImage: String? = nil
    var secure: Bool = false
    var clearable: Bool = false
    var keyboard: UIKeyboardType = .default
    var height: CGFloat = 44
    var fontSize: CGFloat = 15
    var onSubmit: () -> Void = {}

    @FocusState private var focused: Bool
    @State private var reveal = false
    @Environment(\.nfAccent) private var accent

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: NFRadius.md, style: .continuous)
        HStack(spacing: 8) {
            if let systemImage {
                Image(systemName: systemImage)
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(focused ? accent : NoteFlowColors.muted)
            }
            Group {
                if secure && !reveal {
                    SecureField("", text: $text, prompt: Text(placeholder).foregroundColor(NoteFlowColors.muted))
                } else {
                    TextField("", text: $text, prompt: Text(placeholder).foregroundColor(NoteFlowColors.muted))
                }
            }
            .font(.noteflow(fontSize))
            .foregroundStyle(NoteFlowColors.ink)
            .tint(accent)
            .focused($focused)
            .textInputAutocapitalization(.never)
            .autocorrectionDisabled()
            .keyboardType(keyboard)
            .submitLabel(.done)
            .onSubmit(onSubmit)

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
                    Image(systemName: "xmark")
                        .font(.system(size: 10, weight: .bold))
                        .foregroundStyle(NoteFlowColors.muted)
                        .frame(width: 20, height: 20)
                        .background(NoteFlowColors.borderSubtle, in: RoundedRectangle(cornerRadius: NFRadius.xs, style: .continuous))
                }
                .buttonStyle(NFPressStyle(scale: 0.85))
                .accessibilityLabel("Clear")
            }
        }
        .padding(.horizontal, 12)
        .frame(height: height)
        .background(NoteFlowColors.bgElevated, in: shape)
        .overlay(shape.strokeBorder(focused ? accent : NoteFlowColors.borderSubtle, lineWidth: focused ? 1.5 : 1))
        .contentShape(shape)
        .onTapGesture { focused = true }
        .animation(.easeOut(duration: 0.15), value: focused)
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

/// Themed switch (rounded-square track and thumb) replacing the system `Toggle` look.
struct NFSwitchStyle: ToggleStyle {
    @Environment(\.nfAccent) private var accent

    func makeBody(configuration: Configuration) -> some View {
        HStack(spacing: 12) {
            configuration.label
                .frame(maxWidth: .infinity, alignment: .leading)
            ZStack {
                RoundedRectangle(cornerRadius: 7, style: .continuous)
                    .fill(configuration.isOn ? accent : NoteFlowColors.bgElevated)
                RoundedRectangle(cornerRadius: 7, style: .continuous)
                    .strokeBorder(configuration.isOn ? accent : NoteFlowColors.borderStrong, lineWidth: 1)
                RoundedRectangle(cornerRadius: 5, style: .continuous)
                    .fill(Color.white)
                    .frame(width: 18, height: 18)
                    .shadow(color: .black.opacity(0.2), radius: 2, y: 1)
                    .offset(x: configuration.isOn ? 9 : -9)
            }
            .frame(width: 42, height: 24)
        }
        .contentShape(Rectangle())
        .onTapGesture {
            NoteFlowHaptics.tick()
            withAnimation(.spring(response: 0.3, dampingFraction: 0.72)) {
                configuration.isOn.toggle()
            }
        }
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isButton)
        .accessibilityValue(configuration.isOn ? "On" : "Off")
    }
}

struct NFCheckbox: View {
    let checked: Bool
    var size: CGFloat = 22
    let action: () -> Void

    @Environment(\.nfAccent) private var accent

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: 5, style: .continuous)
        Button {
            NoteFlowHaptics.tick()
            action()
        } label: {
            ZStack {
                shape.fill(checked ? accent : Color.clear)
                shape.strokeBorder(checked ? accent : NoteFlowColors.borderStrong, lineWidth: 1.5)
                Image(systemName: "checkmark")
                    .font(.system(size: size * 0.52, weight: .bold))
                    .foregroundStyle(.white)
                    .scaleEffect(checked ? 1 : 0.3)
                    .opacity(checked ? 1 : 0)
            }
            .frame(width: size, height: size)
            .animation(.spring(response: 0.28, dampingFraction: 0.6), value: checked)
            .padding(4)
            .contentShape(Rectangle())
        }
        .buttonStyle(NFPressStyle(scale: 0.85))
        .accessibilityLabel(checked ? "Checked" : "Unchecked")
    }
}

/// Segmented control with a springy sliding thumb.
struct NFSegmented<T: Hashable>: View {
    let options: [(T, String)]
    @Binding var selection: T
    var height: CGFloat = 38

    @Namespace private var ns

    var body: some View {
        HStack(spacing: 0) {
            ForEach(Array(options.enumerated()), id: \.offset) { _, option in
                let active = option.0 == selection
                Button {
                    guard !active else { return }
                    NoteFlowHaptics.tick()
                    withAnimation(.spring(response: 0.34, dampingFraction: 0.78)) {
                        selection = option.0
                    }
                } label: {
                    Text(option.1)
                        .font(.noteflow(13.5, weight: active ? .semibold : .medium))
                        .foregroundStyle(active ? NoteFlowColors.ink : NoteFlowColors.muted)
                        .lineLimit(1)
                        .frame(maxWidth: .infinity)
                        .frame(height: height - 6)
                        .background {
                            if active {
                                RoundedRectangle(cornerRadius: NFRadius.sm, style: .continuous)
                                    .fill(NoteFlowColors.segmentThumb)
                                    .shadow(color: .black.opacity(0.12), radius: 3, y: 1)
                                    .matchedGeometryEffect(id: "nf-seg-thumb", in: ns)
                            }
                        }
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
        }
        .padding(3)
        .background(NoteFlowColors.bgElevated, in: RoundedRectangle(cornerRadius: NFRadius.md, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: NFRadius.md, style: .continuous).strokeBorder(NoteFlowColors.borderSubtle, lineWidth: 1))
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
        .background(tint.map { $0.opacity(0.14) } ?? NoteFlowColors.bgElevated, in: RoundedRectangle(cornerRadius: NFRadius.sm, style: .continuous))
    }
}

/// Selectable filter chip (quick filters, sort).
struct NFFilterChip: View {
    let text: String
    var systemImage: String? = nil
    var active: Bool = false
    let action: () -> Void

    @Environment(\.nfAccent) private var accent

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: NFRadius.md, style: .continuous)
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
            .animation(.easeOut(duration: 0.18), value: active)
        }
        .buttonStyle(NFPressStyle(scale: 0.94))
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
            .background(tint.opacity(0.14), in: RoundedRectangle(cornerRadius: NFRadius.md, style: .continuous))
    }
}

struct NFProgressBar: View {
    let value: Double
    var tint: Color

    var body: some View {
        GeometryReader { geo in
            ZStack(alignment: .leading) {
                RoundedRectangle(cornerRadius: 2, style: .continuous)
                    .fill(NoteFlowColors.bgElevated)
                RoundedRectangle(cornerRadius: 2, style: .continuous)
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
                            .buttonStyle(NFButtonStyle(kind: .primary, height: 40))
                    }
                    if let secondaryTitle, let secondaryAction {
                        Button(action: secondaryAction) {
                            HStack(spacing: 6) {
                                if let secondaryImage { Image(systemName: secondaryImage) }
                                Text(secondaryTitle)
                            }
                        }
                        .buttonStyle(NFButtonStyle(kind: .secondary, height: 40))
                    }
                }
                .padding(.top, 4)
            }
        }
        .padding(24)
        .frame(maxWidth: 420)
        .nfCard()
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

struct NFCardModifier: ViewModifier {
    var background: Color = NoteFlowColors.bgSurface
    var border: Color = NoteFlowColors.borderSubtle
    var lineWidth: CGFloat = 1
    var stripe: Color? = nil

    func body(content: Content) -> some View {
        let shape = RoundedRectangle(cornerRadius: NFRadius.lg, style: .continuous)
        content
            .background(background)
            .overlay(alignment: .leading) {
                if let stripe {
                    Rectangle().fill(stripe).frame(width: 3)
                }
            }
            .clipShape(shape)
            .overlay(shape.strokeBorder(border, lineWidth: lineWidth))
    }
}

extension View {
    func nfCard(background: Color = NoteFlowColors.bgSurface, border: Color = NoteFlowColors.borderSubtle, lineWidth: CGFloat = 1, stripe: Color? = nil) -> some View {
        modifier(NFCardModifier(background: background, border: border, lineWidth: lineWidth, stripe: stripe))
    }

    /// Reports scroll direction so the floating tab bar can minimize (iOS 18+; no-op on 17).
    func nfMinimizeOnScroll(_ onChange: @escaping (Bool) -> Void) -> some View {
        modifier(NFMinimizeOnScroll(onChange: onChange))
    }
}

struct NFMinimizeOnScroll: ViewModifier {
    let onChange: (Bool) -> Void
    @State private var lastY: CGFloat = 0
    @State private var travel: CGFloat = 0

    func body(content: Content) -> some View {
        if #available(iOS 18.0, *) {
            content.onScrollGeometryChange(for: CGFloat.self, of: { geo in
                geo.contentOffset.y + geo.contentInsets.top
            }, action: { _, y in
                handle(y)
            })
        } else {
            content
        }
    }

    private func handle(_ y: CGFloat) {
        let delta = y - lastY
        lastY = y
        if y <= 8 {
            travel = 0
            onChange(false)
            return
        }
        if (delta > 0) != (travel > 0) { travel = 0 }
        travel += delta
        if travel > 40 {
            onChange(true)
        } else if travel < -40 {
            onChange(false)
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

/// Themed list picker presented as a sheet (replaces system `Menu`/`Picker`).
struct NFPickerSheet<T: Hashable>: View {
    let title: String
    let options: [(T, String)]
    let selected: T
    let onSelect: (T) -> Void

    @Environment(\.dismiss) private var dismiss
    @Environment(\.nfAccent) private var accent

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(title)
                .font(.noteflow(17, weight: .bold))
                .foregroundStyle(NoteFlowColors.ink)
                .padding(.horizontal, 8)
                .padding(.top, 8)
            ScrollView {
                VStack(spacing: 2) {
                    ForEach(Array(options.enumerated()), id: \.offset) { _, option in
                        let active = option.0 == selected
                        Button {
                            NoteFlowHaptics.tick()
                            onSelect(option.0)
                            dismiss()
                        } label: {
                            HStack {
                                Text(option.1)
                                    .font(.noteflow(15, weight: active ? .semibold : .regular))
                                    .foregroundStyle(active ? accent : NoteFlowColors.ink)
                                Spacer()
                                if active {
                                    Image(systemName: "checkmark")
                                        .font(.system(size: 13, weight: .bold))
                                        .foregroundStyle(accent)
                                }
                            }
                            .padding(.horizontal, 12)
                            .frame(height: 44)
                            .background(active ? accent.opacity(0.12) : Color.clear, in: RoundedRectangle(cornerRadius: NFRadius.sm, style: .continuous))
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(NFPressStyle(scale: 0.98))
                    }
                }
            }
        }
        .padding(16)
        .presentationDetents([.medium, .large])
        .presentationDragIndicator(.visible)
        .presentationCornerRadius(NFRadius.xl)
        .presentationBackground(NoteFlowColors.bgSurface)
    }
}

enum NFTime {
    private static let isoFractional: ISO8601DateFormatter = {
        let f = ISO8601DateFormatter()
        f.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return f
    }()

    private static let isoPlain: ISO8601DateFormatter = {
        let f = ISO8601DateFormatter()
        f.formatOptions = [.withInternetDateTime]
        return f
    }()

    private static let shortDate: DateFormatter = {
        let f = DateFormatter()
        f.dateFormat = "MMM d"
        return f
    }()

    /// "Just now", "5m ago", … or "" when the server did not provide a timestamp.
    static func relative(_ raw: String) -> String {
        guard !raw.isEmpty else { return "" }
        let normalized = raw.replacingOccurrences(of: " ", with: "T")
        guard let date = isoFractional.date(from: normalized) ?? isoPlain.date(from: normalized) else { return "" }
        let secs = max(0, Date().timeIntervalSince(date))
        if secs < 45 { return "Just now" }
        if secs < 3600 { return "\(Int(secs / 60))m ago" }
        if secs < 86400 { return "\(Int(secs / 3600))h ago" }
        if secs < 86400 * 7 { return "\(Int(secs / 86400))d ago" }
        return shortDate.string(from: date)
    }
}
