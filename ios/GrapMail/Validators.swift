import Foundation

/// Validation rules mirroring the real backend exactly — the UI enforces what
/// the server enforces, so no round-trip is ever wasted on a predictable 4xx.
enum Validators {
    static func firstName(_ v: String) -> String? {
        v.trimmingCharacters(in: .whitespaces).count < 2 ? String(localized: "Please enter your first name (2+ characters).", comment: "Sign-up validation error for the first name") : nil
    }

    static func lastName(_ v: String) -> String? {
        v.trimmingCharacters(in: .whitespaces).count < 2 ? String(localized: "Please enter your last name (2+ characters).", comment: "Sign-up validation error for the last name") : nil
    }

    /// ISO yyyy-MM-dd when the date is real and the person is 13+.
    static func birthday(year: Int?, month: Int?, day: Int?) -> (iso: String?, error: String?) {
        guard let year, let month, let day else { return (nil, nil) }
        guard year >= 1900, (1...12).contains(month), (1...31).contains(day),
              let date = Calendar.date(year: year, month: month, day: day) else {
            return (nil, String(localized: "Enter a real birthday.", comment: "Sign-up validation error for an impossible birthday"))
        }
        // Calendar.date(from:) rolls Feb 29 → Mar 1 on non-leap years instead
        // of rejecting it: verify the components survive the round-trip.
        // Same UTC calendar as Calendar.date — a local one would shift the
        // day for users west of Greenwich and reject valid birthdays.
        var utcCal = Calendar(identifier: .gregorian)
        utcCal.timeZone = TimeZone(identifier: "UTC")!
        let comps = utcCal.dateComponents([.year, .month, .day], from: date)
        guard comps.year == year, comps.month == month, comps.day == day else {
            return (nil, String(localized: "Enter a real birthday.", comment: "Sign-up validation error for an impossible birthday"))
        }
        let now = Date()
        guard date <= now else { return (nil, String(localized: "Enter a real birthday.", comment: "Sign-up validation error for an impossible birthday")) }
        guard age(from: date, asOf: now) >= 13 else {
            return (nil, String(localized: "You must be at least 13 years old to create a GrapMail account.", comment: "Sign-up validation error for users under 13"))
        }
        return (String(format: "%04d-%02d-%02d", year, month, day), nil)
    }

    static func age(from date: Date, asOf now: Date) -> Int {
        // Both inputs must use the Gregorian UTC day, as the server does for birthdays.
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(identifier: "UTC")!
        var age = cal.component(.year, from: now) - cal.component(.year, from: date)
        let beforeBirthday = (cal.component(.month, from: now), cal.component(.day, from: now)) <
            (cal.component(.month, from: date), cal.component(.day, from: date))
        if beforeBirthday { age -= 1 }
        return age
    }

    static func handleChars(_ s: String) -> String {
        String(s.lowercased().filter { "abcdefghijklmnopqrstuvwxyz0123456789._-".contains($0) })
    }

    static func handleValid(_ h: String) -> Bool {
        h.count >= 3 && h.count <= 30 && !h.isEmpty && h.allSatisfy { "abcdefghijklmnopqrstuvwxyz0123456789._-".contains($0) }
    }

    /// Suggestions derived from the name, in the order people expect.
    static func handleCandidates(first: String, last: String) -> [String] {
        let f = first.lowercased().filter(\.isLetter)
        let l = last.lowercased().filter(\.isLetter)
        var out: [String] = []
        func push(_ v: String) {
            let h = handleChars(v)
            if h.count >= 3 && h.count <= 30 && !out.contains(h) { out.append(h) }
        }
        if !f.isEmpty && !l.isEmpty {
            push("\(f).\(l)"); push("\(f)\(l)"); push("\(f).\(l.first!)"); push("\(f.first!)\(l)")
        }
        push(f); push(l)
        if !f.isEmpty && !l.isEmpty {
            for n in 1...9 where out.count < 10 { push("\(f).\(l)\(n)") }
            for n in 1...9 where out.count < 10 { push("\(f)\(l)\(n)") }
        }
        return out
    }

    // The four rules `passwordProblem` enforces on the server: length, a letter,
    // a number, a symbol. There is deliberately no uppercase/lowercase rule — no
    // route requires mixed case, so the strength meter must not hold a password
    // back for a rule the API would accept. ASCII classes, matching the server
    // exactly rather than Swift's Unicode-aware isLetter/isNumber.
    enum PasswordReq: String, CaseIterable, Identifiable {
        case length = "At least 8 characters"
        case letter = "One letter"
        case digit = "One number"
        case special = "One special character"
        var id: String { rawValue }
    }

    private static func isAsciiLetter(_ c: Character) -> Bool { (c >= "A" && c <= "Z") || (c >= "a" && c <= "z") }
    private static func isAsciiDigit(_ c: Character) -> Bool { c >= "0" && c <= "9" }

    static func passwordMet(_ req: PasswordReq, _ pw: String) -> Bool {
        switch req {
        case .length: return pw.count >= 8
        case .letter: return pw.contains(where: isAsciiLetter)
        case .digit: return pw.contains(where: isAsciiDigit)
        case .special: return pw.contains { !isAsciiLetter($0) && !isAsciiDigit($0) }
        }
    }

    static func passwordStrength(_ pw: String) -> Double {
        let met = PasswordReq.allCases.filter { passwordMet($0, pw) }.count
        return Double(met) / 4.0
    }
}

extension Calendar {
    static func date(year: Int, month: Int, day: Int) -> Date? {
        var comps = DateComponents()
        comps.year = year; comps.month = month; comps.day = day
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(identifier: "UTC")!
        return cal.date(from: comps)
    }
}
