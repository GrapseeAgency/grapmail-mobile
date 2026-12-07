import SwiftUI

/// Uses the GrapMail drawing for shared actions and the platform symbol for
/// controls whose meaning is specific to iOS.
struct GrapInterfaceIcon: View {
    private let name: String
    // The default is required by the attribute form; the init below always
    // assigns _size explicitly, so this value is never read. Every other
    // @ScaledMetric in the app carries one, and without it the declaration is a
    // compile error ("missing argument for parameter 'wrappedValue'").
    @ScaledMetric(relativeTo: .subheadline) private var size: CGFloat = 19
    private let maximumSize: CGFloat

    init(_ name: String, size: CGFloat = 19, maximumSize: CGFloat = 30) {
        self.name = name
        self.maximumSize = maximumSize
        _size = ScaledMetric(wrappedValue: size, relativeTo: .subheadline)
    }

    var body: some View {
        if let glyph = Self.glyphs[name] {
            GrapSymbol(glyph, size: min(size, maximumSize), filled: name == "star.fill")
        } else {
            Image(systemName: name)
        }
    }

    static let glyphs: [String: GrapGlyph] = [
        "archivebox": .archive, "archivebox.fill": .archive, "arrow.backward": .back,
        "arrow.down": .download, "arrow.down.circle": .download, "arrow.forward": .next,
        "arrow.left": .back, "arrow.right": .next, "arrow.up.right": .next,
        "arrow.uturn.backward": .reply, "arrow.uturn.forward": .forward,
        "arrowshape.turn.up.left": .reply, "arrowshape.turn.up.left.fill": .reply,
        "arrowshape.turn.up.right": .forward, "bell": .bell, "bell.badge": .bell,
        "bell.slash": .muted, "calendar": .calendar, "checkmark": .check,
        "checkmark.circle": .checkCircle, "checkmark.circle.fill": .checkCircle,
        "checkmark.shield": .shield, "chevron.backward": .back, "chevron.down": .expand,
        "chevron.forward": .chevron, "chevron.right": .chevron, "clock": .clock,
        "doc": .note, "doc.on.doc": .copy, "ellipsis": .more, "ellipsis.circle": .more,
        "envelope": .mail, "envelope.badge": .unread, "envelope.open": .read, "exclamationmark.circle": .alert,
        "exclamationmark.triangle": .warning, "eye": .eye, "eye.slash": .eyeOff,
        "folder": .folder, "gear": .settings, "gearshape": .settings, "globe": .language,
        "info.circle": .info, "iphone": .phone, "key": .key, "laptopcomputer.and.iphone": .devices,
        "line.3.horizontal": .menu, "link": .link, "lock": .lock, "lock.fill": .lock,
        "magnifyingglass": .search, "minus": .remove, "moon": .moon,
        "note.text": .note, "paperclip": .attachment, "paperplane": .send, "paperplane.fill": .send,
        "pencil": .edit, "person": .account, "person.badge.plus": .address, "person.crop.circle": .accountCircle,
        "photo": .photo, "plus": .add, "questionmark.circle": .help, "shield": .shield,
        "slider.horizontal.3": .settings, "sparkles": .spark, "square.and.arrow.down": .download,
        "square.and.arrow.up": .share, "square.and.pencil": .draft, "star": .star, "star.fill": .star,
        "tag": .label, "trash": .trash, "trash.fill": .trash, "tray": .inbox,
        "tray.2": .allMail, "tray.and.arrow.down": .importMail, "xmark": .close,
        "arrow.clockwise": .refresh, "arrow.down.app": .download, "arrow.right.circle": .signIn,
        "arrowshape.turn.up.left.2": .replyAll, "camera.fill": .camera, "chart.bar.doc.horizontal": .presentation,
        "checkmark.seal.fill": .checkCircle, "checkmark.shield.fill": .shield, "checkmark.square.fill": .squareCheck,
        "chevron.left": .back, "chevron.up": .collapse, "chevron.up.chevron.down": .swapVertical,
        "doc.richtext": .filePdf, "doc.text": .note, "doc.zipper": .fileZip,
        "envelope.fill": .mail, "envelope.open.fill": .read, "exclamationmark.circle.fill": .alert,
        "exclamationmark.shield": .warnShield, "exclamationmark.shield.fill": .warnShield, "exclamationmark.triangle.fill": .warning,
        "eye.fill": .eye, "faceid": .faceScan, "figure.dress.line.vertical.figure": .dressPerson,
        "figure.stand": .presentPerson, "film": .fileVideo, "flag": .flag,
        "hand.raised": .block, "info.circle.fill": .info, "ipad": .tablet,
        "key.viewfinder": .key, "laptopcomputer": .laptop, "lifepreserver": .help,
        "line.3.horizontal.decrease.circle": .filter, "list.bullet.rectangle": .note, "lock.open": .shieldOff,
        "lock.shield": .deviceLock, "lock.shield.fill": .deviceLock, "mappin.and.ellipse": .pin,
        "minus.circle": .removeCircle, "nosign": .block, "paintpalette": .palette,
        "person.2": .people, "person.2.circle": .people, "person.badge.key": .key,
        "person.crop.circle.badge.minus": .accountRemove, "person.crop.circle.fill": .accountCircle, "person.fill": .account,
        "phone": .handset, "play.rectangle": .presentation, "plus.app": .addCircle,
        "plus.circle": .addCircle, "rectangle.portrait.and.arrow.right": .signOut, "shield.slash": .shieldOff,
        "square": .square, "star.slash": .starOff, "sun.max": .sun,
        "tablecells": .table, "timer": .timer, "tray.and.arrow.up": .moveToInbox,
        "wand.and.stars": .spark, "waveform": .fileAudio, "wifi.slash": .wifiOff,
        "xmark.circle": .closeCircle, "xmark.circle.fill": .closeCircle, "xmark.shield": .shieldOff,
        "person.crop.circle.badge.checkmark": .accountCircle, "envelope.arrow.triangle.branch": .moveToInbox, "arrow.triangle.2.circlepath": .sync,
        "arrow.right.doc.on.clipboard": .folder, "at": .address, "calendar.badge.clock": .calendar,
        "checkmark.seal": .checkCircle, "envelope.badge.shield.half.filled": .mail, "headphones": .headset,
        "key.fill": .key, "message": .chat, "number": .keypad, "person.crop.rectangle": .contacts,
        "shield.lefthalf.filled": .shield,
    ]
}
