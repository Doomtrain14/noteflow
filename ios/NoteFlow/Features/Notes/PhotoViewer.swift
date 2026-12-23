import ImageIO
import SwiftUI
import UIKit

// MARK: - Image loading

/// Max pixel sizes requested from the image pipeline.
enum NFImageSize {
    static let viewer: CGFloat = 2400
    static let inline: CGFloat = 1400
    static let thumb: CGFloat = 160
}

/// Downsampling image loader over `URLSession.shared` (same caching and auth behaviour as `AsyncImage`)
/// with an in-memory cache so the editor, viewer and film strip share decoded images.
final class NFImagePipeline: @unchecked Sendable {
    static let shared = NFImagePipeline()

    private let cache = NSCache<NSString, UIImage>()
    private let lock = NSLock()
    private var inFlight: [String: Task<UIImage, Error>] = [:]

    init() {
        cache.totalCostLimit = 192 * 1024 * 1024
    }

    private static func key(_ url: URL, _ maxPixel: CGFloat) -> String {
        "\(url.absoluteString)#\(Int(maxPixel))"
    }

    func cached(_ url: URL, maxPixel: CGFloat) -> UIImage? {
        cache.object(forKey: Self.key(url, maxPixel) as NSString)
    }

    func image(for url: URL, maxPixel: CGFloat) async throws -> UIImage {
        let key = Self.key(url, maxPixel)
        if let hit = cache.object(forKey: key as NSString) { return hit }
        let task: Task<UIImage, Error> = lock.withLock {
            if let running = inFlight[key] { return running }
            let created = Task<UIImage, Error>.detached(priority: .userInitiated) {
                let (data, response) = try await URLSession.shared.data(from: url)
                if let http = response as? HTTPURLResponse, !(200..<300).contains(http.statusCode) {
                    throw URLError(.badServerResponse)
                }
                guard let decoded = NFImagePipeline.decode(data, maxPixel: maxPixel) else {
                    throw URLError(.cannotDecodeContentData)
                }
                return decoded
            }
            inFlight[key] = created
            return created
        }
        do {
            let image = try await task.value
            lock.withLock { inFlight[key] = nil }
            let cost = Int(image.size.width * image.size.height * image.scale * image.scale * 4)
            cache.setObject(image, forKey: key as NSString, cost: cost)
            return image
        } catch {
            lock.withLock { inFlight[key] = nil }
            throw error
        }
    }

    /// Warms the cache (e.g. the viewer's neighbouring pages).
    func prefetch(_ urls: [URL], maxPixel: CGFloat) {
        for url in urls where cached(url, maxPixel: maxPixel) == nil {
            Task { _ = try? await self.image(for: url, maxPixel: maxPixel) }
        }
    }

    static func decode(_ data: Data, maxPixel: CGFloat) -> UIImage? {
        let sourceOptions = [kCGImageSourceShouldCache: false] as CFDictionary
        guard let source = CGImageSourceCreateWithData(data as CFData, sourceOptions) else { return nil }
        let options = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceShouldCacheImmediately: true,
            kCGImageSourceThumbnailMaxPixelSize: Int(maxPixel),
        ] as CFDictionary
        guard let cgImage = CGImageSourceCreateThumbnailAtIndex(source, 0, options) else { return nil }
        return UIImage(cgImage: cgImage)
    }
}

enum NFImagePhase {
    case loading
    case success(UIImage)
    case failure

    var image: UIImage? {
        if case .success(let image) = self { return image }
        return nil
    }

    var failed: Bool {
        if case .failure = self { return true }
        return false
    }
}

/// Remote image that fades in once loaded (≤150 ms with reduced motion).
struct NFRemoteImage<Content: View>: View {
    let url: URL?
    let maxPixel: CGFloat
    let content: (NFImagePhase) -> Content

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var phase: NFImagePhase

