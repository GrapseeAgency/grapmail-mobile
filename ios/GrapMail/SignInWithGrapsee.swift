import Foundation
import UIKit

struct NativeSignInScope {
    let name: String
    let description: String
    let sensitivity: String
}

struct NativeSignInRequest {
    let sessionId: String
    let clientName: String
    let clientVerified: Bool
    let logoUri: String?
    let policyUri: String?
    let tosUri: String?
    let scopes: [NativeSignInScope]
    let redirectUri: String
    let redirectHost: String
}

enum SignInWithGrapsee {
    private static let tokenKeys = ["access_token", "refresh_token", "id_token", "token"]

    private static func safeHttps(_ raw: String?) -> String? {
        guard let raw = raw?.trimmingCharacters(in: .whitespacesAndNewlines),
              let url = URL(string: raw),
              url.scheme?.lowercased() == "https" else { return nil }
        return raw
    }

    private static func hostOrScheme(_ redirectUri: String) -> String {
        guard let url = URL(string: redirectUri) else { return "" }
        if let host = url.host, !host.isEmpty { return host }
        return url.scheme ?? ""
    }

    private static func fallbackDescription(_ name: String) -> String {
        switch name {
        case "openid": return "Confirm which Grapsee account you are using."
        case "profile": return "Your name and profile picture."
        case "email": return "Your email address and whether it is verified."
        case "offline_access": return "Stay connected after you close the app."
        case "mail.readonly": return "Read your GrapMail messages."
        case "mail.modify": return "Read and organize your GrapMail messages."
        case "mail.send": return "Send mail from your GrapMail address."
        case "grapmail": return "Your GrapMail address."
        case "premium": return "Your plan and account type."
        default: return name
        }
    }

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
        let details = body["scope_details"] as? [[String: Any]] ?? []
        let parsedScopes: [NativeSignInScope]
        if !details.isEmpty {
            parsedScopes = details.compactMap { item in
                guard let name = item["name"] as? String, !name.isEmpty else { return nil }
                let desc = (item["description"] as? String).flatMap { $0.isEmpty ? nil : $0 } ?? fallbackDescription(name)
                let sensitivity = (item["sensitivity"] as? String) ?? "basic"
                return NativeSignInScope(name: name, description: desc, sensitivity: sensitivity)
            }
        } else {
            let names = (body["scopes"] as? [Any])?.compactMap { $0 as? String } ?? []
            parsedScopes = names.map { NativeSignInScope(name: $0, description: fallbackDescription($0), sensitivity: "basic") }
        }
        let redirectUri = body["redirect_uri"] as? String ?? ""
        return NativeSignInRequest(
            sessionId: sessionId,
            clientName: (client?["name"] as? String).flatMap { $0.isEmpty ? nil : $0 } ?? "An app",
            clientVerified: client?["verified"] as? Bool == true,
            logoUri: safeHttps(client?["logo_uri"] as? String),
            policyUri: safeHttps(client?["policy_uri"] as? String),
            tosUri: safeHttps(client?["tos_uri"] as? String),
            scopes: parsedScopes,
            redirectUri: redirectUri,
            redirectHost: hostOrScheme(redirectUri)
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
