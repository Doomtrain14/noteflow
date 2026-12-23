import Foundation

struct APIError: LocalizedError {
    let statusCode: Int
    let message: String
    var errorDescription: String? { message }
}

/// Server-assigned timestamps returned by a create/update request.
struct RecordStamp: Equatable {
    let id: String
    let created: String
    let updated: String
}

/// Classifies transport errors so only genuine connectivity problems flip the app offline.
enum NetworkFailure {
    static func isCancellation(_ error: Error) -> Bool {
        if error is CancellationError { return true }
        if let urlError = error as? URLError, urlError.code == .cancelled { return true }
        let ns = error as NSError
        return ns.domain == NSURLErrorDomain && ns.code == NSURLErrorCancelled
    }

    static func isConnectivity(_ error: Error) -> Bool {
        if let urlError = error as? URLError {
            switch urlError.code {
            case .notConnectedToInternet, .networkConnectionLost, .cannotFindHost, .cannotConnectToHost,
                 .timedOut, .dnsLookupFailed, .internationalRoamingOff, .dataNotAllowed, .callIsActive,
                 .cannotLoadFromNetwork:
                return true
            default:
                return false
            }
        }
        let ns = error as NSError
        guard ns.domain == NSURLErrorDomain else { return false }
        let codes: [Int] = [
            NSURLErrorNotConnectedToInternet, NSURLErrorNetworkConnectionLost, NSURLErrorCannotFindHost,
            NSURLErrorCannotConnectToHost, NSURLErrorTimedOut, NSURLErrorDNSLookupFailed,
            NSURLErrorInternationalRoamingOff, NSURLErrorDataNotAllowed, NSURLErrorCallIsActive,
        ]
        return codes.contains(ns.code)
    }
}

final class PocketBaseClient {
    private let lock = NSLock()
    private var baseURLValue: String
    private var tokenValue: String?
    private let session: URLSession

    init(baseURL: String, token: String?) {
        self.baseURLValue = baseURL
        self.tokenValue = token
        let cfg = URLSessionConfiguration.default
        cfg.timeoutIntervalForRequest = 18
        cfg.timeoutIntervalForResource = 35
        cfg.waitsForConnectivity = false
        self.session = URLSession(configuration: cfg)
    }

    func setBaseURL(_ url: String) {
        lock.lock()
        baseURLValue = url
        lock.unlock()
    }

    func setToken(_ token: String?) {
        lock.lock()
        tokenValue = token
        lock.unlock()
    }

    private var token: String? {
        lock.lock()
        defer { lock.unlock() }
        return tokenValue
    }

    private var base: String {
        lock.lock()
        let value = baseURLValue
        lock.unlock()
        return value.trimmingCharacters(in: CharacterSet(charactersIn: "/"))
    }

    func resolveFileURL(_ raw: String?) -> URL? {
        guard let raw, !raw.isEmpty else { return nil }
        if raw.lowercased().hasPrefix("http://") || raw.lowercased().hasPrefix("https://") {
            return URL(string: raw)
        }
        let path = raw.hasPrefix("/") ? raw : "/\(raw)"
        return URL(string: "\(base)\(path)")
    }

