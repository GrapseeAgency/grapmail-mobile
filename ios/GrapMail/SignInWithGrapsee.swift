import Foundation
import UIKit

struct NativeSignInRequest {
    let sessionId: String
    let clientName: String
    let scopes: [String]
    let redirectUri: String
}

enum SignInWithGrapsee {
    private static let tokenKeys = ["access_token", "refresh_token", "id_token", "token"]

    static func load(_ sessionId: String) async throws -> NativeSignInRequest {
        let url = URL(string: ApiClient.base + "/oauth/native/sessions/\(sessionId)")!
        let (data, response) = try await PinnedSession.shared.data(from: url)
        let http = response as? HTTPURLResponse
        let body = (try? JSONSerialization.jsonObject(with: data) as? [String: Any]) ?? [:]
        guard http?.statusCode == 200 else {
            throw NSError(domain: "SignInWithGrapsee", code: http?.statusCode ?? 0, userInfo: [
                NSLocalizedDescriptionKey: (body["error_description"] as? String) ?? "This sign-in session is not available.",
            ])
        }
        let client = body["client"] as? [String: Any]
        return NativeSignInRequest(
            sessionId: sessionId,
            clientName: (client?["name"] as? String).flatMap { $0.isEmpty ? nil : $0 } ?? "An app",
            scopes: (body["scopes"] as? [Any])?.compactMap { $0 as? String } ?? [],
            redirectUri: body["redirect_uri"] as? String ?? ""
        )
    }

    static func approve(sessionId: String, token: String, consent: Bool) async throws -> String {
        var request = URLRequest(url: URL(string: ApiClient.base + "/oauth/native/sessions/\(sessionId)/approve")!)
        request.httpMethod = "POST"
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        request.httpBody = try JSONSerialization.data(withJSONObject: ["consent": consent])
        let (data, response) = try await PinnedSession.shared.data(for: request)
        let http = response as? HTTPURLResponse
        let body = (try? JSONSerialization.jsonObject(with: data) as? [String: Any]) ?? [:]
        if http?.statusCode == 200, body["consent_required"] as? Bool == true { return "consent_required" }
        guard http?.statusCode == 200, let redirect = body["redirect"] as? String, let safe = safeReturn(redirect) else {
            throw NSError(domain: "SignInWithGrapsee", code: http?.statusCode ?? 0, userInfo: [
                NSLocalizedDescriptionKey: (body["error_description"] as? String) ?? "The account could not be authorized.",
            ])
        }
        return safe
    }

    static func deny(sessionId: String) async throws -> String {
        var request = URLRequest(url: URL(string: ApiClient.base + "/oauth/native/sessions/\(sessionId)/deny")!)
        request.httpMethod = "POST"
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.httpBody = Data("{}".utf8)
        let (data, response) = try await PinnedSession.shared.data(for: request)
        let http = response as? HTTPURLResponse
        let body = (try? JSONSerialization.jsonObject(with: data) as? [String: Any]) ?? [:]
        guard http?.statusCode == 200, let redirect = body["redirect"] as? String, let safe = safeReturn(redirect) else {
            throw NSError(domain: "SignInWithGrapsee", code: http?.statusCode ?? 0, userInfo: [
                NSLocalizedDescriptionKey: (body["error_description"] as? String) ?? "The request could not be declined.",
            ])
        }
        return safe
    }

    /// The client redirect may carry a one-time `code` or an OAuth `error`.
    /// Tokens never travel on this URL.
    static func safeReturn(_ redirect: String?) -> String? {
        guard let redirect, let url = URL(string: redirect),
              let items = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems
        else { return nil }
        if items.contains(where: { tokenKeys.contains($0.name) }) { return nil }
        if let fragment = url.fragment, tokenKeys.contains(where: { fragment.contains($0) }) { return nil }
        let code = items.first(where: { $0.name == "code" })?.value ?? ""
        let error = items.first(where: { $0.name == "error" })?.value ?? ""
        if code.isEmpty && error.isEmpty { return nil }
        return redirect
    }

    @MainActor
    static func openRedirect(_ redirect: String) {
        guard let safe = safeReturn(redirect), let url = URL(string: safe) else { return }
        UIApplication.shared.open(url)
    }
}
