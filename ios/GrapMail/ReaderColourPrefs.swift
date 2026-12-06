import Foundation

/// Removes colour overrides saved by older versions when the account signs out.
enum ReaderColourPrefs {
    static func clear(account: String?) {
        guard let id = account?.lowercased(), !id.isEmpty else { return }
        UserDefaults.standard.removeObject(forKey: "gm.reader.originalColours.v1." + id)
    }
}