    init(url: URL?, maxPixel: CGFloat, @ViewBuilder content: @escaping (NFImagePhase) -> Content) {
        self.url = url
        self.maxPixel = maxPixel
        self.content = content
        if let url, let hit = NFImagePipeline.shared.cached(url, maxPixel: maxPixel) {
            _phase = State(initialValue: .success(hit))
        } else {
            _phase = State(initialValue: .loading)
        }
    }

    var body: some View {
        content(phase)
            .task(id: url) { await load() }
    }

    private func load() async {
        guard let url else {
            phase = .failure
            return
        }
        if let hit = NFImagePipeline.shared.cached(url, maxPixel: maxPixel) {
            if phase.image !== hit { phase = .success(hit) }
            return
        }
        do {
            let image = try await NFImagePipeline.shared.image(for: url, maxPixel: maxPixel)
            guard !Task.isCancelled else { return }
            withAnimation(.easeOut(duration: reduceMotion ? 0.15 : 0.18)) { phase = .success(image) }
        } catch {
            guard !Task.isCancelled else { return }
            withAnimation(.easeOut(duration: 0.15)) { phase = .failure }
        }
    }
}

// MARK: - Viewer model & math

struct NFViewerPhoto: Identifiable, Equatable {
    /// Photo block id.
    let id: String
    let url: URL
    let caption: String
}

