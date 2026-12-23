import SwiftUI

/// Everything a note card needs besides the note itself.
struct NoteCardContext {
    let sections: [NoteSection]
    let dark: Bool
    let vaultUnlocked: Bool
    let isTrash: Bool
    let accent: Color
    let selectedId: String?
    let resolveURL: (String?) -> URL?
    let onRestore: (String) -> Void
    let onDelete: (String) -> Void
    /// Card reveal: replays when the key changes (see `NFBubbleRevealModifier`).
    var revealKey: String = ""
    /// Flat display positions keyed by `NFReveal.positionKey(group:item:)`.
    var revealPositions: [String: Int] = [:]
    var isFastScrolling: () -> Bool = { false }
    /// Cards playing their exit animation before they leave the list.
    var deletingIds: Set<String> = []

    func section(for note: Note) -> NoteSection? {
        guard let sid = note.sectionId else { return nil }
        return sections.first { $0.id == sid }
    }

    func staggerIndex(group: String, item: String) -> Int {
        NFReveal.staggerIndex(forPosition: revealPositions[NFReveal.positionKey(group: group, item: item)] ?? Int.max)
    }
}

extension View {
    /// Bubble-grow reveal for a note card (or timeline row) inside `group`.
    func nfNoteReveal(group: String, noteId: String, context: NoteCardContext) -> some View {
        nfBubbleReveal(
            itemKey: NFReveal.positionKey(group: group, item: noteId),
            revealKey: context.revealKey,
            staggerIndex: context.staggerIndex(group: group, item: noteId),
            isFastScrolling: context.isFastScrolling,
            isDeleting: context.deletingIds.contains(noteId)
        )
    }
}

enum NoteCardStyle {
    case list, grid2, grid3, timeline
}

struct NoteCard: View {
    let note: Note
    let style: NoteCardStyle
    let context: NoteCardContext
    let onTap: () -> Void

    private var lockedHidden: Bool { note.isLocked && !context.vaultUnlocked }
    private var excerpt: String { lockedHidden ? "" : note.plainTextSummary }

    var body: some View {
        let tint = NoteFlowColors.noteTint(note.color, dark: context.dark)
        let selected = context.selectedId == note.id
        let stripe: Color? = note.color == "default" ? nil : NoteFlowColors.swatch(note.color)
        let card = cardBody
            .frame(maxWidth: .infinity, alignment: .leading)
            .nfCard(
                background: tint.bg,
                border: selected ? context.accent : tint.border,
                lineWidth: selected ? 1.5 : 1,
                stripe: stripe
            )

        if context.isTrash {
            card
        } else {
            Button(action: onTap) { card }
                .buttonStyle(NFPressStyle(scale: 0.97))
                .accessibilityIdentifier("note-\(NoteOrganizer.displayTitle(note))")
        }
    }

    @ViewBuilder
    private var cardBody: some View {
        switch style {
        case .list:
            listBody
        case .grid2, .grid3, .timeline:
            compactBody
        }
    }

    // MARK: List