    private func makeRequest(path: String, method: String = "GET", body: Data? = nil, contentType: String = "application/json") throws -> URLRequest {
        guard let url = URL(string: "\(base)\(path)") else {
            throw APIError(statusCode: 0, message: "Invalid server URL.")
        }
        var req = URLRequest(url: url)
        req.httpMethod = method
        if let token, !token.isEmpty {
            req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        if let body {
            req.httpBody = body
            req.setValue(contentType, forHTTPHeaderField: "Content-Type")
        }
        return req
    }

    private func perform(_ req: URLRequest) async throws -> Data {
        let (data, response) = try await session.data(for: req)
        guard let http = response as? HTTPURLResponse else {
            throw APIError(statusCode: 0, message: "Invalid server response.")
        }
        guard (200..<300).contains(http.statusCode) else {
            if let dict = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
               let msg = dict["message"] as? String, !msg.isEmpty {
                throw APIError(statusCode: http.statusCode, message: msg)
            }
            throw APIError(statusCode: http.statusCode, message: "Request failed (HTTP \(http.statusCode))")
        }
        return data
    }

    func healthCheck(serverURL: String? = nil) async -> Bool {
        let root = (serverURL ?? base).trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        guard let url = URL(string: "\(root)/api/health") else { return false }
        var req = URLRequest(url: url)
        req.timeoutInterval = 8
        do {
            let (_, resp) = try await session.data(for: req)
            return (resp as? HTTPURLResponse).map { (200..<300).contains($0.statusCode) } ?? false
        } catch {
            return false
        }
    }

    func login(identifier: String, password: String) async throws -> (token: String, user: NoteUser) {
        let clean = identifier.trimmingCharacters(in: .whitespacesAndNewlines)
        do {
            return try await authWithPassword(identity: clean, password: password)
        } catch {
            if clean.contains("@") { throw error }
        }

        let escaped = clean.replacingOccurrences(of: "'", with: "\\'")
        let encoded = "username='\(escaped)'".addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? ""
        let listReq = try makeRequest(path: "/api/collections/users/records?perPage=1&filter=\(encoded)")
        let listData = try await perform(listReq)
        guard let json = try JSONSerialization.jsonObject(with: listData) as? [String: Any],
              let items = json["items"] as? [[String: Any]],
              let first = items.first,
              let email = first["email"] as? String, !email.isEmpty else {
            throw APIError(statusCode: 404, message: "No account found with that username.")
        }
        return try await authWithPassword(identity: email, password: password)
    }

    private func authWithPassword(identity: String, password: String) async throws -> (token: String, user: NoteUser) {
        let body = try JSONSerialization.data(withJSONObject: ["identity": identity, "password": password])
        let req = try makeRequest(path: "/api/collections/users/auth-with-password", method: "POST", body: body)
        let data = try await perform(req)
        guard let obj = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              let token = obj["token"] as? String,
              let rec = obj["record"] as? [String: Any] else {
            throw APIError(statusCode: 500, message: "Unexpected auth response.")
        }
        return (token, parseUser(rec))
    }

    func register(username: String, email: String, password: String) async throws -> (token: String, user: NoteUser) {
        let payload: [String: Any] = [
            "username": username.trimmingCharacters(in: .whitespacesAndNewlines),
            "email": email.trimmingCharacters(in: .whitespacesAndNewlines),
            "password": password,
            "passwordConfirm": password,
            "emailVisibility": true,
        ]
        let body = try JSONSerialization.data(withJSONObject: payload)
        let req = try makeRequest(path: "/api/collections/users/records", method: "POST", body: body)
        _ = try await perform(req)
        return try await authWithPassword(identity: email.trimmingCharacters(in: .whitespacesAndNewlines), password: password)
    }

    func authRefresh() async throws -> (token: String, user: NoteUser) {
        let req = try makeRequest(path: "/api/collections/users/auth-refresh", method: "POST", body: Data("{}".utf8))
        let data = try await perform(req)
        guard let obj = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              let token = obj["token"] as? String,
              let rec = obj["record"] as? [String: Any] else {
            throw APIError(statusCode: 500, message: "Invalid refresh response.")
        }
        return (token, parseUser(rec))
    }

    func updateUserFields(userId: String, fields: [String: Any]) async throws -> NoteUser {
        let body = try JSONSerialization.data(withJSONObject: fields)
        let req = try makeRequest(path: "/api/collections/users/records/\(userId)", method: "PATCH", body: body)
        let data = try await perform(req)
        guard let rec = try JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            throw APIError(statusCode: 500, message: "Invalid user response.")
        }
        return parseUser(rec)
    }

    func fetchNotes(userId: String) async throws -> [Note] {
        let filter = "user='\(userId)'".addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? ""
        var results: [Note] = []
        var page = 1
        while true {
            let req = try makeRequest(path: "/api/collections/notes/records?perPage=200&page=\(page)&filter=\(filter)")
            let data = try await perform(req)
            guard let obj = try JSONSerialization.jsonObject(with: data) as? [String: Any],
                  let items = obj["items"] as? [[String: Any]] else { break }
            results.append(contentsOf: items.map(parseNote))
            let totalPages = obj["totalPages"] as? Int ?? 1
            if page >= totalPages || items.isEmpty { break }
            page += 1
        }
        return results
    }