enum NFPhotoViewerModel {
    /// Every photo block with a non-blank url, in block order.
    static func photos(in blocks: [NoteBlock], resolve: (String?) -> URL?) -> [NFViewerPhoto] {
        blocks.compactMap { block in
            guard block.type == "photo" else { return nil }
            let raw = (block.url ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            guard !raw.isEmpty, let url = resolve(raw) else { return nil }
            let caption = (block.caption ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            return NFViewerPhoto(id: block.id, url: url, caption: caption)
        }
    }

    static func index(of blockId: String, in photos: [NFViewerPhoto]) -> Int {
        photos.firstIndex { $0.id == blockId } ?? 0
    }

    /// "2 / 4"; nil when there is a single photo.
    static func counterText(index: Int, count: Int) -> String? {
        guard count > 1 else { return nil }
        return "\(min(max(index, 0), count - 1) + 1) / \(count)"
    }

    static func neighbours(of index: Int, count: Int) -> [Int] {
        [index - 1, index + 1].filter { $0 >= 0 && $0 < count }
    }
}

enum NFZoomMath {
    static let minScale: CGFloat = 1
    static let maxScale: CGFloat = 4
    static let doubleTapScale: CGFloat = 2.5
    static let zoomedThreshold: CGFloat = 1.01
    static let dismissDistance: CGFloat = 120
    static let dismissVelocity: CGFloat = 900

    static func clampScale(_ value: CGFloat) -> CGFloat {
        min(maxScale, max(minScale, value))
    }

    /// Aspect-fit size of an image inside the container.
    static func fittedSize(image: CGSize, in container: CGSize) -> CGSize {
        guard image.width > 0, image.height > 0, container.width > 0, container.height > 0 else { return container }
        let ratio = min(container.width / image.width, container.height / image.height)
        return CGSize(width: image.width * ratio, height: image.height * ratio)
    }

    /// Keeps the scaled content covering the viewport: an image edge never moves inside it.
    static func clampOffset(_ proposed: CGSize, scale: CGFloat, container: CGSize, content: CGSize) -> CGSize {
        let maxX = max(0, (content.width * scale - container.width) / 2)
        let maxY = max(0, (content.height * scale - container.height) / 2)
        return CGSize(
            width: min(maxX, max(-maxX, proposed.width)),
            height: min(maxY, max(-maxY, proposed.height))
        )
    }

    /// Offset that keeps `anchor` (relative to the container centre) fixed while zooming from `from` to `to`.
    static func anchoredOffset(anchor: CGPoint, base: CGSize, from: CGFloat, to: CGFloat) -> CGSize {
        let k = from > 0 ? to / from : 1
        return CGSize(
            width: anchor.x * (1 - k) + base.width * k,
            height: anchor.y * (1 - k) + base.height * k
        )
    }

    /// Double-tap zoom (1× → `doubleTapScale`) anchored on the tap point, clamped to the content bounds.
    static func doubleTapOffset(tap: CGPoint, container: CGSize, content: CGSize) -> CGSize {
        let anchor = CGPoint(x: tap.x - container.width / 2, y: tap.y - container.height / 2)
        let proposed = anchoredOffset(anchor: anchor, base: .zero, from: 1, to: doubleTapScale)
        return clampOffset(proposed, scale: doubleTapScale, container: container, content: content)
    }

    struct DismissMetrics: Equatable {
        let fraction: CGFloat
        let backdropAlpha: CGFloat
        let contentScale: CGFloat
        let chromeAlpha: CGFloat
    }

    /// Swipe-down-to-dismiss feedback (same curve as Piks).
    static func dismissMetrics(offsetY: CGFloat) -> DismissMetrics {
        let f = min(1, max(0, offsetY / 448))
        return DismissMetrics(
            fraction: f,
            backdropAlpha: max(0.22, 1 - f * 0.78),
            contentScale: max(0.86, 1 - f * 0.14),
            chromeAlpha: max(0, 1 - f * 2.5)
        )
    }

    static func shouldDismiss(offsetY: CGFloat, velocityY: CGFloat) -> Bool {
        offsetY > dismissDistance || (offsetY > 24 && velocityY > dismissVelocity)
    }
}

// MARK: - Viewer

struct NFViewerRequest: Identifiable {
    let id = UUID()
    let photos: [NFViewerPhoto]
    let index: Int
}

/// Full-screen photo viewer (port of the Piks lightbox): pager, pinch / double-tap zoom,
/// swipe-down dismiss and a film strip.
struct NFPhotoViewer: View {
    let photos: [NFViewerPhoto]
    let accent: Color
    let onClose: () -> Void

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var index: Int
    @State private var chromeVisible = true
    @State private var dragOffset: CGFloat = 0
    @State private var zoomed = false
    @State private var appeared = false
    @State private var closing = false

    init(photos: [NFViewerPhoto], initialIndex: Int, accent: Color, onClose: @escaping () -> Void) {
        self.photos = photos
        self.accent = accent
        self.onClose = onClose
        _index = State(initialValue: min(max(0, initialIndex), max(0, photos.count - 1)))
    }

    private var safeIndex: Int { min(max(0, index), max(0, photos.count - 1)) }

    private var currentCaption: String? {
        guard photos.indices.contains(safeIndex) else { return nil }
        let caption = photos[safeIndex].caption
        return caption.isEmpty ? nil : caption
    }

    private var contentAnimation: Animation {
        if reduceMotion { return NFMotion.quick }
        return appeared ? .spring(response: 0.32, dampingFraction: 0.86) : .easeIn(duration: 0.18)
    }

    private var backdropAnimation: Animation {
        if reduceMotion { return NFMotion.quick }
        return appeared ? .easeOut(duration: 0.2) : .easeIn(duration: 0.18)
    }

    private var chromeAnimation: Animation {
        if reduceMotion { return NFMotion.quick }
        return appeared ? .easeOut(duration: 0.22).delay(0.06) : .easeIn(duration: 0.12)
    }

    var body: some View {
        let metrics = NFZoomMath.dismissMetrics(offsetY: dragOffset)
        let openScale: CGFloat = (appeared || reduceMotion) ? 1 : 0.92

        ZStack {
            Color.black
                .opacity(appeared ? Double(metrics.backdropAlpha) : 0)
                .animation(backdropAnimation, value: appeared)
                .ignoresSafeArea()

            pager
                .scaleEffect(openScale * metrics.contentScale)
                .offset(y: dragOffset)
                .opacity(appeared ? 1 : 0)
                .animation(contentAnimation, value: appeared)

            chrome
                .opacity(appeared ? Double(metrics.chromeAlpha) : 0)
                .animation(chromeAnimation, value: appeared)
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("photoViewer")
        .preferredColorScheme(.dark)
        .statusBarHidden(!chromeVisible)
        .presentationBackground(.clear)
        .onAppear {
            prefetchNeighbours(of: safeIndex)
            Task { @MainActor in
                try? await Task.sleep(nanoseconds: 16_000_000)
                appeared = true
            }
        }
    }

    // MARK: Pager

    private var pager: some View {
        TabView(selection: $index) {
            ForEach(photos.indices, id: \.self) { idx in
                NFPhotoPage(
                    photo: photos[idx],
                    isCurrent: idx == safeIndex,
                    zoomed: $zoomed,
                    onSingleTap: toggleChrome
                )
                .ignoresSafeArea()
                .tag(idx)
                .accessibilityIdentifier("viewerPage-\(idx)")
            }
        }
        .tabViewStyle(.page(indexDisplayMode: .never))
        .scrollDisabled(zoomed)
        .ignoresSafeArea()
        .simultaneousGesture(dismissDrag, including: zoomed ? .subviews : .all)
        .onChange(of: index) { _, newIndex in
            zoomed = false
            dragOffset = 0
            NoteFlowHaptics.tick()
            prefetchNeighbours(of: newIndex)
        }
        .onChange(of: zoomed) { _, isZoomed in
            if isZoomed && dragOffset != 0 { dragOffset = 0 }
        }
    }

    private var dismissDrag: some Gesture {
        DragGesture(minimumDistance: 24)
            .onChanged { value in
                guard !zoomed, !closing else { return }
                let dy = value.translation.height
                if dy > 0 && abs(dy) > abs(value.translation.width) * 1.4 {
                    dragOffset = dy
                }
            }
            .onEnded { value in
                guard !closing else { return }
                guard !zoomed else {
                    dragOffset = 0
                    return
                }
                if NFZoomMath.shouldDismiss(offsetY: dragOffset, velocityY: value.velocity.height) {
                    close()
                } else if dragOffset != 0 {
                    withAnimation(reduceMotion ? NFMotion.quick : .spring(response: 0.28, dampingFraction: 0.85)) {
                        dragOffset = 0
                    }
                }
            }
    }

    private func prefetchNeighbours(of idx: Int) {
        let urls = NFPhotoViewerModel.neighbours(of: idx, count: photos.count).map { photos[$0].url }
        NFImagePipeline.shared.prefetch(urls, maxPixel: NFImageSize.viewer)
    }

    private func toggleChrome() {
        withAnimation(.easeInOut(duration: reduceMotion ? 0.15 : 0.18)) { chromeVisible.toggle() }
    }

    private func close() {
        guard !closing else { return }
        closing = true
        NoteFlowHaptics.tap()
        appeared = false
        if dragOffset > 0 && !reduceMotion {
            withAnimation(.easeIn(duration: 0.18)) { dragOffset += 80 }
        }
        Task { @MainActor in
            try? await Task.sleep(nanoseconds: 180_000_000)
            onClose()
        }
    }

    // MARK: Chrome

    private var chrome: some View {
        VStack(spacing: 0) {
            topBar
                .offset(y: (appeared || reduceMotion) ? 0 : -12)
            Spacer(minLength: 0)
            VStack(spacing: 10) {
                if let caption = currentCaption {
                    captionView(caption)
                        .id(safeIndex)
                        .transition(.opacity)
                }
                if photos.count > 1 {
                    filmStrip
                }
            }
            .padding(.bottom, 12)
            .offset(y: (appeared || reduceMotion) ? 0 : 12)
            .animation(NFMotion.quick, value: safeIndex)
        }
        .opacity(chromeVisible ? 1 : 0)
        .allowsHitTesting(chromeVisible && dragOffset == 0 && !closing)
    }

    private var topBar: some View {
        HStack(spacing: 8) {
            Button(action: close) {
                Image(systemName: "xmark")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(Color.white)
                    .frame(width: 40, height: 40)
                    .modifier(NFViewerGlass(shape: Circle()))
                    .contentShape(Circle())
            }
            .buttonStyle(NFPressStyle(scale: 0.92))
            .keyboardShortcut(.cancelAction)
            .accessibilityLabel("Close")
            .accessibilityIdentifier("viewerClose")

            Spacer(minLength: 8)

            if let counter = NFPhotoViewerModel.counterText(index: safeIndex, count: photos.count) {
                Text(counter)
                    .font(.noteflow(13, weight: .semibold))
                    .monospacedDigit()
                    .foregroundStyle(Color.white)
                    .contentTransition(.numericText())
                    .padding(.horizontal, 12)
                    .frame(height: 30)
                    .modifier(NFViewerGlass(shape: Capsule()))
                    .animation(reduceMotion ? nil : NFMotion.snappy, value: safeIndex)
                    .accessibilityLabel("Photo \(safeIndex + 1) of \(photos.count)")
                    .accessibilityIdentifier("viewerCounter")
            }
        }
        .padding(.horizontal, 12)
        .padding(.top, 6)
    }

    private func captionView(_ caption: String) -> some View {
        Text(caption)
            .font(.noteflow(14))
            .foregroundStyle(Color.white.opacity(0.9))
            .lineLimit(3)
            .multilineTextAlignment(.center)
            .padding(.horizontal, 14)
            .padding(.vertical, 8)
            .modifier(NFViewerGlass(shape: RoundedRectangle(cornerRadius: 12, style: .continuous), glass: false))
            .padding(.horizontal, 16)
            .accessibilityIdentifier("viewerCaption")
    }

    private var filmStrip: some View {
        let container = RoundedRectangle(cornerRadius: 14, style: .continuous)
        return ScrollViewReader { proxy in
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(spacing: 5) {
                    ForEach(photos.indices, id: \.self) { idx in
                        filmTile(idx)
                            .id(idx)
                    }
                }
                .padding(.horizontal, 8)
                .frame(height: 54)
            }
            .frame(height: 54)
            .background(container.fill(Color(hex: "#14161B").opacity(0.78)))
            .clipShape(container)
            .overlay(container.stroke(Color.white.opacity(0.14), lineWidth: 1))
            .padding(.horizontal, 12)
            .onAppear {
                proxy.scrollTo(safeIndex, anchor: .center)
            }
            .onChange(of: safeIndex) { _, idx in
                withAnimation(reduceMotion ? nil : NFMotion.snappy) {
                    proxy.scrollTo(idx, anchor: .center)
                }
            }
        }
        .accessibilityIdentifier("viewerFilmstrip")
    }

    private func filmTile(_ idx: Int) -> some View {
        let active = idx == safeIndex
        let shape = RoundedRectangle(cornerRadius: 7, style: .continuous)
        return Button {
            guard idx != safeIndex else { return }
            withAnimation(reduceMotion ? nil : .spring(response: 0.28, dampingFraction: 0.82)) { index = idx }
        } label: {
            NFRemoteImage(url: photos[idx].url, maxPixel: NFImageSize.thumb) { phase in
                ZStack {
                    Color(hex: "#2C313A")
                    if let image = phase.image {
                        Image(uiImage: image)
                            .resizable()
                            .scaledToFill()
                            .transition(.opacity)
                    }
                }
            }
            .frame(width: active ? 50 : 38, height: active ? 44 : 40)
            .clipShape(shape)
            .overlay(shape.stroke(active ? accent : Color.white.opacity(0.18), lineWidth: active ? 2 : 1))
            .animation(reduceMotion ? nil : .spring(response: 0.26, dampingFraction: 0.78), value: active)
            .opacity(active ? 1 : 0.58)
            .animation(.easeOut(duration: 0.16), value: active)
        }
        .buttonStyle(NFPressStyle(scale: 0.94))
        .accessibilityLabel("Photo \(idx + 1) of \(photos.count)")
        .accessibilityIdentifier("viewerThumb-\(idx)")
        .accessibilityAddTraits(active ? .isSelected : [])
    }
}

/// Frosted dark control background; Liquid Glass on iOS 26+.
private struct NFViewerGlass<S: Shape>: ViewModifier {
    let shape: S
    var glass: Bool = true

    func body(content: Content) -> some View {
        if glass {
            if #available(iOS 26.0, *) {
                content.glassEffect(.regular.interactive(), in: shape)
            } else {
                frosted(content)
            }
        } else {
            frosted(content)
        }
    }

    private func frosted(_ content: Content) -> some View {
        content
            .background {
                ZStack {
                    shape.fill(.ultraThinMaterial)
                    shape.fill(Color.black.opacity(0.35))
                }
            }
            .overlay(shape.stroke(Color.white.opacity(0.14), lineWidth: 1))
    }
}

// MARK: - Zoomable page

private struct NFPhotoPage: View {
    let photo: NFViewerPhoto
    let isCurrent: Bool
    @Binding var zoomed: Bool
    let onSingleTap: () -> Void

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var phase: NFImagePhase
    @State private var showingPreview: Bool
    @State private var scale: CGFloat = 1
    @State private var baseScale: CGFloat = 1
    @State private var offset: CGSize = .zero
    @State private var baseOffset: CGSize = .zero

