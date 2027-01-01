import Foundation

struct NativeOAuthClientInfo: Decodable {
    let name: String
    let clientId: String
    let logoUri: String?
    let clientUri: String?
    let policyUri: String?
    let tosUri: String?
    let verified: Bool

    enum CodingKeys: String, CodingKey {
        case name
        case clientId = "client_id"
        case logoUri = "logo_uri"
        case clientUri = "client_uri"
        case policyUri = "policy_uri"
        case tosUri = "tos_uri"
        case verified
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        name = c.lenient(.name, "")
        clientId = c.lenient(.clientId, "")
        logoUri = c.lenientOpt(.logoUri)
        clientUri = c.lenientOpt(.clientUri)
        policyUri = c.lenientOpt(.policyUri)
        tosUri = c.lenientOpt(.tosUri)
        verified = c.lenient(.verified, false)
    }
}

struct NativeOAuthScopeDetail: Decodable, Identifiable {
    let name: String
    let description: String
    let sensitivity: String
    var id: String { name }

    enum CodingKeys: String, CodingKey { case name, description, sensitivity }

    init(name: String, description: String, sensitivity: String = "basic") {
        self.name = name
        self.description = description
        self.sensitivity = sensitivity
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        name = c.lenient(.name, "")
        description = c.lenient(.description, "")
        sensitivity = c.lenient(.sensitivity, "basic")
    }
}

struct NativeOAuthSessionDto: Decodable {
    let sessionId: String
    let status: String
    let client: NativeOAuthClientInfo
    let scopes: [String]
    let scopeDetails: [NativeOAuthScopeDetail]
    let redirectUri: String

    enum CodingKeys: String, CodingKey {
        case sessionId = "session_id"
        case status
        case client
        case scopes
        case scopeDetails = "scope_details"
        case redirectUri = "redirect_uri"
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        sessionId = c.lenient(.sessionId, "")
        status = c.lenient(.status, "")
        client = try c.decode(NativeOAuthClientInfo.self, forKey: .client)
        scopes = c.lenient(.scopes, [])
        scopeDetails = c.lenient(.scopeDetails, [])
        redirectUri = c.lenient(.redirectUri, "")
    }
}

struct NativeOAuthApproveDto: Decodable {
    let consentRequired: Bool
    let scopes: [String]
    let scopeDetails: [NativeOAuthScopeDetail]
    let redirect: String?
    let code: String?

    enum CodingKeys: String, CodingKey {
        case consentRequired = "consent_required"
        case scopes
        case scopeDetails = "scope_details"
        case redirect
        case code
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        consentRequired = c.lenient(.consentRequired, false)
        scopes = c.lenient(.scopes, [])
        scopeDetails = c.lenient(.scopeDetails, [])
        redirect = c.lenientOpt(.redirect)
        code = c.lenientOpt(.code)
    }
}

struct NativeOAuthDenyDto: Decodable {
    let redirect: String?
}

private struct NativeOAuthErrorEnvelope: Decodable {
    let error: String?
    let errorDescription: String?
    enum CodingKeys: String, CodingKey {
        case error
        case errorDescription = "error_description"
    }
}

enum NativeOAuthError: LocalizedError {
    case message(String)
    var errorDescription: String? {
        switch self { case let .message(text): return text }
    }
}

/// Client for the native Sign in with Grapsee handoff (`/api/oauth/native/sessions/:id`).
enum NativeOAuthApi {
    private static func url(sessionId: String, suffix: String = "") throws -> URL {
        let encoded = sessionId.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? sessionId
        guard let url = URL(string: "\(ApiClient.base)/oauth/native/sessions/\(encoded)\(suffix)") else {
            throw NativeOAuthError.message("Invalid sign-in session link.")
        }
        return url
    }

    private static func parseError(_ data: Data, fallback: String) -> Error {
        if let env = try? JSONDecoder().decode(NativeOAuthErrorEnvelope.self, from: data),
           let desc = env.errorDescription, !desc.isEmpty {
            return NativeOAuthError.message(desc)
        }
        return NativeOAuthError.message(fallback)
    }

    static func getSession(sessionId: String) async throws -> NativeOAuthSessionDto {
        var req = URLRequest(url: try url(sessionId: sessionId))
        req.httpMethod = "GET"
        req.timeoutInterval = 15
        req.setValue("application/json", forHTTPHeaderField: "Accept")
        let (data, response) = try await URLSession.shared.data(for: req)
        let status = (response as? HTTPURLResponse)?.statusCode ?? 0
        guard (200..<300).contains(status) else {
            throw parseError(data, fallback: "This sign-in session is missing or has expired.")
        }
        return try JSONDecoder().decode(NativeOAuthSessionDto.self, from: data)
    }

    private struct ApproveBody: Encodable {
        let consent: Bool
        let granted_scopes: [String]?
    }

    static func approve(
        sessionId: String,
        bearerToken: String,
        consent: Bool,
        grantedScopes: [String]? = nil
    ) async throws -> NativeOAuthApproveDto {
        var req = URLRequest(url: try url(sessionId: sessionId, suffix: "/approve"))
        req.httpMethod = "POST"
        req.timeoutInterval = 15
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue("application/json", forHTTPHeaderField: "Accept")
        req.setValue("Bearer \(bearerToken)", forHTTPHeaderField: "Authorization")
        req.httpBody = try JSONEncoder().encode(
            ApproveBody(consent: consent, granted_scopes: consent ? grantedScopes : nil)
        )
        let (data, response) = try await URLSession.shared.data(for: req)
        let status = (response as? HTTPURLResponse)?.statusCode ?? 0
        guard (200..<300).contains(status) else {
            throw parseError(data, fallback: "Could not approve sign-in (HTTP \(status)).")
        }
        return try JSONDecoder().decode(NativeOAuthApproveDto.self, from: data)
    }

    static func deny(sessionId: String) async throws -> NativeOAuthDenyDto {
        var req = URLRequest(url: try url(sessionId: sessionId, suffix: "/deny"))
        req.httpMethod = "POST"
        req.timeoutInterval = 15
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue("application/json", forHTTPHeaderField: "Accept")
        req.httpBody = Data("{}".utf8)
        let (data, response) = try await URLSession.shared.data(for: req)
        let status = (response as? HTTPURLResponse)?.statusCode ?? 0
        guard (200..<300).contains(status) else {
            throw parseError(data, fallback: "Could not cancel sign-in (HTTP \(status)).")
        }
        return try JSONDecoder().decode(NativeOAuthDenyDto.self, from: data)
    }
}
