import SwiftUI
import UIKit

enum NoteFlowThemeMode: String, CaseIterable, Identifiable {
    case system = "System"
    case light = "Light"
    case dark = "Dark"

    var id: String { rawValue }

    var colorScheme: ColorScheme? {
        switch self {
        case .system: return nil
        case .light: return .light
        case .dark: return .dark
        }
    }
}

struct NoteFlowAccentPreset: Identifiable, Equatable {
    let name: String
    let hex: String
    var id: String { hex }
}

/// Exact 9 curated Sanka accent presets.
let NOTEFLOW_ACCENT_PRESETS: [NoteFlowAccentPreset] = [
    NoteFlowAccentPreset(name: "Blue", hex: "#448AFF"),
    NoteFlowAccentPreset(name: "Cyan", hex: "#0891B2"),
    NoteFlowAccentPreset(name: "Teal", hex: "#0D9488"),
    NoteFlowAccentPreset(name: "Emerald", hex: "#10B981"),
    NoteFlowAccentPreset(name: "Amber", hex: "#F59E0B"),
    NoteFlowAccentPreset(name: "Orange", hex: "#F97316"),
    NoteFlowAccentPreset(name: "Coral", hex: "#F43F5E"),
    NoteFlowAccentPreset(name: "Red", hex: "#EA4335"),
    NoteFlowAccentPreset(name: "Violet", hex: "#7C3AED"),
]

enum NoteFlowHaptics {
    @MainActor static func tap() { UIImpactFeedbackGenerator(style: .light).impactOccurred() }
    @MainActor static func tick() { UISelectionFeedbackGenerator().selectionChanged() }
    @MainActor static func error() { UINotificationFeedbackGenerator().notificationOccurred(.error) }
}

extension Font {
    static func noteflow(_ size: CGFloat, weight: Font.Weight = .regular) -> Font {
        Font.custom("Outfit", size: size).weight(weight)
    }
}

enum NoteFlowColors {
    static let defaultAccentHex = "#448AFF"
    static let dangerRed = Color(hex: "#EA4335")
    static let vaultViolet = Color(hex: "#7C3AED")
    static let successGreen = Color(hex: "#10B981")

    // Exact Sanka Gallery Daylight (Light) & One Dark Pro (Dark)
    static let bgCanvas = Color(uiColor: UIColor { tc in
        tc.userInterfaceStyle == .dark
            ? UIColor(red: 0x28 / 255.0, green: 0x2C / 255.0, blue: 0x34 / 255.0, alpha: 1.0)
            : UIColor(red: 0xF6 / 255.0, green: 0xF7 / 255.0, blue: 0xF9 / 255.0, alpha: 1.0)
    })
    static let bgSurface = Color(uiColor: UIColor { tc in
        tc.userInterfaceStyle == .dark
            ? UIColor(red: 0x2C / 255.0, green: 0x31 / 255.0, blue: 0x3A / 255.0, alpha: 1.0)
            : UIColor.white
    })
    static let bgChrome = Color(uiColor: UIColor { tc in
        tc.userInterfaceStyle == .dark
            ? UIColor(red: 0x21 / 255.0, green: 0x25 / 255.0, blue: 0x2B / 255.0, alpha: 1.0)
            : UIColor.white
    })
    static let bgElevated = Color(uiColor: UIColor { tc in
        tc.userInterfaceStyle == .dark
            ? UIColor(red: 0x32 / 255.0, green: 0x38 / 255.0, blue: 0x42 / 255.0, alpha: 1.0)
            : UIColor(red: 0xEE / 255.0, green: 0xF0 / 255.0, blue: 0xF5 / 255.0, alpha: 1.0)
    })
    static let ink = Color(uiColor: UIColor { tc in
        tc.userInterfaceStyle == .dark
            ? UIColor(red: 0xDC / 255.0, green: 0xDF / 255.0, blue: 0xE4 / 255.0, alpha: 1.0)
            : UIColor(red: 0x0F / 255.0, green: 0x13 / 255.0, blue: 0x1A / 255.0, alpha: 1.0)
    })
    static let muted = Color(uiColor: UIColor { tc in
        tc.userInterfaceStyle == .dark
            ? UIColor(red: 0xAB / 255.0, green: 0xB2 / 255.0, blue: 0xBF / 255.0, alpha: 1.0)
            : UIColor(red: 0x52 / 255.0, green: 0x5B / 255.0, blue: 0x6B / 255.0, alpha: 1.0)
    })
    static let borderSubtle = Color(uiColor: UIColor { tc in
        tc.userInterfaceStyle == .dark
            ? UIColor(red: 0xAB / 255.0, green: 0xB2 / 255.0, blue: 0xBF / 255.0, alpha: 0.16)
            : UIColor(red: 0x0F / 255.0, green: 0x13 / 255.0, blue: 0x1A / 255.0, alpha: 0.09)
    })