    init(photo: NFViewerPhoto, isCurrent: Bool, zoomed: Binding<Bool>, onSingleTap: @escaping () -> Void) {
        self.photo = photo
        self.isCurrent = isCurrent
        self._zoomed = zoomed
        self.onSingleTap = onSingleTap
        let pipeline = NFImagePipeline.shared
        if let full = pipeline.cached(photo.url, maxPixel: NFImageSize.viewer) {
            _phase = State(initialValue: .success(full))
            _showingPreview = State(initialValue: false)
        } else if let preview = pipeline.cached(photo.url, maxPixel: NFImageSize.inline) {
            // Show the editor-sized copy right away and swap in the full one when it lands.
            _phase = State(initialValue: .success(preview))
            _showingPreview = State(initialValue: true)
        } else {
            _phase = State(initialValue: .loading)
            _showingPreview = State(initialValue: false)
        }
    }

    private var isZoomedLocally: Bool { scale > NFZoomMath.zoomedThreshold }

    var body: some View {
        GeometryReader { geo in
            let container = geo.size
            let fitted = NFZoomMath.fittedSize(image: phase.image?.size ?? .zero, in: container)
            ZStack {
                pageContent(container: container)
                    .scaleEffect(scale)
                    .offset(offset)
            }
            .frame(width: container.width, height: container.height)
            .contentShape(Rectangle())
            .gesture(panGesture(container: container, fitted: fitted), including: isZoomedLocally ? .all : .subviews)
            .simultaneousGesture(magnifyGesture(container: container, fitted: fitted))
            .onTapGesture(count: 2) { location in
                toggleZoom(at: location, container: container, fitted: fitted)
            }
            .onTapGesture(count: 1) {
                onSingleTap()
            }
        }
        .clipped()
        .task(id: photo.url) { await load() }
        .onChange(of: isCurrent) { _, current in
            if !current && (scale != 1 || offset != .zero) { resetZoom() }
        }
    }

