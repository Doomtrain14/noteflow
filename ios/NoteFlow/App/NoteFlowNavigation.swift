import SwiftUI

/// Sanka-style floating glass tab bar for phones. The active pill slides between tabs, icons bounce
/// on selection, and the bar collapses into a compact glass pill while scrolling down.
struct NFFloatingTabBar: View {
    @Binding var selection: NoteFlowTab
    let minimized: Bool
    let badges: [NoteFlowTab: Int]
    let onExpand: () -> Void

    @Environment(\.nfAccent) private var accent
    @Namespace private var ns

    var body: some View {
        ZStack(alignment: .bottom) {
            fullBar
                .scaleEffect(x: minimized ? 0.42 : 1, y: minimized ? 0.72 : 1, anchor: .bottom)
                .offset(y: minimized ? 14 : 0)
                .opacity(minimized ? 0 : 1)
                .allowsHitTesting(!minimized)
            miniPill
                .scaleEffect(minimized ? 1 : 0.7, anchor: .bottom)
                .opacity(minimized ? 1 : 0)
                .allowsHitTesting(minimized)
        }
        .animation(.spring(response: 0.42, dampingFraction: 0.76), value: minimized)
    }

    private var fullBar: some View {
        HStack(spacing: 0) {
            ForEach(NoteFlowTab.allCases) { tab in
                let active = tab == selection
                Button {
                    guard tab != selection else { return }
                    NoteFlowHaptics.tick()
                    withAnimation(.spring(response: 0.44, dampingFraction: 0.72)) {
                        selection = tab
                    }
                } label: {
                    VStack(spacing: 3) {
                        ZStack(alignment: .topTrailing) {
                            Image(systemName: active ? tab.symbol : tab.outlinedSymbol)
                                .font(.system(size: 19, weight: active ? .semibold : .regular))
                                .scaleEffect(active ? 1.1 : 1)
                                .symbolEffect(.bounce, value: active)
                                .frame(width: 28, height: 24)
                            if let count = badges[tab], count > 0 {
                                NFBadge(count: count)
                                    .offset(x: 9, y: -6)
                            }
                        }
                        Text(tab.rawValue)
                            .font(.noteflow(10.5, weight: active ? .semibold : .medium))
                            .lineLimit(1)
                    }
                    .foregroundStyle(active ? accent : NoteFlowColors.muted)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .background {
                        if active {
                            RoundedRectangle(cornerRadius: NFRadius.lg, style: .continuous)
                                .fill(accent.opacity(0.14))
                                .matchedGeometryEffect(id: "nf-tab-indicator", in: ns)
                        }
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(NFPressStyle(scale: 0.9))
                .accessibilityLabel(tab.rawValue)
                .accessibilityAddTraits(active ? .isSelected : [])
            }
        }
        .padding(6)
        .frame(height: 64)
        .frame(maxWidth: 560)
        .noteflowGlass(RoundedRectangle(cornerRadius: NFRadius.bar, style: .continuous), interactive: true)
    }

    private var miniPill: some View {
        let anyBadge = badges.values.contains { $0 > 0 }
        return Button(action: {
            NoteFlowHaptics.tap()
            onExpand()
        }) {
            HStack(spacing: 8) {
                ZStack(alignment: .topTrailing) {
                    Image(systemName: selection.symbol)
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundStyle(.white)
                        .frame(width: 36, height: 36)
                        .background(accent, in: RoundedRectangle(cornerRadius: NFRadius.lg, style: .continuous))
                    if anyBadge {
                        RoundedRectangle(cornerRadius: 3, style: .continuous)
                            .fill(NoteFlowColors.dangerRed)
                            .frame(width: 10, height: 10)
                            .offset(x: 3, y: -3)
                    }
                }
                Text(selection.rawValue)
                    .font(.noteflow(13.5, weight: .semibold))
                    .foregroundStyle(NoteFlowColors.ink)
                Image(systemName: "chevron.up")
                    .font(.system(size: 11, weight: .bold))
                    .foregroundStyle(NoteFlowColors.muted)
            }
            .padding(.leading, 7)
            .padding(.trailing, 14)
            .frame(height: 50)
            .noteflowGlass(RoundedRectangle(cornerRadius: NFRadius.xl, style: .continuous), interactive: true)
        }
        .buttonStyle(NFPressStyle(scale: 0.94))
        .accessibilityLabel("Show tabs, current \(selection.rawValue)")
    }
}

struct NFBadge: View {
    let count: Int

    var body: some View {
        Text(count > 99 ? "99+" : "\(count)")
            .font(.system(size: 9.5, weight: .bold))
            .foregroundStyle(.white)
            .padding(.horizontal, 4)
            .frame(minWidth: 16, minHeight: 16)
            .background(NoteFlowColors.dangerRed, in: RoundedRectangle(cornerRadius: 5, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 5, style: .continuous).strokeBorder(NoteFlowColors.bgChrome, lineWidth: 1.5))
    }
}

/// iPad navigation rail with a sliding indicator (mirrors web DesktopNavRail and Android NoteFlowRail).
struct NFSideRail: View {
    @Binding var selection: NoteFlowTab
    let badges: [NoteFlowTab: Int]
    let onNew: () -> Void

    @Environment(\.nfAccent) private var accent
    @Namespace private var ns

    var body: some View {
        VStack(spacing: 6) {
            Image("AppLogo")
                .resizable()
                .scaledToFit()
                .frame(width: 40, height: 40)
                .clipShape(RoundedRectangle(cornerRadius: NFRadius.lg, style: .continuous))
                .padding(.bottom, 10)

            Button {
                NoteFlowHaptics.tap()
                onNew()
            } label: {
                Image(systemName: "plus")
                    .font(.system(size: 18, weight: .bold))
            }
            .buttonStyle(NFButtonStyle(kind: .primary, height: 44, horizontalPadding: 13))
            .accessibilityLabel("New note")
            .padding(.bottom, 18)

            ForEach(NoteFlowTab.allCases) { tab in
                let active = tab == selection
                Button {
                    guard tab != selection else { return }
                    NoteFlowHaptics.tick()
                    withAnimation(.spring(response: 0.44, dampingFraction: 0.74)) {
                        selection = tab
                    }
                } label: {
                    VStack(spacing: 4) {
                        ZStack(alignment: .topTrailing) {
                            Image(systemName: active ? tab.symbol : tab.outlinedSymbol)
                                .font(.system(size: 19, weight: active ? .semibold : .regular))
                                .symbolEffect(.bounce, value: active)
                                .frame(width: 28, height: 24)
                            if let count = badges[tab], count > 0 {
                                NFBadge(count: count).offset(x: 9, y: -6)
                            }
                        }
                        Text(tab.rawValue)
                            .font(.noteflow(11, weight: active ? .semibold : .medium))
                    }
                    .foregroundStyle(active ? accent : NoteFlowColors.muted)
                    .frame(width: 66, height: 58)
                    .background {
                        if active {
                            RoundedRectangle(cornerRadius: NFRadius.lg, style: .continuous)
                                .fill(accent.opacity(0.14))
                                .matchedGeometryEffect(id: "nf-rail-indicator", in: ns)
                        }
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(NFPressStyle(scale: 0.92))
                .accessibilityLabel(tab.rawValue)
                .accessibilityAddTraits(active ? .isSelected : [])
            }
            Spacer(minLength: 0)
        }
        .padding(.vertical, 16)
        .frame(width: 84)
        .frame(maxHeight: .infinity)
        .background(NoteFlowColors.bgChrome.ignoresSafeArea())
    }
}