    private var listBody: some View {
        let photoURL: URL? = lockedHidden ? nil : context.resolveURL(note.firstPhotoUrl)
        return VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .top, spacing: 10) {
                VStack(alignment: .leading, spacing: 3) {
                    titleLine(size: 16, lines: 1)
                    updatedLabel
                }
                Spacer(minLength: 0)
                if let photoURL {
                    thumbnail(photoURL, size: 48)
                }
            }
            if lockedHidden {
                lockedPlaceholder
            } else if !excerpt.isEmpty {
                Text(excerpt)
                    .font(.noteflow(14))
                    .foregroundStyle(NoteFlowColors.muted)
                    .lineLimit(2)
                    .multilineTextAlignment(.leading)
            }
            if !lockedHidden {
                chipsRow(maxTags: 3, showFolder: true)
            }
            if context.isTrash {
                trashActions(compact: false)
            }
        }
        .padding(14)
    }

    // MARK: Grid / timeline

    private var compactBody: some View {
        let coverURL: URL? = (lockedHidden || style == .timeline) ? nil : context.resolveURL(note.firstPhotoUrl)
        let thumbURL: URL? = (!lockedHidden && style == .timeline) ? context.resolveURL(note.firstPhotoUrl) : nil
        let lines: Int = style == .grid2 ? 5 : (style == .grid3 ? 3 : 2)
        let pad: CGFloat = style == .grid3 ? 10 : 12
        return VStack(alignment: .leading, spacing: 0) {
            if let coverURL {
                cover(coverURL)
            }
            VStack(alignment: .leading, spacing: 6) {
                HStack(alignment: .top, spacing: 8) {
                    titleLine(size: style == .grid3 ? 13.5 : 14.5, lines: 2)
                    Spacer(minLength: 0)
                    if let thumbURL {
                        thumbnail(thumbURL, size: 40)
                    }
                }
                if lockedHidden {
                    lockedPlaceholder
                } else if !excerpt.isEmpty {
                    Text(excerpt)
                        .font(.noteflow(style == .grid3 ? 12 : 13))
                        .foregroundStyle(NoteFlowColors.muted)
                        .lineLimit(lines)
                        .multilineTextAlignment(.leading)
                }
                updatedLabel
                if !lockedHidden {
                    switch style {
                    case .grid2:
                        chipsRow(maxTags: 1, showFolder: false)
                    case .grid3:
                        chipsRow(maxTags: 0, showFolder: false)
                    default:
                        chipsRow(maxTags: 2, showFolder: true)
                    }
                }
                if context.isTrash {
                    trashActions(compact: true)
                }
            }
            .padding(pad)
        }
    }

    // MARK: Pieces

    private func titleLine(size: CGFloat, lines: Int) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 5) {
            if note.isPinned {
                Image(systemName: "pin.fill")
                    .font(.system(size: size * 0.66, weight: .semibold))
                    .foregroundStyle(context.accent)
            }
            if note.isLocked {
                Image(systemName: "lock.fill")
                    .font(.system(size: size * 0.66, weight: .semibold))
                    .foregroundStyle(NoteFlowColors.vaultViolet)
            }
            Text(note.title.isEmpty ? "Untitled Note" : note.title)
                .font(.noteflow(size, weight: .semibold))
                .foregroundStyle(NoteFlowColors.ink)
                .lineLimit(lines)
                .multilineTextAlignment(.leading)
        }
    }

    @ViewBuilder
    private var updatedLabel: some View {
        if NFDates.parse(note.updatedAt) != nil {
            TimelineView(.everyMinute) { timeline in
                Text(NFTime.relative(note.updatedAt, now: timeline.date))
                    .font(.noteflow(11.5, weight: .medium))
                    .foregroundStyle(NoteFlowColors.muted)
                    .lineLimit(1)
            }
        }
    }

    private var lockedPlaceholder: some View {
        HStack(spacing: 6) {
            Image(systemName: "lock.fill")
                .font(.system(size: 11))
                .foregroundStyle(NoteFlowColors.vaultViolet)
            Text(style == .grid3 ? "Locked note" : "Locked note — enter PIN to view")
                .font(.noteflow(12.5, weight: .medium))
                .foregroundStyle(NoteFlowColors.muted)
                .lineLimit(2)
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 8)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(NoteFlowColors.bgElevated, in: RoundedRectangle(cornerRadius: NFRadius.chip, style: .continuous))
    }

    @ViewBuilder
    private func chipsRow(maxTags: Int, showFolder: Bool) -> some View {
        let progress = note.checklistProgress
        let section: NoteSection? = showFolder ? context.section(for: note) : nil
        let tags: [String] = Array(note.tags.prefix(maxTags))
        if progress.total > 0 || section != nil || !tags.isEmpty {
            HStack(spacing: 6) {
                if progress.total > 0 {
                    NFChip(
                        text: "\(progress.done)/\(progress.total)",
                        systemImage: "checkmark.square.fill",
                        tint: progress.done == progress.total ? NoteFlowColors.successGreen : context.accent
                    )
                }
                if let section {
                    NFChip(text: section.name, systemImage: "folder.fill")
                }
                ForEach(tags, id: \.self) { tag in
                    NFChip(text: "#\(tag)")
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .clipped()
        }
    }

    private func thumbnail(_ url: URL, size: CGFloat) -> some View {
        AsyncImage(url: url) { image in
            image.resizable().scaledToFill()
        } placeholder: {
            NoteFlowColors.bgElevated
        }
        .frame(width: size, height: size)
        .clipShape(RoundedRectangle(cornerRadius: NFRadius.chip, style: .continuous))
    }

    private func cover(_ url: URL) -> some View {
        Color.clear
            .aspectRatio(16.0 / 10.0, contentMode: .fit)
            .overlay {
                AsyncImage(url: url) { image in
                    image.resizable().scaledToFill()
                } placeholder: {
                    NoteFlowColors.bgElevated
                }
            }
            .clipped()
    }

    @ViewBuilder
    private func trashActions(compact: Bool) -> some View {
        let titleKey = NoteOrganizer.displayTitle(note)
        if compact {
            HStack(spacing: 6) {
                Button {
                    context.onRestore(note.id)
                } label: {
                    Image(systemName: "arrow.uturn.backward")
                }
                .buttonStyle(NFSecondaryButtonStyle(height: 32))
                .accessibilityLabel("Restore")
                .accessibilityIdentifier("restore-\(titleKey)")
                Button {
                    context.onDelete(note.id)
                } label: {
                    Image(systemName: "trash")
                }
                .buttonStyle(NFSecondaryButtonStyle(tint: NoteFlowColors.dangerRed, height: 32))
                .accessibilityLabel("Delete forever")
                .accessibilityIdentifier("deleteForever-\(titleKey)")
            }
        } else {
            HStack(spacing: 8) {
                Button {
                    context.onRestore(note.id)
                } label: {
                    Label("Restore", systemImage: "arrow.uturn.backward")
                }
                .buttonStyle(NFSecondaryButtonStyle(height: 36))
                .accessibilityIdentifier("restore-\(titleKey)")
                Button {
                    context.onDelete(note.id)
                } label: {
                    Label("Delete", systemImage: "trash")
                }
                .buttonStyle(NFSecondaryButtonStyle(tint: NoteFlowColors.dangerRed, height: 36))
                .accessibilityLabel("Delete forever")
                .accessibilityIdentifier("deleteForever-\(titleKey)")
            }
        }
    }
}

/// Collapsible group header (folder / tag / month). In the timeline it renders as a pill on the rail.
struct NoteGroupHeader: View {
    let group: NoteGroup
    let count: Int
    let collapsed: Bool
    let pill: Bool
    let onToggle: () -> Void

    @Environment(\.nfAccent) private var accent

    private var symbol: String? {
        switch group.kind {
        case .folder: return group.title == NoteOrganizer.unfiledTitle ? "tray.fill" : "folder.fill"
        case .month: return "calendar"
        case .tag, .none: return nil
        }
    }

    private var displayTitle: String {
        if group.kind == .tag && group.id != "tag:__untagged" { return "#\(group.title)" }
        return group.title
    }

    var body: some View {
        Button(action: onToggle) {
            HStack(spacing: 8) {
                if let symbol {
                    Image(systemName: symbol)
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(accent)
                }
                Text(displayTitle)
                    .font(.noteflow(14.5, weight: .semibold))
                    .foregroundStyle(NoteFlowColors.ink)
                    .lineLimit(1)
                Text("\(count)")
                    .font(.noteflow(11.5, weight: .semibold))
                    .foregroundStyle(NoteFlowColors.muted)
                    .padding(.horizontal, 7)
                    .frame(minWidth: 22, minHeight: 20)
                    .background(NoteFlowColors.bgElevated, in: RoundedRectangle(cornerRadius: NFRadius.sm, style: .continuous))
                if !pill {
                    Spacer(minLength: 0)
                }
                Image(systemName: "chevron.down")
                    .font(.system(size: 11, weight: .bold))
                    .foregroundStyle(NoteFlowColors.muted)
                    .rotationEffect(.degrees(collapsed ? -90 : 0))
            }
            .padding(.horizontal, pill ? 12 : 2)
            .padding(.vertical, 6)
            .background {
                if pill {
                    Capsule().fill(NoteFlowColors.bgSurface)
                    Capsule().strokeBorder(NoteFlowColors.borderStrong, lineWidth: 1)
                }
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(NFPressStyle(scale: 0.98))
        .accessibilityLabel("\(displayTitle), \(count) notes, \(collapsed ? "collapsed" : "expanded")")
    }
}