    @ViewBuilder
    private func pageContent(container: CGSize) -> some View {
        switch phase {
        case .loading:
            let placeholder = NFZoomMath.fittedSize(image: CGSize(width: 4, height: 3), in: container)
            ZStack {
                Color(hex: "#1E2228")
                ProgressView()
                    .tint(Color.white.opacity(0.7))
            }
            .frame(width: placeholder.width, height: placeholder.height)
            .frame(width: container.width, height: container.height)
            .transition(.opacity)
        case .success(let image):
            Image(uiImage: image)
                .resizable()
                .scaledToFit()
                .frame(width: container.width, height: container.height)
                .transition(.opacity)
                .accessibilityLabel(photo.caption.isEmpty ? "Photo" : photo.caption)
        case .failure:
            VStack(spacing: 10) {
                Image(systemName: "photo.badge.exclamationmark")
                    .font(.system(size: 34, weight: .regular))
                Text("Couldn't load photo")
                    .font(.noteflow(14, weight: .medium))
            }
            .foregroundStyle(Color.white.opacity(0.7))
            .frame(width: container.width, height: container.height)
            .transition(.opacity)
        }
    }

    private func load() async {
        if case .success = phase, !showingPreview { return }
        do {
            let image = try await NFImagePipeline.shared.image(for: photo.url, maxPixel: NFImageSize.viewer)
            guard !Task.isCancelled else { return }
            if showingPreview {
                phase = .success(image)
                showingPreview = false
            } else {
                withAnimation(.easeOut(duration: reduceMotion ? 0.15 : 0.18)) { phase = .success(image) }
            }
        } catch {
            guard !Task.isCancelled, !showingPreview else { return }
            withAnimation(.easeOut(duration: 0.15)) { phase = .failure }
        }
    }