    static let noteColorSwatches: [(String, Color)] = [
        ("default", Color(hex: "#94A3B8")),
        ("red", Color(hex: "#EF4444")),
        ("orange", Color(hex: "#F97316")),
        ("yellow", Color(hex: "#EAB308")),
        ("green", Color(hex: "#10B981")),
        ("teal", Color(hex: "#0D9488")),
        ("blue", Color(hex: "#3B82F6")),
        ("purple", Color(hex: "#8B5CF6")),
        ("pink", Color(hex: "#EC4899")),
    ]

    static func swatch(_ key: String) -> Color {
        noteColorSwatches.first { $0.0 == key }?.1 ?? Color(hex: "#94A3B8")
    }

    static func noteTint(_ color: String, dark: Bool) -> (bg: Color, border: Color) {
        switch color {
        case "red":
            return dark ? (Color(hex: "#7F1D1D").opacity(0.32), Color(hex: "#F87171").opacity(0.28)) : (Color(hex: "#FEF2F2"), Color(hex: "#FECACA"))
        case "orange":
            return dark ? (Color(hex: "#7C2D12").opacity(0.32), Color(hex: "#FB923C").opacity(0.28)) : (Color(hex: "#FFF7ED"), Color(hex: "#FED7AA"))
        case "yellow":
            return dark ? (Color(hex: "#713F12").opacity(0.32), Color(hex: "#FACC15").opacity(0.28)) : (Color(hex: "#FEFCE8"), Color(hex: "#FEF08A"))
        case "green":
            return dark ? (Color(hex: "#064E3B").opacity(0.32), Color(hex: "#34D399").opacity(0.28)) : (Color(hex: "#ECFDF5"), Color(hex: "#A7F3D0"))
        case "teal":
            return dark ? (Color(hex: "#134E4A").opacity(0.32), Color(hex: "#2DD4BF").opacity(0.28)) : (Color(hex: "#F0FDFA"), Color(hex: "#99F6E4"))
        case "blue":
            return dark ? (Color(hex: "#1E3A8A").opacity(0.32), Color(hex: "#60A5FA").opacity(0.28)) : (Color(hex: "#EFF6FF"), Color(hex: "#BFDBFE"))
        case "purple":
            return dark ? (Color(hex: "#4C1D95").opacity(0.32), Color(hex: "#A78BFA").opacity(0.28)) : (Color(hex: "#F5F3FF"), Color(hex: "#DDD6FE"))
        case "pink":
            return dark ? (Color(hex: "#831843").opacity(0.32), Color(hex: "#F472B6").opacity(0.28)) : (Color(hex: "#FDF2F8"), Color(hex: "#FBCFE8"))
        default:
            return (bgSurface, borderSubtle)
        }
    }
}

extension Color {
    init(hex: String) {
        let cleaned = hex.trimmingCharacters(in: CharacterSet.alphanumerics.inverted)
        var int: UInt64 = 0
        Scanner(string: cleaned).scanHexInt64(&int)
        let r, g, b: UInt64
        if cleaned.count == 6 {
            (r, g, b) = ((int >> 16) & 0xFF, (int >> 8) & 0xFF, int & 0xFF)
        } else {
            (r, g, b) = (0x44, 0x8A, 0xFF)
        }
        self.init(.sRGB, red: Double(r) / 255, green: Double(g) / 255, blue: Double(b) / 255, opacity: 1)
    }
}

extension View {
    /// The Liquid Glass tab bar shrinks while scrolling down and returns on scroll up (iOS 26+).
    @ViewBuilder
    func noteflowTabBarMinimizeOnScroll() -> some View {
        if #available(iOS 26.0, *) {
            self.tabBarMinimizeBehavior(.onScrollDown)
        } else {
            self
        }
    }

    /// Header buttons and menus: Liquid Glass on iOS 26+, flat Sanka squares before.
    func nfHeaderButton(prominent: Bool = false) -> some View {
        modifier(NFHeaderButtonModifier(prominent: prominent))
    }
}

struct NFHeaderButtonModifier: ViewModifier {
    let prominent: Bool

    func body(content: Content) -> some View {
        if #available(iOS 26.0, *) {
            if prominent {
                content
                    .menuStyle(.button)
                    .buttonStyle(.glassProminent)
                    .buttonBorderShape(.roundedRectangle(radius: 12))
            } else {
                content
                    .menuStyle(.button)
                    .buttonStyle(.glass)
                    .buttonBorderShape(.roundedRectangle(radius: 12))
            }
        } else {
            content
                .menuStyle(.button)
                .buttonStyle(NFSquareButtonStyle(prominent: prominent))
        }
    }
}