    func fetchNote(id: String) async throws -> Note {
        let req = try makeRequest(path: "/api/collections/notes/records/\(id)")
        let data = try await perform(req)
        guard let rec = try JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            throw APIError(statusCode: 404, message: "Note not found.")
        }
        return parseNote(rec)
    }

    func fetchSections(userId: String) async throws -> [NoteSection] {
        let filter = "user='\(userId)'".addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? ""
        let req = try makeRequest(path: "/api/collections/sections/records?perPage=200&filter=\(filter)")
        let data = try await perform(req)
        guard let obj = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              let items = obj["items"] as? [[String: Any]] else { return [] }
        return items.map(parseSection)
    }

    @discardableResult
    func createRecord(collection: String, payloadJSON: String) async throws -> RecordStamp {
        let req = try makeRequest(path: "/api/collections/\(collection)/records", method: "POST", body: Data(payloadJSON.utf8))
        let data = try await perform(req)
        return Self.parseStamp(data)
    }

    @discardableResult
    func updateRecord(collection: String, recordId: String, payloadJSON: String) async throws -> RecordStamp {
        let req = try makeRequest(path: "/api/collections/\(collection)/records/\(recordId)", method: "PATCH", body: Data(payloadJSON.utf8))
        let data = try await perform(req)
        return Self.parseStamp(data)
    }

    static func parseStamp(_ data: Data) -> RecordStamp {
        let obj = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] ?? [:]
        return RecordStamp(
            id: obj["id"] as? String ?? "",
            created: obj["created"] as? String ?? "",
            updated: obj["updated"] as? String ?? ""
        )
    }

    func deleteRecord(collection: String, recordId: String) async throws {
        let req = try makeRequest(path: "/api/collections/\(collection)/records/\(recordId)", method: "DELETE")
        _ = try await perform(req)
    }

    func uploadPhoto(userId: String, filename: String, mimeType: String, data fileData: Data) async throws -> (url: String, storagePath: String) {
        let boundary = "Boundary-\(UUID().uuidString)"
        var body = Data()
        body.append("--\(boundary)\r\nContent-Disposition: form-data; name=\"user\"\r\n\r\n\(userId)\r\n".utf8Data)
        body.append("--\(boundary)\r\nContent-Disposition: form-data; name=\"image\"; filename=\"\(filename)\"\r\nContent-Type: \(mimeType)\r\n\r\n".utf8Data)
        body.append(fileData)
        body.append("\r\n--\(boundary)--\r\n".utf8Data)

        let req = try makeRequest(
            path: "/api/collections/note_photos/records",
            method: "POST",
            body: body,
            contentType: "multipart/form-data; boundary=\(boundary)"
        )
        let respData = try await perform(req)
        guard let obj = try JSONSerialization.jsonObject(with: respData) as? [String: Any],
              let id = obj["id"] as? String,
              let image = obj["image"] as? String else {
            throw APIError(statusCode: 500, message: "Upload response missing file info.")
        }
        return ("/api/files/note_photos/\(id)/\(image)", id)
    }

    func uploadAttachment(userId: String, filename: String, mimeType: String, data fileData: Data) async throws -> (url: String, storagePath: String, size: Int64) {
        let boundary = "Boundary-\(UUID().uuidString)"
        var body = Data()
        for (k, v) in [("user", userId), ("filename", filename), ("mime_type", mimeType), ("size", "\(fileData.count)")] {
            body.append("--\(boundary)\r\nContent-Disposition: form-data; name=\"\(k)\"\r\n\r\n\(v)\r\n".utf8Data)
        }
        body.append("--\(boundary)\r\nContent-Disposition: form-data; name=\"file\"; filename=\"\(filename)\"\r\nContent-Type: \(mimeType)\r\n\r\n".utf8Data)
        body.append(fileData)
        body.append("\r\n--\(boundary)--\r\n".utf8Data)

        let req = try makeRequest(
            path: "/api/collections/note_attachments/records",
            method: "POST",
            body: body,
            contentType: "multipart/form-data; boundary=\(boundary)"
        )
        let respData = try await perform(req)
        guard let obj = try JSONSerialization.jsonObject(with: respData) as? [String: Any],
              let id = obj["id"] as? String,
              let file = obj["file"] as? String else {
            throw APIError(statusCode: 500, message: "Attachment upload failed.")
        }
        return ("/api/files/note_attachments/\(id)/\(file)", id, Int64(fileData.count))
    }

    func noteToCreateJSON(_ note: Note) -> String {
        let blocksObj = (try? JSONSerialization.jsonObject(with: JSONEncoder().encode(note.blocks))) ?? []
        var dict: [String: Any] = [
            "id": note.id,
            "user": note.userId,
            "title": note.title,
            "blocks": blocksObj,
            "tags": note.tags,
            "color": note.color,
            "is_pinned": note.isPinned,
            "locked": note.isLocked,
            "section": (note.sectionId as Any?) ?? NSNull(),
        ]
        if let deletedAt = note.deletedAt, !deletedAt.isEmpty {
            dict["deleted_at"] = deletedAt
        }
        let data = (try? JSONSerialization.data(withJSONObject: dict)) ?? Data("{}".utf8)
        return String(decoding: data, as: UTF8.self)
    }

    func noteToUpdateJSON(_ note: Note) -> String {
        let blocksObj = (try? JSONSerialization.jsonObject(with: JSONEncoder().encode(note.blocks))) ?? []
        let dict: [String: Any] = [
            "title": note.title,
            "blocks": blocksObj,
            "tags": note.tags,
            "color": note.color,
            "is_pinned": note.isPinned,
            "locked": note.isLocked,
            "section": (note.sectionId as Any?) ?? NSNull(),
            "deleted_at": (note.deletedAt as Any?) ?? NSNull(),
            "share_token": (note.shareToken as Any?) ?? NSNull(),
            "share_can_edit": note.shareCanEdit,
        ]
        let data = (try? JSONSerialization.data(withJSONObject: dict)) ?? Data("{}".utf8)
        return String(decoding: data, as: UTF8.self)
    }

    private func parseUser(_ obj: [String: Any]) -> NoteUser {
        let id = obj["id"] as? String ?? ""
        let email = obj["email"] as? String ?? ""
        let rawUsername = obj["username"] as? String ?? ""
        let username = rawUsername.isEmpty ? (email.split(separator: "@").first.map(String.init) ?? id) : rawUsername
        let avatarFile = obj["avatar"] as? String
        let avatar = (avatarFile?.isEmpty == false) ? "/api/files/_pb_users_auth_/\(id)/\(avatarFile!)" : nil
        let pin = (obj["notes_pin"] as? String).flatMap { $0.isEmpty ? nil : $0 }
        let autoRelock = obj["auto_relock"] as? Bool ?? false
        let ic = (obj["image_compression"] as? String).flatMap { $0.isEmpty ? nil : $0 } ?? "80"
        return NoteUser(id: id, email: email, username: username, avatar: avatar, notesPin: pin, autoRelock: autoRelock, imageCompression: ic)
    }

    private func parseSection(_ obj: [String: Any]) -> NoteSection {
        NoteSection(
            id: obj["id"] as? String ?? "",
            name: obj["name"] as? String ?? "",
            userId: obj["user"] as? String ?? "",
            createdAt: obj["created"] as? String ?? ""
        )
    }

    func parseNote(_ obj: [String: Any]) -> Note {
        var blocks: [NoteBlock] = []
        if let rawBlocks = obj["blocks"] {
            if let str = rawBlocks as? String, let data = str.data(using: .utf8) {
                blocks = (try? JSONDecoder().decode([NoteBlock].self, from: data)) ?? []
            } else if let data = try? JSONSerialization.data(withJSONObject: rawBlocks) {
                blocks = (try? JSONDecoder().decode([NoteBlock].self, from: data)) ?? []
            }
        }
        var tags: [String] = []
        if let arr = obj["tags"] as? [String] {
            tags = arr
        } else if let str = obj["tags"] as? String, let data = str.data(using: .utf8),
                  let parsed = try? JSONDecoder().decode([String].self, from: data) {
            tags = parsed
        }
        let rawSection = obj["section"] as? String
        let rawDeleted = obj["deleted_at"] as? String
        let rawShare = obj["share_token"] as? String
        let color = (obj["color"] as? String).flatMap { $0.isEmpty ? nil : $0 } ?? "default"

        let updated = obj["updated"] as? String ?? ""
        var note = Note(
            id: obj["id"] as? String ?? "",
            userId: obj["user"] as? String ?? "",
            title: obj["title"] as? String ?? "",
            blocks: blocks,
            tags: tags,
            color: color,
            isPinned: obj["is_pinned"] as? Bool ?? false,
            isLocked: obj["locked"] as? Bool ?? false,
            sectionId: rawSection?.isEmpty == false ? rawSection : nil,
            shareToken: rawShare?.isEmpty == false ? rawShare : nil,
            shareCanEdit: obj["share_can_edit"] as? Bool ?? false,
            deletedAt: rawDeleted?.isEmpty == false ? rawDeleted : nil,
            createdAt: obj["created"] as? String ?? "",
            updatedAt: updated
        )
        note.syncedAt = updated.isEmpty ? nil : updated
        return note
    }
}

private extension String {
    var utf8Data: Data { Data(utf8) }
}