    private func publishZoom(_ value: Bool) {
        if isCurrent && zoomed != value { zoomed = value }
    }

    private func resetZoom() {
        scale = 1
        baseScale = 1
        offset = .zero
        baseOffset = .zero
        publishZoom(false)
    }

    private func panGesture(container: CGSize, fitted: CGSize) -> some Gesture {
        DragGesture(minimumDistance: 5)
            .onChanged { value in
                guard isZoomedLocally else { return }
                let proposed = CGSize(
                    width: baseOffset.width + value.translation.width,
                    height: baseOffset.height + value.translation.height
                )
                offset = NFZoomMath.clampOffset(proposed, scale: scale, container: container, content: fitted)
            }
            .onEnded { _ in
                baseOffset = offset
            }
    }

    private func magnifyGesture(container: CGSize, fitted: CGSize) -> some Gesture {
        MagnifyGesture()
            .onChanged { value in
                let next = NFZoomMath.clampScale(baseScale * value.magnification)
                let anchor = CGPoint(
                    x: (value.startAnchor.x - 0.5) * container.width,
                    y: (value.startAnchor.y - 0.5) * container.height
                )
                let proposed = NFZoomMath.anchoredOffset(anchor: anchor, base: baseOffset, from: baseScale, to: next)
                scale = next
                offset = NFZoomMath.clampOffset(proposed, scale: next, container: container, content: fitted)
                publishZoom(next > NFZoomMath.zoomedThreshold)
            }
            .onEnded { _ in
                if scale <= NFZoomMath.zoomedThreshold {
                    withAnimation(reduceMotion ? nil : NFMotion.snappy) { resetZoom() }
                } else {
                    baseScale = scale
                    offset = NFZoomMath.clampOffset(offset, scale: scale, container: container, content: fitted)
                    baseOffset = offset
                    publishZoom(true)
                }
            }
    }

    private func toggleZoom(at location: CGPoint, container: CGSize, fitted: CGSize) {
        guard phase.image != nil else { return }
        withAnimation(reduceMotion ? nil : .easeInOut(duration: 0.25)) {
            if isZoomedLocally {
                resetZoom()
            } else {
                scale = NFZoomMath.doubleTapScale
                baseScale = NFZoomMath.doubleTapScale
                offset = NFZoomMath.doubleTapOffset(tap: location, container: container, content: fitted)
                baseOffset = offset
                publishZoom(true)
            }
        }
    }
}
