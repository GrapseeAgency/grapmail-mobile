package com.grapsee.grapmail

import com.grapsee.grapmail.ui.screens.GrapMailLegalDocument
import com.grapsee.grapmail.ui.screens.GrapMailLegalScreen
import android.os.Bundle
import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.waterfall
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.grapsee.grapmail.data.Api
import com.grapsee.grapmail.data.SessionEvents
import com.grapsee.grapmail.data.SessionStore
import com.grapsee.grapmail.ui.screens.security.SecuritySnapshotScreen
import com.grapsee.grapmail.logic.AccountFlowViewModel
import com.grapsee.grapmail.logic.SignUpViewModel
import com.grapsee.grapmail.data.MailBox
import com.grapsee.grapmail.logic.MailboxViewModel
import com.grapsee.grapmail.ui.screens.mail.AttachmentPreviewScreen
import com.grapsee.grapmail.ui.screens.mail.ComposeScreen
import com.grapsee.grapmail.ui.screens.mail.ContactDetailScreen
import com.grapsee.grapmail.ui.screens.mail.ContactsScreen
import com.grapsee.grapmail.ui.screens.mail.FilesScreen
import com.grapsee.grapmail.ui.screens.mail.LabelCreateScreen
import com.grapsee.grapmail.ui.screens.mail.LabelsScreen
import com.grapsee.grapmail.ui.screens.mail.MailSettingsScreen
import com.grapsee.grapmail.ui.screens.mail.MailboxScreen
import com.grapsee.grapmail.ui.screens.mail.MailSnapshotScreen
import com.grapsee.grapmail.ui.screens.mail.ScreenerScreen
import com.grapsee.grapmail.ui.screens.mail.ScheduledScreen
import com.grapsee.grapmail.ui.screens.mail.SubscriptionsScreen
import com.grapsee.grapmail.ui.screens.mail.ReaderPaneEmptyState
import com.grapsee.grapmail.ui.screens.mail.ThreadContent
import com.grapsee.grapmail.ui.screens.mail.ThreadScreen
import com.grapsee.grapmail.ui.screens.mail.LocalMailAnimatedScope
import com.grapsee.grapmail.ui.screens.mail.LocalMailSharedScope
import com.grapsee.grapmail.ui.screens.mail.MailOpenMillis
import com.grapsee.grapmail.ui.screens.mail.MailOpenTransition
import com.grapsee.grapmail.ui.screens.mail.rememberReducedMotion
import com.grapsee.grapmail.ui.screens.AccountCreatedAltScreen
import com.grapsee.grapmail.ui.screens.AccountCreatedScreen
import com.grapsee.grapmail.ui.screens.OnboardingScreen
import com.grapsee.grapmail.ui.screens.AddressStepScreen
import com.grapsee.grapmail.ui.screens.BasicInfoStepScreen
import com.grapsee.grapmail.ui.screens.HumanVerifyScreen
import com.grapsee.grapmail.ui.screens.NameStepScreen
import com.grapsee.grapmail.ui.screens.PasswordStepScreen
import com.grapsee.grapmail.ui.screens.TermsStepScreen
import com.grapsee.grapmail.ui.screens.WelcomeScreen
import com.grapsee.grapmail.ui.screens.account.AddressFoundScreen
import com.grapsee.grapmail.ui.screens.account.BackupCodeScreen
import com.grapsee.grapmail.ui.screens.account.FindAddressScreen
import com.grapsee.grapmail.ui.screens.account.ForgotPasswordScreen
import com.grapsee.grapmail.ui.screens.account.NewPasswordScreen
import com.grapsee.grapmail.ui.screens.account.PhoneVerificationScreen
import com.grapsee.grapmail.ui.screens.account.PhoneVerifiedScreen
import com.grapsee.grapmail.ui.screens.account.RecoveryCodeScreen
import com.grapsee.grapmail.ui.screens.account.RecoveryEmailScreen
import com.grapsee.grapmail.ui.screens.account.RecoveryPendingScreen
import com.grapsee.grapmail.ui.screens.account.ResetDoneScreen
import com.grapsee.grapmail.ui.screens.account.SignInScreen
import com.grapsee.grapmail.ui.screens.account.TwoFactorScreen
import com.grapsee.grapmail.ui.screens.security.AccountSecurityScreen
import com.grapsee.grapmail.ui.screens.security.BackupCodesSavedScreen
import com.grapsee.grapmail.ui.screens.security.ChangePasswordScreen
import com.grapsee.grapmail.ui.screens.security.ConfirmPasswordScreen
import com.grapsee.grapmail.ui.screens.security.ConfirmSessionRevocationScreen
import com.grapsee.grapmail.ui.screens.security.DisableTwoFactorScreen
import com.grapsee.grapmail.ui.screens.security.GenerateBackupCodesScreen
import com.grapsee.grapmail.ui.screens.security.ManageSessionsScreen
import com.grapsee.grapmail.ui.screens.security.PasswordChangedScreen
import com.grapsee.grapmail.ui.screens.security.RevokeSessionScreen
import com.grapsee.grapmail.ui.screens.security.SecureMyAccountScreen
import com.grapsee.grapmail.ui.screens.security.SecurityActivityScreen
import com.grapsee.grapmail.ui.screens.security.SecurityFlow
import com.grapsee.grapmail.ui.screens.security.TwoFactorEmailScreen
import com.grapsee.grapmail.ui.screens.security.SessionRevokedScreen
import com.grapsee.grapmail.ui.screens.security.SessionRevokedSuspiciousScreen
import com.grapsee.grapmail.ui.screens.security.SignOutAllDevicesScreen
import com.grapsee.grapmail.ui.screens.security.SignedOutAllDevicesScreen
import com.grapsee.grapmail.ui.screens.security.SuspiciousSignInAlertScreen
import com.grapsee.grapmail.ui.screens.security.TwoFactorDisabledScreen
import com.grapsee.grapmail.ui.screens.security.TwoFactorEnableScreen
import com.grapsee.grapmail.ui.screens.security.TwoFactorEnabledScreen
import com.grapsee.grapmail.ui.screens.security.VerifyPhoneScreen
import com.grapsee.grapmail.ui.theme.GrapMailTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

internal class GrapMailLaunchRequests : androidx.lifecycle.ViewModel() {
    val compose = mutableStateOf(false)
    val scheduled = mutableStateOf(false)
    val subscriptions = mutableStateOf(false)
    val security = mutableStateOf(false)
    val notification = mutableStateOf<com.grapsee.grapmail.logic.Notifications.MailTarget?>(null)
    val link = mutableStateOf<com.grapsee.grapmail.logic.DeepLinks.Link?>(null)
    val inbox = mutableStateOf(false)
    /** A campaign notification's requested screen, by its wire name. */
    val screen = mutableStateOf<String?>(null)

    fun clear() {
        compose.value = false
        scheduled.value = false
        subscriptions.value = false
        security.value = false
        notification.value = null
        link.value = null
        inbox.value = false
        screen.value = null
    }
}

@OptIn(ExperimentalComposeUiApi::class)
class MainActivity : FragmentActivity() {
    private val launchRequests by lazy {
        androidx.lifecycle.ViewModelProvider(this)[GrapMailLaunchRequests::class.java]
    }
    /**
     * The home-screen "Compose mail" request, held here because the intent that
     * carries it arrives before any composable exists to act on it.
     *
     * It is a request, not a route: the navigation graph may not have a start
     * destination yet when it lands, and a shortcut that cold-starts the app
     * signed-out must not open a composer whose every send would fail. The
     * graph consumes it once the start destination is real, and consumes means
     * clearing it — a pending request left set would replay on the next
     * recomposition and open a composer nobody asked for.
     */
    private val composeRequest get() = launchRequests.compose
    /** The widget's / send-later notice's route request: which mail surface a
     *  tap asked for, held until a signed-in graph consumes it. */
    private val openScheduledRequest get() = launchRequests.scheduled

    /** The shortcuts' route request for the subscriptions board, held the same
     *  way and for the same reason. */
    private val openSubscriptionsRequest get() = launchRequests.subscriptions
    /** The security alert's "Secure account" tap: the hub route request, held
     *  like the shortcuts' because a cold start may have no graph yet. */
    private val openSecurityRequest get() = launchRequests.security
    private val notificationTarget get() = launchRequests.notification
    /** A tapped link -- grapmail://thread/<id>, grapmail://message/<id>,
     *  grapmail://scheduled, grapmail://inbox, grapmail://compose,
     *  https://grapsee.com/mail/thread/<id>
     *  or mailto: (logic/DeepLinks.kt). Parked like the shortcut requests: it
     *  is opened by the graph only once a session exists and the app lock's
     *  door is open, and cleared the moment it is opened. */
    private val deepLinkRequest get() = launchRequests.link
    /** An official notification's "open this screen" request, parked like the
     *  shortcuts: it is answered only once a session exists. */
    private val openScreenRequest get() = launchRequests.screen

    override fun onCreate(savedInstanceState: Bundle?) {
        // The system splash, before the window content exists at all. The
        // library's own rule: installing after `super.onCreate` has the system
        // draw its blank starting window instead, which is the thing the splash
        // is here to replace. It is an extension on Activity imported from the
        // companion — `SplashScreen.installSplashScreen(this)` is not a call
        // this library has.
        installSplashScreen()
        super.onCreate(savedInstanceState)
        if (BuildConfig.DEBUG) WebView.setWebContentsDebuggingEnabled(true)
        enableEdgeToEdge()
        // Only a fresh launch can request a special destination. Retain
        // unconsumed requests through configuration changes, never through
        // process death or Android's historical task intent.
        if (savedInstanceState == null) {
            acceptLaunchIntent(intent)
        } else if (lastNonConfigurationInstance == null) {
            requestLauncherInbox()
            // A task restored after process death replays the intent that last
            // reached it. That intent is history, not a fresh tap: if it was the
            // scheduled-sends shortcut or the send-later notification, honouring
            // it again opened Scheduled instead of the mailbox every time the
            // app came back. Strip it here as well as parking the inbox request.
            intent?.removeExtra(EXTRA_MAIL_ACTION)
            intent?.action = null
            intent?.data = null
        }
        lifecycleScope.launch {
            com.grapsee.grapmail.logic.AppUpdate.checkOnOpen(this@MainActivity)
        }
        // The server's configuration: minimum build, paused features, notice.
        com.grapsee.grapmail.logic.RemoteConfig.loadCached(this)
        lifecycleScope.launch { com.grapsee.grapmail.logic.RemoteConfig.refresh(this@MainActivity, force = true) }
        // App-switcher / screenshot privacy (security/ScreenPrivacy.kt):
        // FLAG_SECURE only on sensitive security/credential screens, unless "Allow screenshots" is on.
        lifecycleScope.launch {
            kotlinx.coroutines.flow.combine(
                com.grapsee.grapmail.security.ScreenPrivacy.sensitiveScreenFlow(),
                com.grapsee.grapmail.security.ScreenPrivacy.allowScreenshotsFlow(this@MainActivity),
            ) { sensitive, allow -> sensitive to allow }
                .collect { (sensitive, allow) ->
                    com.grapsee.grapmail.security.ScreenPrivacy.apply(this@MainActivity, sensitive, allow)
                }
        }
        setContent {
            GrapMailTheme {
                // Edge-to-edge with the design's background behind the system
                // bars, and content inside the safe area: the status bar and
                // gesture bar never collide with the UI, on every device size.
                // Forms cap at 520dp and center on tablets.
                // The root pads only the true system UI (bars + cutout); the
                // keyboard (IME) is owned per-screen (WizardScaffold.imePadding,
                // SignInScreen.imePadding) so it is never counted twice.
                // A screen that is deliberately dark on both themes (the
                // onboarding scenes) states its surface; everything else keeps
                // the theme's, including behind the system bars.
                val bg = com.grapsee.grapmail.ui.theme.ImmersiveSurface.color.value
                    ?: com.grapsee.grapmail.ui.theme.LocalPalette.current.bg
                Box(
                    Modifier.fillMaxSize().background(bg)
                        // Every `testTag` in the app is invisible to a uiautomator
                        // dump unless this is set. It surfaces each one as the node's
                        // resource-id, which is what `uiautomator dump` reports and
                        // therefore what the CI walk can query. Without it the walk
                        // has to anchor on whatever sentence a screen happens to
                        // print, so a copy change breaks the walk for a reason that
                        // has nothing to do with the app being wrong — which is
                        // exactly what happened six times over when the placeholder
                        // home's "Signed in" was replaced.
                        //
                        // The property is in `androidx.compose.ui.semantics`. It is
                        // NOT in `ui.platform`; importing it from there fails to
                        // resolve, and reading that as "this Compose version does
                        // not have it" cost a whole attempt to migrate the anchors.
                        //
                        // It is also @ExperimentalComposeUiApi, and this build
                        // promotes that warning to an error — hence the @OptIn on
                        // the class. The annotation is the honest label, not an
                        // obstacle: if a future Compose changes the property, the
                        // build says so loudly instead of the walk quietly losing
                        // every identifier anchor and falling back to copy.
                        .semantics { testTagsAsResourceId = true },
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Box(
                        Modifier
                            .windowInsetsPadding(WindowInsets.systemBars
                                .union(WindowInsets.displayCutout).union(WindowInsets.waterfall))
                            .fillMaxSize()
                    ) {
                        val remote = com.grapsee.grapmail.logic.RemoteConfig.config
                            .collectAsStateWithLifecycle().value
                        // Below the server's minimum build, only the update screen.
                        if (BuildConfig.VERSION_CODE < remote.minVersion.android) {
                            com.grapsee.grapmail.ui.components.RequiredUpdateScreen()
                        } else {
                        GrapMailNav(
                            launcherInbox = launchRequests.inbox.value,
                            onLauncherInboxConsumed = { launchRequests.inbox.value = false },
                            composeRequest = composeRequest.value,
                            onComposeRequestConsumed = { composeRequest.value = false },
                            openScheduled = openScheduledRequest.value,
                            onOpenScheduledConsumed = { openScheduledRequest.value = false },
                            openSubscriptions = openSubscriptionsRequest.value,
                            onOpenSubscriptionsConsumed = { openSubscriptionsRequest.value = false },
                            openSecurity = openSecurityRequest.value,
                            onOpenSecurityConsumed = { openSecurityRequest.value = false },
                            notificationTarget = notificationTarget.value,
                            onNotificationConsumed = { notificationTarget.value = null },
                            deepLink = deepLinkRequest.value,
                            onDeepLinkConsumed = { deepLinkRequest.value = null },
                            openScreen = openScreenRequest.value,
                            onOpenScreenConsumed = { openScreenRequest.value = null },
                        )

                        // The Play-driven update overlay: drawn above whatever
                        // screen is up, offered only when the store itself says
                        // a compatible update exists, closed by the person and
                        // re-offered with tomorrow's daily check.
                        // The server's notice, above whatever screen is up, until dismissed.
                        var dismissedNotice by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
                        remote.notice?.takeIf { it.text.isNotBlank() && it.text != dismissedNotice }?.let { n ->
                            com.grapsee.grapmail.ui.components.ServerNoticeBanner(
                                text = n.text, warning = n.level == "warning",
                                onDismiss = { dismissedNotice = n.text },
                            )
                        }
                        val updateBannerVisible = com.grapsee.grapmail.logic.AppUpdate.bannerVisible
                            .collectAsStateWithLifecycle().value
                        if (updateBannerVisible) {
                            com.grapsee.grapmail.ui.components.UpdateBanner(
                                onUpdate = { com.grapsee.grapmail.logic.AppUpdate.startUpdate(this@MainActivity) },
                                onDismiss = { com.grapsee.grapmail.logic.AppUpdate.dismiss() },
                            )
                        }
                        } // end: supported build
                    }
                }

                // The app lock's door — the last child of the root box, so it
                // draws above everything and covers the whole window. It emits
                // nothing when the preference is off; while it is closed it
                // absorbs every tap and the back gesture (see AppLockGate).
                com.grapsee.grapmail.ui.components.AppLockGate()
            }
        }
    }

    private var pinMailWidget = false

    override fun onPostResume() {
        super.onPostResume()
        if (!pinMailWidget) return
        pinMailWidget = false
        val manager = android.appwidget.AppWidgetManager.getInstance(this)
        val provider = android.content.ComponentName(this, com.grapsee.grapmail.widget.UnreadWidgetReceiver::class.java)
        if (!manager.isRequestPinAppWidgetSupported || !manager.requestPinAppWidget(provider, null, null)) {
            android.widget.Toast.makeText(this, R.string.shortcut_widget_picker, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    override fun onResume() {
        super.onResume()
        // Coming back to the front re-reads the server's configuration (at most
        // every 15 minutes), so a paused feature or a new notice shows promptly.
        lifecycleScope.launch { com.grapsee.grapmail.logic.RemoteConfig.refresh(this@MainActivity) }
        // The review ask rides this moment: a person returning to the app
        // after their third send is exactly who the store's flow is for.
        com.grapsee.grapmail.logic.AppReview.maybeAsk(this)
        // Round 8 — B (§2.4): "lastUsedAt is updated on every foreground of
        // that account" — and the remembered record's name/photo refresh when
        // stale. Display data only; it never signs anyone in.
        com.grapsee.grapmail.data.RememberedAccounts.touchActiveAsync(this)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        // A launcher tap must override any previously parked destination.
        setIntent(intent)
        acceptLaunchIntent(intent)
    }

    private fun requestLauncherInbox() {
        launchRequests.clear()
        launchRequests.inbox.value = true
    }

    private fun acceptLaunchIntent(intent: android.content.Intent?) {
        val historical = intent != null &&
            intent.flags and android.content.Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        val ordinary = intent == null ||
            intent.action == android.content.Intent.ACTION_MAIN ||
            (intent.action == null && intent.data == null && !intent.hasExtra(EXTRA_MAIL_ACTION))
        if (historical || ordinary) {
            requestLauncherInbox()
            // Also clear the action and data, not just the extra: setIntent()
            // stored this object, so anything left on it is what a later
            // recreate (process death, an update) would replay. A launcher tap
            // or a trip through Recents must leave nothing behind to replay.
            intent?.removeExtra(EXTRA_MAIL_ACTION)
            intent?.action = null
            intent?.data = null
            return
        }
        // A new explicit destination replaces any older pending one.
        launchRequests.clear()
        takeComposeRequest(intent)
        takeDeepLink(intent)
    }

    private fun takeComposeRequest(intent: android.content.Intent?) {
        if (intent?.action == "com.grapsee.grapmail.ADD_WIDGET") {
            pinMailWidget = true
            intent.action = null
        }
        if (intent?.action == COMPOSE_ACTION) {
            composeRequest.value = true
            intent.action = null
        }
        if (intent?.action == SCHEDULED_ACTION) {
            openScheduledRequest.value = true
            intent.action = null
        }
        if (intent?.action == SUBSCRIPTIONS_ACTION) {
            openSubscriptionsRequest.value = true
            intent.action = null
        }
        // The security notification's deep link. A signed-out cold start lands
        // on sign-in (the graph decides), a signed-in one on the security hub.
        // The action is cleared once consumed, the way the mail notification's
        // target is: a configuration change must not replay the navigation.
        if (intent?.action == com.grapsee.grapmail.logic.Notifications.OPEN_SECURITY) {
            openSecurityRequest.value = true
            intent.action = null
        }
        // An official notification's button names a screen from a closed list
        // (logic/notifications/NotificationSpec.kt). Anything else is not a
        // screen and is ignored, exactly like an unknown deep link.
        if (intent?.action == OPEN_SCREEN) {
            intent.getStringExtra(EXTRA_SCREEN)
                ?.takeIf { name -> com.grapsee.grapmail.logic.notifications.NotificationScreen.entries.any { it.wire == name } }
                ?.let { openScreenRequest.value = it }
            intent.action = null
            intent.removeExtra(EXTRA_SCREEN)
        }
        // The home-screen widget and the send-later notice name their
        // destination as an extra rather than minting an intent action per
        // surface: an explicit intent needs no filter, so one extra is the
        // whole contract.
        // Compatibility with already-issued widget/notification intents.
        // Strip the route from the actual Intent as well as the pending state.
        val legacyAction = intent?.getStringExtra(EXTRA_MAIL_ACTION)
        intent?.removeExtra(EXTRA_MAIL_ACTION)
        when (legacyAction) {
            "compose" -> composeRequest.value = true
            "scheduled", "open_scheduled" -> openScheduledRequest.value = true
            "subscriptions" -> openSubscriptionsRequest.value = true
        }
        com.grapsee.grapmail.logic.Notifications.target(intent)?.let {
            notificationTarget.value = it
            intent?.action = null
        }
    }

    /**
     * A tapped link, parsed and validated by [com.grapsee.grapmail.logic.DeepLinks]:
     * anything that is not one of its exact formats -- including a thread or
     * message id that is not the server's uuid -- parses to null and does
     * nothing. Called from onCreate (fresh launches only) and onNewIntent, so
     * a link reaches a running app and a cold one the same way.
     *
     * A launch from Recents replays the intent that first started the task;
     * that is history, not a tap, so it is ignored. Once taken, the intent's
     * action and data are cleared, like the notification target above, so a
     * later recreate cannot reopen it.
     */
    private fun takeDeepLink(intent: android.content.Intent?) {
        intent ?: return
        if (com.grapsee.grapmail.logic.ProviderOAuth.capture(intent)) { intent.data = null; return }
        if (intent.flags and android.content.Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val link = com.grapsee.grapmail.logic.DeepLinks.parse(intent) ?: return
        deepLinkRequest.value = link
        intent.action = null
        intent.data = null
    }

    companion object {
        /** The action `res/xml/shortcuts.xml` fires. Declared once, matched in
         *  the manifest's intent filter and here. */
        const val COMPOSE_ACTION = "com.grapsee.grapmail.COMPOSE"

        /** The extra the widget and the send-later notice carry: which surface
         *  a tap asked for, without inventing an action per destination. */
        const val EXTRA_MAIL_ACTION = "grapmail_action"

        /** Shortcut actions for the launcher's long-press entries: each names
         *  its surface outright, so no extra is required. */
        const val SCHEDULED_ACTION = "com.grapsee.grapmail.SCHEDULED"
        const val SUBSCRIPTIONS_ACTION = "com.grapsee.grapmail.SUBSCRIPTIONS"

        /** A notification campaign's screen request; the screen is an extra from
         *  the allowlist in logic/notifications/NotificationSpec.kt. */
        const val OPEN_SCREEN = "com.grapsee.grapmail.OPEN_SCREEN"
        const val EXTRA_SCREEN = "grapmail.screen"
    }
}

object Routes {
    const val WELCOME = "welcome"
    const val SIGN_IN = "signin"
    const val TWO_FACTOR = "account/twofactor"
    const val BACKUP_CODE = "account/backup-code"
    const val FORGOT_PASSWORD = "account/forgot"
    const val RECOVERY_CODE = "account/recovery-code"
    const val NEW_PASSWORD = "account/new-password"
    const val RESET_DONE = "account/reset-done"
    const val RECOVERY_PENDING = "account/recovery-pending"
    const val RECOVERY_EMAIL = "account/recovery-email"
    const val RECOVERY_EMAIL_SIGNUP = "signup/recovery-email/{address}/{name}"
    const val FIND_ADDRESS = "account/find-address"
    const val ADDRESS_FOUND = "account/address-found"
    const val PHONE_VERIFY = "account/phone"
    const val PHONE_VERIFIED = "account/phone/verified"
    // The security sector — the 24-screen batch. Everything hangs off SECURITY;
    // the hub is the only entry point, so a deep link can never leave somebody
    // on a confirmation screen with no parent.
    const val SECURITY = "security"
    const val SEC_2FA_ENABLE = "security/2fa/enable"
    const val SEC_CONFIRM_PASSWORD = "security/2fa/password"
    const val SEC_VERIFY_PHONE = "security/2fa/phone"
    const val SEC_2FA_ON = "security/2fa/on"
    const val SEC_2FA_OFF = "security/2fa/off"
    const val SEC_2FA_OFF_DONE = "security/2fa/off/done"
    const val SEC_BACKUP = "security/backup"
    const val SEC_BACKUP_SAVED = "security/backup/saved"
    const val SEC_PASSWORD = "security/password"
    const val SEC_PASSWORD_DONE = "security/password/done"
    const val SEC_PASSWORD_AFTER = "security/password/after"
    const val SEC_PASSWORD_UPDATED = "security/password/updated"
    const val SEC_SIGNOUT_ALL = "security/signout-all"
    const val SEC_SIGNOUT_ALL_DONE = "security/signout-all/done"
    const val SEC_DELETE_ACCOUNT = "security/delete-account"
    const val SEC_SESSIONS = "security/sessions"
    const val SEC_REVOKE = "security/sessions/revoke/{id}/{device}"
    const val SEC_REVOKED = "security/sessions/revoked/{device}"
    const val SEC_REVOKE_ALERT = "security/alert/revoke/{id}/{device}"
    const val SEC_REVOKED_ALERT = "security/alert/revoked/{device}"
    const val SEC_ACTIVITY = "security/activity"
    const val SEC_DEVICES = "security/devices"
    const val SEC_PASSKEYS = "security/passkeys"
    const val SEC_AUTHENTICATOR = "security/authenticator"
    const val SEC_APP_PASSWORDS = "security/app-passwords"
    const val SEC_RECOVERY_CODES = "security/recovery-codes"
    const val MAIL_NOTIFY_PREFS = "mail/settings/notifications"
    // The per-account mute — one signed-in account's alerts silenced on this
    // device. Hangs off the settings screen like the per-scope row beside it.
    const val MAIL_PER_ACCOUNT_NOTIFY = "mail/settings/per-account-notifications"
    const val SEC_ALERT = "security/alert"
    const val SEC_SECURE = "security/secure"
    const val STEP_NAME = "signup/name"
    const val STEP_INFO = "signup/info"
    const val STEP_ADDRESS = "signup/address"
    const val STEP_PASSWORD = "signup/password"
    const val STEP_TERMS = "signup/terms"
    const val HUMAN_VERIFY = "signup/verify"
    const val LEGAL_TERMS = "legal/terms"
    const val LEGAL_PRIVACY = "legal/privacy"

    fun legal(document: GrapMailLegalDocument): String = when (document) {
        GrapMailLegalDocument.Terms -> LEGAL_TERMS
        GrapMailLegalDocument.Privacy -> LEGAL_PRIVACY
    }
    const val CREATED = "signup/created/{address}/{name}"
    const val CREATED_ALT = "signup/created-alt/{address}/{name}"
    const val ONBOARDING = "signup/onboarding/{address}/{name}"
    const val HOME = "home"

    // ── mailbox sector ───────────────────────────────────────────────────────
    // The ids ride the route the way the session ids do — encoded, then decoded
    // at the destination — so a thread opened from a list survives a recreate
    // with the conversation it was opened for.
    const val MAIL_THREAD = "mail/thread/{id}/{thread}?focus={focus}&more={more}&reply={reply}"
    // Compose carries an optional reply target and mode: "mail/compose" opens
    // blank, "mail/compose?reply=<id>&mode=reply|all|forward" opens prepared.
    // The quote and the addressing are built from the FULL row at the
    // destination, not from what the list snippet happens to show.
    const val MAIL_COMPOSE = "mail/compose?reply={reply}&mode={mode}&to={to}"

    fun mailCompose(reply: String, mode: String, to: String = "") =
        "mail/compose?reply=${encode(reply)}&mode=$mode&to=${encode(to)}"
    const val MAIL_LABELS = "mail/labels"
    const val MAIL_LABEL_CREATE = "mail/labels/create/{id}"

    /** "" means a new label — one screen for creating and editing, because the
     *  fields, the ramp and the validation are the same control, and a second
     *  copy of them is a second place for the two to disagree. */
    fun labelCreate(id: String) = "mail/labels/create/${encode(id)}"
    const val MAIL_CONTACTS = "mail/contacts"
    const val MAIL_CONTACT = "mail/contact/{address}"
    const val MAIL_FILES = "mail/files"
    const val MAIL_ATTACHMENT = "mail/attachment/{id}"
    const val ACCOUNT_HUB = "mail/account"
    const val MAIL_SETTINGS = "mail/settings"
    const val MAIL_SCREENER = "mail/screener"
    const val MAIL_SUBSCRIPTIONS = "mail/subscriptions"
    const val MAIL_SCHEDULED = "mail/scheduled"

    // ── account-record band ─────────────────────────────────────────────────
    // The web client's `/mail/notes`, `/mail/tasks`, `/mail/settings`,
    // `/mail/account/{profile,privacy,addresses,connections,support}` — one
    // profile document, eight screens over it. They hang off MAIL_SETTINGS the
    // way the security screens hang off SECURITY: every one has a parent, so a
    // deep link can never strand somebody on a child with no way back.
    const val MAIL_NOTES = "mail/notes"
    const val MAIL_TASKS = "mail/tasks"
    const val MAIL_PREFS = "mail/settings/prefs"
    const val MAIL_PLAN = "mail/settings/plan"
    const val MAIL_ADDRESSES = "mail/settings/addresses"
    const val MAIL_CONNECTIONS = "mail/settings/connections"
    const val MAIL_PROVIDERS = "mail/settings/providers"
    const val MAIL_CONNECTION_DETAIL = "mail/settings/connections/{product}"
    const val ACCOUNT_PROFILE = "mail/settings/profile"
    const val ACCOUNT_PRIVACY = "mail/settings/privacy"
    const val MAIL_SUPPORT = "mail/support"

    // ── encryption band ──────────────────────────────────────────────────────
    // The web's `/mail/account/encryption` split into the screens a phone
    // needs. They hang off MAIL_SETTINGS like the account band; every one
    // reads and writes the device's key through `E2eViewModel`.
    const val E2E_STATUS = "mail/encryption"
    const val E2E_SETUP = "mail/encryption/setup"
    const val E2E_UNLOCK = "mail/encryption/unlock"
    const val E2E_DETAILS = "mail/encryption/details"
    const val E2E_PUBLISH = "mail/encryption/publish"
    const val E2E_PASSPHRASE = "mail/encryption/passphrase"
    const val E2E_REMOVE = "mail/encryption/remove"
    const val E2E_RECIPIENTS = "mail/encryption/recipients"

    fun mailThread(id: String, isThread: Boolean, focus: String? = null, more: Boolean = false, reply: Boolean = false) =
        "mail/thread/${encode(id)}/${if (isThread) "1" else "0"}" +
            (focus?.let { "?focus=${encode(it)}&more=$more&reply=$reply" } ?: "")
    fun mailContact(address: String) = "mail/contact/${encode(address)}"
    fun mailAttachment(id: String) = "mail/attachment/${encode(id)}"

    fun created(address: String, name: String) = "signup/created/${encode(address)}/${encode(name)}"
    fun createdAlt(address: String, name: String) = "signup/created-alt/${encode(address)}/${encode(name)}"
    fun onboarding(address: String, name: String) = "signup/onboarding/${encode(address)}/${encode(name)}"
    fun recoveryEmailSignup(address: String, name: String) = "signup/recovery-email/${encode(address)}/${encode(name)}"
    /** The device label rides the route beside the id: the confirmation names
     *  the session it is about, and the list the person tapped already knew it.
     *  Fetching the label a second time only added a way for the screen to open
     *  with nothing to show. */
    fun revoke(id: String, device: String) = "security/sessions/revoke/${encode(id)}/${encode(device)}"
    fun revoked(device: String) = "security/sessions/revoked/${encode(device)}"
    fun revokeFromAlert(id: String, device: String) = "security/alert/revoke/${encode(id)}/${encode(device)}"
    fun revokedFromAlert(device: String) = "security/alert/revoked/${encode(device)}"

    // Round 8 — B (welcome-back sign-in, docs/design/round8-spec.md §2). Which
    // remembered account the screen is for rides AccountFlowViewModel, never
    // the route: the back stack is written to disk.
    const val WELCOME_BACK = "signin/welcome-back"
    const val ACCOUNT_CHOOSER = "signin/choose"

    // Round 8 — C (Device & Security Center, docs/design/round8-spec.md §3–4).
    const val SEC_CENTER = "security/center"
    const val SEC_NOT_ME_DONE = "security/not-me/done/{device}"
    const val SEC_RECOVERY_REVIEW = "security/recovery-review"
    /** The existing change-password screen in §3.4 "required mode" (back asks first). */
    const val SEC_PASSWORD_REQUIRED = "security/password/required"

    /**
     * A blank label still needs a non-empty path segment for the route to
     * match; a single encoded space decodes to a blank label, which
     * NotMeSecuredScreen replaces with the label the sheet recorded.
     */
    fun notMeDone(device: String?) = "security/not-me/done/${encode(device?.takeIf { it.isNotBlank() } ?: " ")}"

    /** The help link the footer notes carry. Opens the real support page. */
    const val SUPPORT_URL = "https://grapsee.com/help/products/grapmail"

    private fun encode(v: String) = android.net.Uri.encode(v)
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun GrapMailNav(
    composeRequest: Boolean = false,
    onComposeRequestConsumed: () -> Unit = {},
    openScheduled: Boolean = false,
    onOpenScheduledConsumed: () -> Unit = {},
    openSubscriptions: Boolean = false,
    onOpenSubscriptionsConsumed: () -> Unit = {},
    openSecurity: Boolean = false,
    onOpenSecurityConsumed: () -> Unit = {},
    notificationTarget: com.grapsee.grapmail.logic.Notifications.MailTarget? = null,
    onNotificationConsumed: () -> Unit = {},
    deepLink: com.grapsee.grapmail.logic.DeepLinks.Link? = null,
    onDeepLinkConsumed: () -> Unit = {},
    openScreen: String? = null,
    onOpenScreenConsumed: () -> Unit = {},
    launcherInbox: Boolean = false,
    onLauncherInboxConsumed: () -> Unit = {},
) {
    val nav = rememberNavController()
    LaunchedEffect(nav) {
        nav.currentBackStackEntryFlow.collect { entry ->
            com.grapsee.grapmail.security.ScreenPrivacy.setSensitiveScreen(
                com.grapsee.grapmail.security.ScreenPrivacy.isSensitiveRoute(entry.destination.route),
            )
        }
    }
    // Compose hands the nav controller a themed ContextWrapper, not the
    // Activity itself, so `nav.context as? Activity` is null in a themed app —
    // which silently skipped every `--es gmSnapshot` screen the CI walk asks
    // for and left the walk staring at the welcome screen. Unwrap the chain.
    val hostActivity = remember(nav.context) { nav.context.findActivity() }
    // The runtime notification ask (Android 13+). Registered here, in the
    // navigation scope where maybeAskNotifications lives, because the ask fires
    // at the moments that scope owns: a completed sign-in, or the first cold
    // start into a session that already exists. The answer changes nothing
    // here — the notification settings screen reads the live state and stays
    // the place to turn alerts on or off, so the dialog only ever introduces
    // the choice.
    val askNotifications =
        androidx.activity.compose.rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
        ) { allowed ->
            if (allowed) com.grapsee.grapmail.logic.PushSync.registerAsync(nav.context.applicationContext)
        }
    val vm: SignUpViewModel = viewModel()
    val flow: AccountFlowViewModel = viewModel()
    // The encryption sector's state: the device's identity, the in-memory
    // unlock session, and the directory's published answer. One instance for
    // the stack -- the status card and the compose lookup must never disagree
    // about whether this device can seal.
    val e2e: com.grapsee.grapmail.logic.E2eViewModel = viewModel()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // The phone's "email grows out of its row" opening
    // (ui/screens/mail/MailOpenTransition.kt): which row the reader is being
    // opened from, and the system "Remove animations" switch that turns the
    // whole thing (and the reader route's slide) into an instant switch.
    val mailOpen = remember { MailOpenTransition() }
    val reducedMotion = rememberReducedMotion()
    SideEffect { mailOpen.reducedMotion = reducedMotion }
    // grapmail://inbox, handed to the mailbox home: [openDeepLink] pops back to
    // HOME and raises it; HOME clears its two-pane selection and the list's
    // multi-select, opens the Inbox, and lowers it again.
    var inboxRequest by remember { mutableStateOf(false) }

    fun openSupport() {
        val intent = android.content.Intent(
            android.content.Intent.ACTION_VIEW,
            android.net.Uri.parse(Routes.SUPPORT_URL),
        )
        runCatching { nav.context.startActivity(intent) }
    }

    // Returning to sign-in from a finished flow has to land on the existing
    // sign-in screen, not stack a second copy behind it.
    fun backToSignIn() {
        if (!nav.popBackStack(Routes.SIGN_IN, false)) {
            nav.navigate(Routes.SIGN_IN) { popUpTo(0) }
        }
    }

    // ── Round 8 — B: welcome-back sign-in (docs/design/round8-spec.md §2) ──
    //
    // Where a signed-out device lands (§2.1): the account chooser when two or
    // more remembered accounts have no session, welcome-back for exactly one,
    // otherwise [fallback]. A remembered account only pre-fills the address
    // and shows the name and photo: the password or passkey, and any second
    // step, are always asked by the server's normal sign-in.
    suspend fun signedOutRoute(context: android.content.Context, fallback: String): String {
        val entry = try {
            com.grapsee.grapmail.data.RememberedAccounts.entry(context)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            com.grapsee.grapmail.data.RememberedAccounts.Entry.None
        }
        return when (entry) {
            is com.grapsee.grapmail.data.RememberedAccounts.Entry.One -> {
                flow.openWelcomeBack(entry.address)
                Routes.WELCOME_BACK
            }
            com.grapsee.grapmail.data.RememberedAccounts.Entry.Chooser -> {
                flow.openWelcomeBack(null)
                Routes.ACCOUNT_CHOOSER
            }
            com.grapsee.grapmail.data.RememberedAccounts.Entry.None -> fallback
        }
    }

    // "Use another account", or nothing remembered is left: the standard
    // sign-in form. Signed in elsewhere on this device (the account sheet's
    // "Add account"), the mailbox stays underneath; signed out, the welcome
    // screen does, exactly as a plain "Sign in" tap would have left it.
    fun standardSignIn() {
        val signedInStack = runCatching { nav.getBackStackEntry(Routes.HOME) }.isSuccess
        if (signedInStack) {
            nav.navigate(Routes.SIGN_IN) { popUpTo(Routes.HOME) }
        } else {
            nav.navigate(Routes.WELCOME) { popUpTo(0) { inclusive = true } }
            nav.navigate(Routes.SIGN_IN)
        }
    }

    // ── Round 8 — C: Device & Security Center (docs/design/round8-spec.md §3–4) ──
    //
    // RemoteConfig `security_center`: on in debug, off in release until QA (§7).
    // Off, Security opens exactly what it opened before.
    val securityCenterOn = remember {
        com.grapsee.grapmail.logic.RemoteConfig.flag("security_center", BuildConfig.DEBUG)
    }

    // A checklist step (§4.2 "Action") or a recovery-review row (§3.4 step 5),
    // to the existing screen that does it. Devices and Activity stay inside
    // the Security Center, scrolled to that section.
    fun openSafetyAction(action: com.grapsee.grapmail.ui.screens.security.SafetyAction) {
        when (action) {
            com.grapsee.grapmail.ui.screens.security.SafetyAction.TwoStep -> nav.navigate(Routes.SEC_2FA_ENABLE)
            com.grapsee.grapmail.ui.screens.security.SafetyAction.TwoStepManage ->
                nav.navigate(Routes.SECURITY) { launchSingleTop = true; popUpTo(Routes.SECURITY) }
            com.grapsee.grapmail.ui.screens.security.SafetyAction.Passkeys -> nav.navigate(Routes.SEC_PASSKEYS)
            com.grapsee.grapmail.ui.screens.security.SafetyAction.RecoveryCodes -> nav.navigate(Routes.SEC_RECOVERY_CODES)
            com.grapsee.grapmail.ui.screens.security.SafetyAction.RecoveryEmail -> nav.navigate(Routes.RECOVERY_EMAIL)
            com.grapsee.grapmail.ui.screens.security.SafetyAction.Password -> nav.navigate(Routes.SEC_PASSWORD)
            com.grapsee.grapmail.ui.screens.security.SafetyAction.Phone -> nav.navigate(Routes.PHONE_VERIFY)
            com.grapsee.grapmail.ui.screens.security.SafetyAction.Devices,
            com.grapsee.grapmail.ui.screens.security.SafetyAction.Activity -> {
                com.grapsee.grapmail.ui.screens.security.SecurityCenterNav.requestFocus(action)
                nav.navigate(Routes.SEC_CENTER) { launchSingleTop = true; popUpTo(Routes.SEC_CENTER) }
            }
        }
    }

    // What the mailbox's §3.6 banner and §4.3 B nudge open. Null while the
    // feature is off, which keeps the mailbox slot empty.
    val securityLinks = remember(securityCenterOn) {
        if (!securityCenterOn) null
        else com.grapsee.grapmail.ui.screens.security.SecurityCenterLinks(
            openCenter = { nav.navigate(Routes.SEC_CENTER) { launchSingleTop = true } },
            changePassword = { nav.navigate(Routes.SEC_PASSWORD_REQUIRED) { launchSingleTop = true } },
        )
    }

    // The one honest moment to ask for the notification permission is when mail
    // is about to start arriving: a completed sign-in, or the first cold start
    // into a session that already exists. Once per install — the flag records
    // "asked", not "granted", so a denial stays a state the notification settings
    // screen can reverse without this dialog repeating at the person.
    fun maybeAskNotifications() {
        val ctx = nav.context.applicationContext
        com.grapsee.grapmail.logic.Notifications.ensureChannel(ctx)
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) return
        if (com.grapsee.grapmail.logic.Notifications.allowed(ctx) ||
            com.grapsee.grapmail.logic.Notifications.wasPermissionAsked(ctx)) return
        com.grapsee.grapmail.logic.Notifications.markPermissionAsked(ctx)
        askNotifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
    }

    // The one door into the reader for anything that names a conversation from
    // outside the list: a notification tap and a deep link both come through
    // here, so they land on the same screen with the same back stack. The
    // isThread flag decides the route exactly as the list's tap does -- a
    // message id on the thread route answers 404.
    fun openMailTarget(id: String, isThread: Boolean, focus: String? = null, more: Boolean = false, reply: Boolean = false) {
        // No list row to grow out of: the reader arrives with the plain slide + fade.
        mailOpen.clear()
        nav.navigate(Routes.mailThread(id, isThread, focus, more, reply)) { launchSingleTop = true }
    }

    // Active native "Sign in with Grapsee" OAuth session (`gns_...`).
    // When the user taps "Use another account" or "Create a GrapMail account",
    // the session id is parked in `parkedNativeSignIn` while the sheet hides
    // and automatically re-opens once the new account signs in.
    var activeNativeSignIn by rememberSaveable { mutableStateOf<String?>(null) }
    var parkedNativeSignIn by rememberSaveable { mutableStateOf<String?>(null) }
    var nativeSignInAccountsVersion by remember { mutableStateOf(0) }

    // A validated link, opened. Callers guarantee a session exists (and, from
    // the parked path, that the app lock's door is open). Every destination is
    // a signed-in screen whose models hang off HOME (signedInViewModel), so
    // HOME is made the root first if it is not already on the stack.
    fun openDeepLink(link: com.grapsee.grapmail.logic.DeepLinks.Link) {
        if (runCatching { nav.getBackStackEntry(Routes.HOME) }.isFailure) {
            nav.navigate(Routes.HOME) { popUpTo(0) { inclusive = true } }
        }
        when (link) {
            is com.grapsee.grapmail.logic.DeepLinks.Link.Thread -> openMailTarget(link.threadId, isThread = true)
            is com.grapsee.grapmail.logic.DeepLinks.Link.Message -> openMailTarget(link.messageId, isThread = false)
            com.grapsee.grapmail.logic.DeepLinks.Link.Scheduled -> nav.navigate(Routes.MAIL_SCHEDULED) { launchSingleTop = true }
            // The mailbox home on the Inbox (iOS: DeepLink.inbox): whatever is
            // stacked above HOME goes, then HOME's own effect resets the list.
            com.grapsee.grapmail.logic.DeepLinks.Link.Inbox -> {
                mailOpen.clear()
                nav.popBackStack(Routes.HOME, inclusive = false)
                inboxRequest = true
            }
            // The composer already takes a prefilled recipient (the contact
            // screen's "Write" uses the same slot); nothing else is carried.
            is com.grapsee.grapmail.logic.DeepLinks.Link.Compose -> nav.navigate(Routes.mailCompose("", "reply", link.to))
            is com.grapsee.grapmail.logic.DeepLinks.Link.NativeSignIn -> {
                parkedNativeSignIn = null
                nativeSignInAccountsVersion++
                activeNativeSignIn = link.sessionId
            }
        }
    }

    // One place for a completed sign-in, whichever door finished it (password,
    // factor code, email code, backup code, the wizard's auto sign-in): the
    // session is stored by the door itself; this announces the device to the
    // push service with the bearer that was just stored. Without the Firebase
    // client config this is a quiet no-op and the poll remains the delivery.
    fun signedIn(address: String) {
        com.grapsee.grapmail.logic.PushSync.registerAsync(nav.context.applicationContext)
        // The device key's enrollment, once per installation per account: a
        // completed sign-in is the moment the server can bind this handset's
        // public key to the account it just proved. Best-effort and
        // asynchronous — a refused enroll never blocks the sign-in itself,
        // and the next sign-in retries.
        com.grapsee.grapmail.security.TrustedDeviceManager.enrollAfterSignInAsync(nav.context.applicationContext)
        // A password the sign-in screen held across a second step (code,
        // backup code) is offered to the password manager now that the
        // sign-in is complete. No-op for every other door; never blocks.
        com.grapsee.grapmail.security.PasswordCredentials.offerHeldSave(nav.context, address)
        maybeAskNotifications()
        val replacingAccount = runCatching { nav.getBackStackEntry(Routes.HOME) }.isSuccess
        if (replacingAccount) {
            e2e.clearForSignOut()
            com.grapsee.grapmail.ui.screens.security.SecurityFlow.reset()
        }
        // Round 8 — B: a sign-in from welcome-back or the account chooser has
        // no welcome screen under it; the whole signed-out stack goes instead.
        val welcomeUnder = runCatching { nav.getBackStackEntry(Routes.WELCOME) }.isSuccess
        nav.navigate(Routes.HOME) {
            if (replacingAccount) popUpTo(Routes.HOME) { inclusive = true }
            else if (welcomeUnder) popUpTo(Routes.WELCOME)
            else popUpTo(0) { inclusive = true }
        }
        if (composeRequest) {
            onComposeRequestConsumed()
            nav.navigate(Routes.mailCompose("", "reply"))
        }
        if (openScheduled) {
            onOpenScheduledConsumed()
            openDeepLink(com.grapsee.grapmail.logic.DeepLinks.Link.Scheduled)
        }
        if (openSubscriptions) {
            onOpenSubscriptionsConsumed()
            nav.navigate(Routes.MAIL_SUBSCRIPTIONS)
        }
        if (openSecurity) {
            onOpenSecurityConsumed()
            nav.navigate(Routes.SECURITY) { launchSingleTop = true }
        }
        // A link that arrived signed out was parked, not dropped: the person
        // who just proved the account is theirs gets the thread they tapped.
        // The gate is necessarily open here -- the sign-in screen under a
        // closed door cannot be tapped.
        if (deepLink != null) {
            onDeepLinkConsumed()
            openDeepLink(deepLink)
        }
        parkedNativeSignIn?.let { sid ->
            parkedNativeSignIn = null
            nativeSignInAccountsVersion++
            activeNativeSignIn = sid
        }
    }

    // Sign-out and deletion share the same teardown: the push registration is
    // retired while the bearer it needs is still stored, the security sector's
    // in-memory material dies with the person it belonged to, and the mailbox
    // cache goes so the next account on this device never reads this one's
    // mail. The unregister is capped, so a slow server never delays the
    // sign-out itself — the navigation below runs regardless.
    fun leaveSignedInState(expectedSessionId: String? = null, onCleared: (() -> Unit)? = null) {
        scope.launch {
            val context = nav.context.applicationContext
            val session = SessionStore.snapshot(context) ?: return@launch
            if (expectedSessionId != null && session.id != expectedSessionId) return@launch
            kotlinx.coroutines.withTimeoutOrNull(4_000) {
                com.grapsee.grapmail.logic.PushSync.unregister(context, session)
            }
            if (!SessionStore.clearIfCurrent(context, session.id)) return@launch
            com.grapsee.grapmail.ui.screens.security.SecurityFlow.reset()
            e2e.clearForSignOut()
            com.grapsee.grapmail.ui.screens.mail.ReaderColourPrefs.clear(context)
            onCleared?.invoke()
        }
    }

    fun showRemainingAccount(context: android.content.Context, emptyDestination: String) {
        scope.launch {
            val next = SessionStore.snapshot(context)
            if (next != null) com.grapsee.grapmail.logic.PushSync.registerAsync(context)
            // Round 8 — B: with no account left signed in, a remembered one
            // greets the person by name (welcome-back / chooser) instead.
            val target = if (next != null) Routes.HOME else signedOutRoute(context, emptyDestination)
            nav.navigate(target) {
                popUpTo(0) { inclusive = true }
            }
        }
    }

    /**
     * Round 8 — B: [removeFromDevice] is the sign-out sheet's "Also remove
     * from this device" (§2.4). The session goes first — which marks the
     * remembered record `signed_out` — then, when ticked, the record and its
     * photo go too, before the next screen decides whether to greet anyone.
     */
    fun signOutOfMailbox(removeFromDevice: Boolean = false, address: String? = null, sessionId: String? = null) {
        val context = nav.context.applicationContext
        leaveSignedInState(sessionId) {
            scope.launch {
                if (removeFromDevice && address != null) {
                    try {
                        com.grapsee.grapmail.data.RememberedAccounts.forget(context, address)
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // Best-effort: the sign-out itself has already happened.
                    }
                }
                showRemainingAccount(context, Routes.WELCOME)
            }
        }
    }

    // Round 8 — B: every sign-out control (drawer, account sheet, settings, the
    // Security Center's "Sign out" on this device) asks first, with the
    // "Also remove from this device" choice (SignOutConfirmDialog). With the
    // feature off it signs out at once, as before.
    var signOutAsk by remember { mutableStateOf<Pair<String, String>?>(null) }
    fun requestSignOut() {
        scope.launch {
            val active = SessionStore.snapshot(nav.context.applicationContext)
            if (active != null && com.grapsee.grapmail.data.RememberedAccounts.enabled()) {
                signOutAsk = active.id to active.address
            } else {
                signOutOfMailbox()
            }
        }
    }

    // A stored session opens the app signed-in as soon as the encrypted local
    // record is available. Token rotation is deliberately NOT part of deciding
    // whether the navigation graph may exist: the access token is one hour,
    // while the refresh token is thirty days, and awaiting that network call
    // here kept the whole app behind the splash for up to the HTTP timeout.
    //
    // Home can render its disk mailbox snapshot immediately. Rotation continues
    // behind the first frame; concurrent API calls share SessionRefresh's
    // single-flight mutex, and a genuinely dead session still reaches the
    // existing bearer-401 collector below, which clears it and opens sign-in.
    var startDest by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        val ctx = nav.context.applicationContext
        val stored = SessionStore.snapshot(ctx)
        if (stored != null) {
            startDest = Routes.HOME
            // A session came back from disk: for the notification ask this is
            // the same moment as a completed sign-in — mail is already chosen.
            maybeAskNotifications()
        } else {
            // Round 8 — B (§2.1): a cold start with remembered, signed-out
            // accounts opens on welcome-back (or the chooser); otherwise the
            // welcome screen, as before.
            startDest = signedOutRoute(ctx, Routes.WELCOME)
        }
        if (stored != null && !stored.unexpired) {
            // A child task, not another await in the navigation gate: returning
            // from this effect lets Compose build Home immediately from disk.
            launch { com.grapsee.grapmail.data.SessionRefresh.refresh(ctx) }
        }
    }
    val dest = startDest ?: return

    // A regular icon launch is an Inbox request, not restoration of a
    // previously selected auxiliary screen. Do not require a network refresh
    // just to show cached mail, and never bypass the app lock.
    LaunchedEffect(launcherInbox, dest) {
        if (!launcherInbox) return@LaunchedEffect
        val ctx = nav.context.applicationContext
        if (SessionStore.snapshot(ctx) != null) {
            com.grapsee.grapmail.logic.AppLock.awaitOpen()
            if (SessionStore.snapshot(ctx) != null) {
                // A hard reset to HOME, not a pop. Tapping the app icon must
                // always land in the mailbox; a restored or parked Scheduled
                // stack must not survive underneath it. popUpTo(0) drops
                // everything, including a destination restored from the task.
                nav.navigate(Routes.HOME) {
                    popUpTo(0) { inclusive = true }
                    launchSingleTop = true
                }
                inboxRequest = true
            }
        } else if (runCatching { nav.getBackStackEntry(Routes.HOME) }.isSuccess) {
            nav.navigate(signedOutRoute(ctx, Routes.WELCOME)) { popUpTo(0) { inclusive = true } }
        }
        onLauncherInboxConsumed()
    }

    // The home-screen shortcut, once the graph actually has a start
    // destination. Signed in, it means the composer; signed out, it means
    // sign-in, because a blank composer that cannot send is a screen that
    // pretends. Consumed on the way out either way.
    LaunchedEffect(composeRequest, dest) {
        if (!composeRequest) return@LaunchedEffect
        val ctx = nav.context.applicationContext
        val stored = SessionStore.snapshot(ctx)
        val ready = stored?.unexpired == true ||
            (stored != null && com.grapsee.grapmail.data.SessionRefresh.refresh(ctx))
        if (ready) {
            onComposeRequestConsumed()
            nav.navigate(Routes.mailCompose("", "reply"))
        } else {
            // Keep the request pending. If this was a transient refresh failure,
            // sign-in can still recover; if the refresh token was rejected, the
            // sticky expiry path lands here too. In both cases [signedIn] consumes
            // the shortcut only after a fresh session exists.
            nav.navigate(Routes.SIGN_IN) { popUpTo(Routes.WELCOME) }
        }
    }

    // The widget's and the send-later notice's request, held the same way and
    // for the same reason: the scheduled list is account mail, and a screen
    // that cannot cancel is a screen that pretends.
    LaunchedEffect(openScheduled, dest) {
        if (!openScheduled) return@LaunchedEffect
        val ctx = nav.context.applicationContext
        val stored = SessionStore.snapshot(ctx)
        val ready = stored?.unexpired == true ||
            (stored != null && com.grapsee.grapmail.data.SessionRefresh.refresh(ctx))
        if (ready) {
            com.grapsee.grapmail.logic.AppLock.awaitOpen()
            if (SessionStore.snapshot(ctx) == null) {
                nav.navigate(Routes.SIGN_IN) { popUpTo(Routes.WELCOME) }
                return@LaunchedEffect
            }
            onOpenScheduledConsumed()
            openDeepLink(com.grapsee.grapmail.logic.DeepLinks.Link.Scheduled)
        } else {
            // Same contract as the shortcut: [signedIn] consumes the request
            // once a fresh session exists.
            nav.navigate(Routes.SIGN_IN) { popUpTo(Routes.WELCOME) }
        }
    }

    // The subscriptions shortcut parks here too: a board that cannot fetch
    // without a session should not pretend otherwise.
    LaunchedEffect(openSubscriptions, dest) {
        if (!openSubscriptions) return@LaunchedEffect
        val ctx = nav.context.applicationContext
        val stored = SessionStore.snapshot(ctx)
        val ready = stored?.unexpired == true ||
            (stored != null && com.grapsee.grapmail.data.SessionRefresh.refresh(ctx))
        if (ready) {
            onOpenSubscriptionsConsumed()
            nav.navigate(Routes.MAIL_SUBSCRIPTIONS)
        } else {
            nav.navigate(Routes.SIGN_IN) { popUpTo(Routes.WELCOME) }
        }
    }

    // The security alert's "Secure account" tap, consumed the same way as the
    // shortcuts: the hub reads live account state, so it needs a session —
    // signed out, the request stays pending and [signedIn] routes to the hub
    // once the person has proved the account is theirs.
    LaunchedEffect(openSecurity, dest) {
        if (!openSecurity) return@LaunchedEffect
        val ctx = nav.context.applicationContext
        val stored = SessionStore.snapshot(ctx)
        val ready = stored?.unexpired == true ||
            (stored != null && com.grapsee.grapmail.data.SessionRefresh.refresh(ctx))
        if (ready) {
            onOpenSecurityConsumed()
            nav.navigate(Routes.SECURITY) { launchSingleTop = true }
        } else {
            nav.navigate(Routes.SIGN_IN) { popUpTo(Routes.WELCOME) }
        }
    }

    // An official notification's screen request, held like the shortcuts: a
    // cold start may be signed out, in which case sign-in consumes it through
    // [signedIn] (openScreen stays set until the screen actually opens).
    LaunchedEffect(openScreen, dest) {
        val wire = openScreen ?: return@LaunchedEffect
        val ctx = nav.context.applicationContext
        val stored = SessionStore.snapshot(ctx)
        val ready = stored?.unexpired == true ||
            (stored != null && com.grapsee.grapmail.data.SessionRefresh.refresh(ctx))
        if (!ready) {
            nav.navigate(Routes.SIGN_IN) { popUpTo(Routes.WELCOME) }
            return@LaunchedEffect
        }
        com.grapsee.grapmail.logic.AppLock.awaitOpen()
        if (SessionStore.snapshot(ctx) == null) return@LaunchedEffect
        onOpenScreenConsumed()
        when (com.grapsee.grapmail.logic.notifications.NotificationScreen.fromWire(wire)) {
            com.grapsee.grapmail.logic.notifications.NotificationScreen.INBOX -> openDeepLink(com.grapsee.grapmail.logic.DeepLinks.Link.Inbox)
            com.grapsee.grapmail.logic.notifications.NotificationScreen.SCHEDULED -> openDeepLink(com.grapsee.grapmail.logic.DeepLinks.Link.Scheduled)
            com.grapsee.grapmail.logic.notifications.NotificationScreen.COMPOSE -> nav.navigate(Routes.mailCompose("", "reply"))
            com.grapsee.grapmail.logic.notifications.NotificationScreen.SUBSCRIPTIONS -> nav.navigate(Routes.MAIL_SUBSCRIPTIONS)
            com.grapsee.grapmail.logic.notifications.NotificationScreen.SECURITY -> nav.navigate(Routes.SECURITY) { launchSingleTop = true }
            com.grapsee.grapmail.logic.notifications.NotificationScreen.SETTINGS -> nav.navigate(Routes.MAIL_SETTINGS) { launchSingleTop = true }
            com.grapsee.grapmail.logic.notifications.NotificationScreen.ACCOUNT -> nav.navigate(Routes.ACCOUNT_PROFILE) { launchSingleTop = true }
            null -> Unit
        }
    }

    LaunchedEffect(notificationTarget, dest) {
        val target = notificationTarget ?: return@LaunchedEffect
        // Same door as a deep link: nothing behind a closed app lock moves --
        // not the account switch, not the reader. The tap stays parked until
        // the person has unlocked.
        com.grapsee.grapmail.logic.AppLock.awaitOpen()
        val context = nav.context.applicationContext
        val session = SessionStore.snapshot(context)
        if (session?.id != target.sessionId) {
            val owner = SessionStore.snapshotAll(context).firstOrNull { it.id == target.sessionId }
            if (owner == null || !SessionStore.switchTo(context, owner.address)) {
                onNotificationConsumed()
                return@LaunchedEffect
            }
            e2e.clearForSignOut()
            SecurityFlow.reset()
            nav.navigate(Routes.HOME) { popUpTo(Routes.HOME) { inclusive = true } }
        }
        when (target.action) {
            "open", "more", "reply" -> openMailTarget(target.threadId ?: target.messageId, target.threadId != null,
                target.messageId, more = target.action == "more", reply = target.action == "reply")
        }
        onNotificationConsumed()
    }

    // A tapped link (logic/DeepLinks.kt), consumed the way the shortcuts are:
    // signed out, it stays pending and [signedIn] opens it after sign-in; signed
    // in, it waits for the app lock's door before anything is fetched -- a
    // thread opened under the overlay would still load and mark itself read
    // for whoever is holding the phone. Consumed only when actually opened.
    LaunchedEffect(deepLink, dest) {
        val link = deepLink ?: return@LaunchedEffect
        if (link is com.grapsee.grapmail.logic.DeepLinks.Link.NativeSignIn) {
            com.grapsee.grapmail.logic.AppLock.awaitOpen()
            onDeepLinkConsumed()
            parkedNativeSignIn = null
            nativeSignInAccountsVersion++
            activeNativeSignIn = link.sessionId
            return@LaunchedEffect
        }
        val ctx = nav.context.applicationContext
        val stored = SessionStore.snapshot(ctx)
        val ready = stored?.unexpired == true ||
            (stored != null && com.grapsee.grapmail.data.SessionRefresh.refresh(ctx))
        if (!ready) {
            nav.navigate(Routes.SIGN_IN) { popUpTo(Routes.WELCOME) }
            return@LaunchedEffect
        }
        com.grapsee.grapmail.logic.AppLock.awaitOpen()
        onDeepLinkConsumed()
        openDeepLink(link)
    }

    // The device's feel of an action landing. The model publishes the result
    // (see `GMHaptics`) and it is played here, on the view Compose actually
    // owns, because `performHapticFeedback` needs one. The constants degrade
    // honestly: CONFIRM and REJECT are Android 11+, and below that the nearest
    // long-standing tap is used rather than nothing — the event happened, and
    // a device that cannot play it should stay quiet rather than play a lie.
    val hapticView = androidx.compose.ui.platform.LocalView.current
    LaunchedEffect(Unit) {
        com.grapsee.grapmail.logic.GMHaptics.events.collect { event ->
            val constant = when (event) {
                com.grapsee.grapmail.logic.GMHaptics.Event.Filing ->
                    android.view.HapticFeedbackConstants.KEYBOARD_TAP
                com.grapsee.grapmail.logic.GMHaptics.Event.Marking ->
                    android.view.HapticFeedbackConstants.VIRTUAL_KEY
                com.grapsee.grapmail.logic.GMHaptics.Event.Success ->
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R)
                        android.view.HapticFeedbackConstants.CONFIRM
                    else android.view.HapticFeedbackConstants.KEYBOARD_TAP
                com.grapsee.grapmail.logic.GMHaptics.Event.Failure ->
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R)
                        android.view.HapticFeedbackConstants.REJECT
                    else android.view.HapticFeedbackConstants.LONG_PRESS
            }
            // Asked of the view once, and the view's own answer reported.
            // `performHapticFeedback` returns false when there is no actuator
            // to play on, so the line ties the model's event to what the view
            // actually did with it — and calling it twice to print that answer
            // would be two vibrations for one action, which is the kind of
            // "observability" that changes the thing it observes.
            //
            // CI greps this tag: a haptic that only exists in a source file is
            // not observable any other way, because no screenshot can show a
            // vibration and no emulator has a motor.
            val accepted = hapticView.performHapticFeedback(constant)
            android.util.Log.i(
                com.grapsee.grapmail.logic.GMHaptics.LOG_TAG,
                "played $event constant=$constant accepted=$accepted",
            )
        }
    }

    // A dead token is discovered by the server, never by us: the stored copy
    // still looks valid, so hasValidSession keeps saying yes while every screen
    // fails to load. The API interceptor raises this on an authenticated 401;
    // dropping the session and landing on sign-in here is the only way back in
    // that does not require reinstalling the app.
    LaunchedEffect(Unit) {
        SessionEvents.expired.collect { rejectedToken ->
            // The activity-scoped E2E view model outlives the nav graph: a
            // dead token must drop the unlocked private halves exactly like
            // a deliberate sign-out, or the next account inherits them.
            val context = nav.context.applicationContext
            if (SessionStore.snapshot(context)?.token == rejectedToken &&
                SessionStore.clearIfToken(context, rejectedToken)) {
                e2e.clearForSignOut()
                SecurityFlow.reset()
                // The bearer is dead, so the backend unregister has nothing to
                // authenticate with; the local push record goes, and the next
                // sign-in re-registers the same device token.
                com.grapsee.grapmail.logic.PushSync.forget(nav.context.applicationContext)
                showRemainingAccount(context, Routes.SIGN_IN)
            }
            // The flow replays its one pending signal to a fresh subscriber;
            // we have just acted on it, so take it out of the cache — the
            // next subscribe (a recomposition, a config change) must not
            // re-fire an expiry that is already answered.
            SessionEvents.resetExpired()
        }
    }

    fun startRegistration() {
        vm.update { SignUpViewModel.UiState() }
        nav.navigate(Routes.STEP_NAME)
    }

    // The real auto sign-in the website performs the moment the account
    // exists: same endpoint, same session storage. The result is reported to the
    // caller because a failure here must NOT walk the person into screens that
    // assume a token — every one of them would answer "sign in again" on a
    // session that was never written.
    fun autoSignIn(address: String, name: String, then: (Boolean) -> Unit) {
        scope.launch(Dispatchers.Main) {
            var signedIn = false
            // The freshly-created credential can take a beat to become usable,
            // so retry with a short backoff before giving up. iOS does the same
            // (SignUpModel): without it the wizard strands a new user on the
            // sign-in screen instead of the created -> onboarding flow the
            // design shows, and the CI walk loses those screens.
            val password = vm.state.value.password
            for (attempt in 0 until 4) {
                if (attempt > 0) { kotlinx.coroutines.delay(1_200) }
                try {
                    val resp = Api.signIn(address, password)
                    val token = resp.sessionToken ?: resp.accessToken ?: resp.token
                    if (token != null) {
                        SessionStore.save(
                            nav.context.applicationContext,
                            token, resp.refreshToken, address, name, resp.expiresAtMillis,
                        )
                        com.grapsee.grapmail.logic.PushSync.registerAsync(nav.context.applicationContext)
                        // The same device-key enrollment every other completed
                        // sign-in runs (signedIn): best-effort, asynchronous.
                        com.grapsee.grapmail.security.TrustedDeviceManager.enrollAfterSignInAsync(nav.context.applicationContext)
                        // The account exists and its password just signed in:
                        // offer it to the password manager. Fire-and-forget.
                        com.grapsee.grapmail.security.PasswordCredentials.offerToSave(nav.context, address, password)
                        signedIn = true
                        break
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // The account exists; the next attempt, or signing in by
                    // hand, is the fallback.
                }
            }
            then(signedIn)
        }
    }

    // Test-only entry for the screens that exist only AFTER a write the CI walk
    // must not perform: signing out everywhere ends the session the restore leg
    // proves, and a password change breaks the sign-in leg. The walk starts the
    // activity with `--es gmSnapshot <name>` and this renders that one screen,
    // offline, with closures that do nothing. No real launch carries the extra.
    val snapshot = hostActivity?.intent?.getStringExtra("gmSnapshot")
    if (snapshot != null) {
        // The onboarding pages are reachable in the real flow only after a
        // signup write, so the walk opens them here: `onboarding-1` ..
        // `onboarding-5`, one scene each, with the real pager state.
        if (snapshot.startsWith("onboarding-")) {
            val scene = snapshot.removePrefix("onboarding-").toIntOrNull() ?: 1
            // Test-only: the render gate presets a system palette and expects
            // the artwork recoloured to it. The shipped theme follows the
            // wallpaper only when the person opts in (match-wallpaper), so a
            // fresh install would pass brand blue and the recolour would be
            // a no-op. Force dynamic colour for the snapshot host only.
            //
            // Also snapshot-only: whole-document draw. Evidence (run
            // 53105851935): the scene script renders (probe: draw calls,
            // caption in DOM, canvas sized) yet no composited page ever
            // reaches the window buffer - SurfaceFlinger shows no WebView
            // overlay layer, screencap and screenrecord agree, and a software
            // view layer (465d0f0, reverted) changed nothing. The page
            // presents to the framework as one GPU texture sampled by the
            // draw functor; that sampling path is what never presents on the
            // CI emulator. enableSlowWholeDocumentDraw makes the WebView
            // rasterise the whole document itself instead, bypassing the
            // functor texture. Called here, before the scene's WebView is
            // created and only on the gmSnapshot path; real launches never
            // carry the extra and keep the hardware path.
            // enableSlowWholeDocumentDraw() was tried here and did not make
            // the WebView reach screencap on the emulator; the welcome hero
            // (same BundledAnimation, never calls it) captures fine on the same
            // emulator family, so the call is removed while the 2D fallback is
            // what should now present.
            GrapMailTheme(dynamicColor = true) {
                OnboardingScreen(onFinish = {}, initialScene = scene - 1)
            }
            return
        }
        if (snapshot.startsWith("mail-") || snapshot.startsWith("account-") ||
            snapshot.startsWith("e2e-")) MailSnapshotScreen(snapshot)
        else SecuritySnapshotScreen(snapshot)
        return
    }

    // System Back on the mailbox home must not pop it. The home is the whole
    // stack while a session is alive, so popping it leaves an empty back stack and
    // the welcome screen renders underneath — telling a person who is still signed
    // in, with their mail one tap away, to create an account. The CI walk found
    // this by pressing Back to close a sheet that was already shut; anyone finds
    // it by pressing Back once from the inbox. It now does what it does in every
    // other mail app on Android: sends the app to the background, leaving the
    // session and the stack exactly as they were.
    val backStack by nav.currentBackStackEntryAsState()
    val onHome = backStack?.destination?.route == Routes.HOME ||
        (backStack == null && dest == Routes.HOME)
    val activityLifecycle = LocalLifecycleOwner.current.lifecycle
    BackHandler(enabled = onHome) { hostActivity?.moveTaskToBack(true) }

    // Reader-route helpers for the per-destination transitions below. They
    // read [mailOpen] when a transition starts, so a thread opened from a
    // notification or a deep link (holder cleared) keeps the plain slide.
    fun isThreadRoute(entry: androidx.navigation.NavBackStackEntry) =
        entry.destination.route == Routes.MAIL_THREAD
    fun opensFromRow(entry: androidx.navigation.NavBackStackEntry) = isThreadRoute(entry) &&
        mailOpen.opensFromRow(entry.arguments?.getString("id")?.let(android.net.Uri::decode))

    // The list's tap on a phone. The row is named first, so it -- and only it --
    // carries the shared-bounds modifier; navigation waits two frames so that
    // row has been composed and placed with the modifier before the reader
    // appears (otherwise the transition can start with no source bounds).
    fun openFromRow(threadId: String, isThread: Boolean, rowId: String) {
        if (mailOpen.navigating) return
        val route = Routes.mailThread(threadId, isThread, focus = rowId.takeIf { isThread })
        if (mailOpen.reducedMotion) {
            mailOpen.clear()
            nav.navigate(route)
            return
        }
        mailOpen.fromRow(threadId, rowId)
        mailOpen.navigating = true
        scope.launch {
            try {
                androidx.compose.runtime.withFrameNanos { }
                androidx.compose.runtime.withFrameNanos { }
                nav.navigate(route)
            } finally {
                mailOpen.navigating = false
            }
        }
    }

    // One SharedTransitionLayout around the whole graph, at every width: it is
    // what lets the phone's list row and reader share bounds across two
    // destinations. Wrapping it only on compact widths would rebuild the
    // NavHost (and lose the back stack) on every fold / unfold; on medium and
    // wider windows nothing inside asks for a shared element, so it is inert.
    // Round 8: welcome-back, the account chooser and the Security Center draw
    // their own tablet layouts (two panes / two columns, §2.2, §2.6, §3.1), so
    // they get the window's width like the mailbox home does.
    val currentRoute = backStack?.destination?.route ?: dest
    val ownsWidth = onHome || currentRoute == Routes.ACCOUNT_HUB || currentRoute == Routes.WELCOME_BACK ||
        currentRoute == Routes.ACCOUNT_CHOOSER || currentRoute == Routes.SEC_CENTER
    SharedTransitionLayout {
    CompositionLocalProvider(
        LocalMailSharedScope provides this,
        // Round 8 — C: what the mailbox's safety slot opens (null: feature off).
        com.grapsee.grapmail.ui.screens.security.LocalSecurityCenterLinks provides securityLinks,
    ) {
    NavHost(
        navController = nav,
        startDestination = dest,
        modifier = Modifier.widthIn(max = if (ownsWidth) Dp.Unspecified else 520.dp),
        // The design's motion contract: 320ms slide + fade between wizard
        // steps (forward slides in from the right, back from the left).
        enterTransition = { navEnter() },
        exitTransition = { navExit() },
        popEnterTransition = { navPopEnter() },
        popExitTransition = { navPopExit() },
    ) {
        composable(Routes.WELCOME) {
            WelcomeScreen(
                onCreateAccount = { startRegistration() },
                onSignIn = { nav.navigate(Routes.SIGN_IN) },
                onLegal = { nav.navigate(Routes.legal(it)) },
            )
        }
        composable(Routes.LEGAL_TERMS) {
            GrapMailLegalScreen(GrapMailLegalDocument.Terms, onBack = { nav.popBackStack() })
        }
        composable(Routes.LEGAL_PRIVACY) {
            GrapMailLegalScreen(GrapMailLegalDocument.Privacy, onBack = { nav.popBackStack() })
        }
        composable(Routes.SIGN_IN) {
            SignInScreen(
                flow = flow,
                onSignedIn = { signedIn(it) },
                onBack = { nav.popBackStack() },
                onSignUp = { startRegistration() },
                onForgotPassword = { nav.navigate(Routes.FORGOT_PASSWORD) },
                onNeedSecondFactor = { nav.navigate(Routes.TWO_FACTOR) },
                // Round 8 — B: a remembered, signed-out account takes over
                // before the form is drawn (§2.1); none, and the form stays.
                onRememberedAccount = { entry ->
                    val target = when (entry) {
                        is com.grapsee.grapmail.data.RememberedAccounts.Entry.One -> {
                            flow.openWelcomeBack(entry.address)
                            Routes.WELCOME_BACK
                        }
                        com.grapsee.grapmail.data.RememberedAccounts.Entry.Chooser -> {
                            flow.openWelcomeBack(null)
                            Routes.ACCOUNT_CHOOSER
                        }
                        com.grapsee.grapmail.data.RememberedAccounts.Entry.None -> null
                    }
                    if (target != null) {
                        nav.navigate(target) {
                            popUpTo(Routes.SIGN_IN) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                },
            )
        }
        // ── Round 8 — B: welcome-back sign-in (docs/design/round8-spec.md §2) ──
        composable(Routes.WELCOME_BACK) {
            com.grapsee.grapmail.ui.screens.account.WelcomeBackScreen(
                flow = flow,
                onSignedIn = { signedIn(it) },
                onNeedSecondFactor = { nav.navigate(Routes.TWO_FACTOR) },
                onForgotPassword = { nav.navigate(Routes.FORGOT_PASSWORD) },
                onUseAnotherAccount = { standardSignIn() },
                onStandardSignIn = { standardSignIn() },
                onChooseAccount = {
                    nav.navigate(Routes.ACCOUNT_CHOOSER) { popUpTo(Routes.WELCOME_BACK) { inclusive = true } }
                },
            )
        }
        composable(Routes.ACCOUNT_CHOOSER) {
            com.grapsee.grapmail.ui.screens.account.AccountChooserScreen(
                flow = flow,
                onSignedIn = { signedIn(it) },
                onNeedSecondFactor = { nav.navigate(Routes.TWO_FACTOR) },
                onForgotPassword = { nav.navigate(Routes.FORGOT_PASSWORD) },
                onUseAnotherAccount = { standardSignIn() },
                onStandardSignIn = { standardSignIn() },
            )
        }
        composable(Routes.TWO_FACTOR) {
            TwoFactorScreen(
                flow = flow,
                onSignedIn = { signedIn(it) },
                onBack = { nav.popBackStack() },
                onBackToSignIn = { backToSignIn() },
                onUseBackupCode = { nav.navigate(Routes.BACKUP_CODE) },
            )
        }
        composable(Routes.BACKUP_CODE) {
            BackupCodeScreen(
                flow = flow,
                onSignedIn = { signedIn(it) },
                onBack = { nav.popBackStack() },
                onTryAnotherMethod = { nav.popBackStack() },
                onBackToSignIn = { backToSignIn() },
            )
        }
        composable(Routes.FORGOT_PASSWORD) {
            ForgotPasswordScreen(
                flow = flow,
                onBack = { nav.popBackStack() },
                onCodeSent = { nav.navigate(Routes.RECOVERY_CODE) },
                onNeedsManualReview = { nav.navigate(Routes.RECOVERY_PENDING) },
                onFindAddress = { nav.navigate(Routes.FIND_ADDRESS) },
                onSupport = { openSupport() },
                onTrustedDeviceVerified = { nav.navigate(Routes.NEW_PASSWORD) },
            )
        }
        composable(Routes.RECOVERY_CODE) {
            RecoveryCodeScreen(
                flow = flow,
                onBack = { nav.popBackStack() },
                onContinue = { nav.navigate(Routes.NEW_PASSWORD) },
                onBackToSignIn = { backToSignIn() },
            )
        }
        composable(Routes.NEW_PASSWORD) {
            NewPasswordScreen(
                flow = flow,
                onBack = { nav.popBackStack() },
                onBackToCode = { nav.popBackStack() },
                onReset = { address ->
                    flow.update { copy(resetAddress = address ?: identifier) }
                    // The recovery stack is spent once the password changes: a
                    // back gesture must not land on a code screen whose
                    // challenge was already consumed by the reset.
                    nav.navigate(Routes.RESET_DONE) { popUpTo(Routes.FORGOT_PASSWORD) { inclusive = true } }
                },
            )
        }
        composable(Routes.RESET_DONE) {
            ResetDoneScreen(
                onBackToSignIn = {
                    val s = flow.state.value
                    flow.update { copy(prefillIdentifier = s.resetAddress ?: s.identifier) }
                    backToSignIn()
                },
            )
        }
        composable(Routes.RECOVERY_PENDING) {
            RecoveryPendingScreen(
                flow = flow,
                onBackToSignIn = { backToSignIn() },
                onSupport = { openSupport() },
            )
        }
        composable(Routes.FIND_ADDRESS) {
            FindAddressScreen(
                flow = flow,
                onBack = { nav.popBackStack() },
                onFound = { nav.navigate(Routes.ADDRESS_FOUND) },
                onSupport = { openSupport() },
            )
        }
        composable(Routes.ADDRESS_FOUND) {
            AddressFoundScreen(
                flow = flow,
                onBackToSignIn = { address ->
                    flow.update { copy(prefillIdentifier = address ?: foundAddressFull) }
                    backToSignIn()
                },
            )
        }
        composable(Routes.PHONE_VERIFY) {
            PhoneVerificationScreen(
                flow = flow,
                onBack = { nav.popBackStack() },
                onVerified = { nav.navigate(Routes.PHONE_VERIFIED) { popUpTo(Routes.PHONE_VERIFY) { inclusive = true } } },
            )
        }
        composable(Routes.PHONE_VERIFIED) {
            PhoneVerifiedScreen(
                flow = flow,
                onGoToSecurity = { nav.navigate(Routes.SECURITY) { popUpTo(Routes.HOME) } },
                onBackHome = { nav.popBackStack(Routes.HOME, false) },
            )
        }
        composable(Routes.SECURITY) {
            AccountSecurityScreen(
                onBack = { nav.popBackStack() },
                onTwoFactor = { nav.navigate(Routes.SEC_2FA_ENABLE) },
                onDisableTwoFactor = { nav.navigate(Routes.SEC_2FA_OFF) },
                onPhone = { nav.navigate(Routes.PHONE_VERIFY) },
                onRecoveryEmail = { nav.navigate(Routes.RECOVERY_EMAIL) },
                onSessions = { nav.navigate(Routes.SEC_SESSIONS) },
                onActivity = { nav.navigate(Routes.SEC_ACTIVITY) },
                // Round 8 — C (§3, §7.4): the devices entry opens the Device &
                // Security Center; the hardware-key screen stays one tap away
                // inside it (its "device keys" link), and Sessions / Activity
                // keep their own rows here so every older screen stays reachable.
                onTrustedDevices = {
                    nav.navigate(if (securityCenterOn) Routes.SEC_CENTER else Routes.SEC_DEVICES)
                },
                onPasskeys = { nav.navigate(Routes.SEC_PASSKEYS) },
                onAuthenticatorApp = { nav.navigate(Routes.SEC_AUTHENTICATOR) },
                onAppPasswords = { nav.navigate(Routes.SEC_APP_PASSWORDS) },
                onRecoveryCodes = { nav.navigate(Routes.SEC_RECOVERY_CODES) },
                onNotificationPrefs = { nav.navigate(Routes.MAIL_NOTIFY_PREFS) },
                onBackupCodes = { nav.navigate(Routes.SEC_BACKUP) },
                onPassword = { nav.navigate(Routes.SEC_PASSWORD) },
                onSignOutAll = { nav.navigate(Routes.SEC_SIGNOUT_ALL) },
                onDeleteAccount = { nav.navigate(Routes.SEC_DELETE_ACCOUNT) },
                onSupport = { openSupport() },
                // Round 8 — C (§4.3 A): the safety-score header and the
                // "Devices & security" row at the top of the hub.
                onSecurityCenter = if (securityCenterOn) ({ nav.navigate(Routes.SEC_CENTER) }) else null,
                onSafetyAction = { openSafetyAction(it) },
            )
        }
        // ── Round 8 — C: Device & Security Center (docs/design/round8-spec.md §3–4) ──
        composable(Routes.SEC_CENTER) {
            com.grapsee.grapmail.ui.screens.security.SecurityCenterScreen(
                onBack = { nav.popBackStack() },
                onAction = { openSafetyAction(it) },
                onNotMeSecured = { outcome -> nav.navigate(Routes.notMeDone(outcome.deviceLabel)) },
                onSignOutThisDevice = { requestSignOut() },
                onChangePassword = { nav.navigate(Routes.SEC_PASSWORD_REQUIRED) { launchSingleTop = true } },
                onDeviceKeys = { nav.navigate(Routes.SEC_DEVICES) },
            )
        }
        composable(Routes.SEC_NOT_ME_DONE) { entry ->
            val device = entry.arguments?.getString("device")?.let(android.net.Uri::decode) ?: ""
            com.grapsee.grapmail.ui.screens.security.NotMeSecuredScreen(
                deviceLabel = device,
                onChangePassword = {
                    nav.navigate(Routes.SEC_PASSWORD_REQUIRED) { popUpTo(Routes.SEC_NOT_ME_DONE) { inclusive = true } }
                },
                onClose = {
                    if (!nav.popBackStack(Routes.SEC_CENTER, false)) nav.popBackStack()
                },
            )
        }
        composable(Routes.SEC_PASSWORD_REQUIRED) {
            com.grapsee.grapmail.ui.screens.security.RequiredChangePasswordScreen(
                onLeave = { nav.popBackStack() },
                onForgot = { nav.navigate(Routes.FORGOT_PASSWORD) },
                onChanged = {
                    nav.navigate(Routes.SEC_RECOVERY_REVIEW) { popUpTo(Routes.SEC_PASSWORD_REQUIRED) { inclusive = true } }
                },
            )
        }
        composable(Routes.SEC_RECOVERY_REVIEW) {
            com.grapsee.grapmail.ui.screens.security.RecoveryReviewScreen(
                onAction = { openSafetyAction(it) },
                onDone = {
                    // Back to the Security Center, which refetches on resume.
                    nav.navigate(Routes.SEC_CENTER) {
                        launchSingleTop = true
                        popUpTo(Routes.SEC_CENTER)
                    }
                },
            )
        }
        composable(Routes.SEC_DEVICES) {
            com.grapsee.grapmail.ui.screens.security.TrustedDevicesScreen(
                onBack = { nav.popBackStack() },
            )
        }
        composable(Routes.SEC_PASSKEYS) {
            com.grapsee.grapmail.ui.screens.security.PasskeysScreen(
                onBack = { nav.popBackStack() },
            )
        }
        composable(Routes.SEC_AUTHENTICATOR) {
            com.grapsee.grapmail.ui.screens.security.AuthenticatorAppScreen(
                onBack = { nav.popBackStack() },
            )
        }
        composable(Routes.SEC_APP_PASSWORDS) {
            com.grapsee.grapmail.ui.screens.security.AppPasswordsScreen(
                onBack = { nav.popBackStack() },
            )
        }
        composable(Routes.SEC_RECOVERY_CODES) {
            com.grapsee.grapmail.ui.screens.security.RecoveryCodesScreen(
                onBack = { nav.popBackStack() },
            )
        }
        composable(Routes.MAIL_NOTIFY_PREFS) {
            com.grapsee.grapmail.ui.screens.security.NotificationPrefsScreen(
                onBack = { nav.popBackStack() },
            )
        }
        composable(Routes.SEC_2FA_ENABLE) {
            TwoFactorEnableScreen(
                onBack = { nav.popBackStack() },
                onContinue = { nav.navigate(Routes.SEC_CONFIRM_PASSWORD) },
            )
        }
        composable(Routes.SEC_CONFIRM_PASSWORD) {
            ConfirmPasswordScreen(
                onBack = { nav.popBackStack() },
                onForgot = { nav.navigate(Routes.FORGOT_PASSWORD) },
                onVerified = { nav.navigate(Routes.SEC_VERIFY_PHONE) },
            )
        }
        composable(Routes.SEC_VERIFY_PHONE) {
            // Sign-in codes go to the verified recovery email, so the enable flow
            // confirms a code sent there (the route name is kept so existing
            // links into the flow still land here).
            TwoFactorEmailScreen(
                onBack = { nav.popBackStack() },
                onAddRecoveryEmail = { nav.navigate(Routes.RECOVERY_EMAIL) },
                onVerified = { nav.navigate(Routes.SEC_2FA_ON) },
            )
        }
        composable(Routes.SEC_2FA_ON) {
            TwoFactorEnabledScreen(
                onContinue = { nav.navigate(Routes.SECURITY) { popUpTo(Routes.SECURITY) { inclusive = true } } },
                onBackHome = { nav.navigate(Routes.SECURITY) { popUpTo(Routes.SECURITY) { inclusive = true } } },
            )
        }
        composable(Routes.SEC_2FA_OFF) {
            DisableTwoFactorScreen(
                onBack = { nav.popBackStack() },
                onDisabled = { nav.navigate(Routes.SEC_2FA_OFF_DONE) },
            )
        }
        composable(Routes.SEC_2FA_OFF_DONE) {
            TwoFactorDisabledScreen(
                onDone = { nav.navigate(Routes.SECURITY) { popUpTo(Routes.SECURITY) { inclusive = true } } },
                onSecureNow = { nav.navigate(Routes.SEC_2FA_ENABLE) },
            )
        }
        composable(Routes.SEC_BACKUP) {
            GenerateBackupCodesScreen(
                onBack = { nav.popBackStack() },
                onGenerated = { codes ->
                    SecurityFlow.backupCodes = codes
                    nav.navigate(Routes.SEC_BACKUP_SAVED)
                },
            )
        }
        composable(Routes.SEC_BACKUP_SAVED) {
            BackupCodesSavedScreen(
                codes = SecurityFlow.backupCodes,
                onDone = { nav.navigate(Routes.SECURITY) { popUpTo(Routes.SECURITY) { inclusive = true } } },
            )
        }
        composable(Routes.SEC_PASSWORD) {
            ChangePasswordScreen(
                afterSuspicious = false,
                onBack = { nav.popBackStack() },
                onForgot = { nav.navigate(Routes.FORGOT_PASSWORD) },
                onChanged = { nav.navigate(Routes.SEC_PASSWORD_DONE) },
            )
        }
        composable(Routes.SEC_PASSWORD_DONE) {
            PasswordChangedScreen(
                updated = false,
                onDone = { nav.navigate(Routes.SECURITY) { popUpTo(Routes.SECURITY) { inclusive = true } } },
                onSupport = { openSupport() },
            )
        }
        composable(Routes.SEC_PASSWORD_AFTER) {
            ChangePasswordScreen(
                afterSuspicious = true,
                onBack = { nav.popBackStack() },
                onForgot = { nav.navigate(Routes.FORGOT_PASSWORD) },
                onChanged = { nav.navigate(Routes.SEC_PASSWORD_UPDATED) },
            )
        }
        composable(Routes.SEC_PASSWORD_UPDATED) {
            PasswordChangedScreen(
                updated = true,
                onDone = { nav.navigate(Routes.SECURITY) { popUpTo(Routes.SECURITY) { inclusive = true } } },
                onSupport = { openSupport() },
            )
        }
        composable(Routes.SEC_SIGNOUT_ALL) {
            SignOutAllDevicesScreen(
                onBack = { nav.popBackStack() },
                onDone = { nav.navigate(Routes.SEC_SIGNOUT_ALL_DONE) },
            )
        }
        composable(Routes.SEC_DELETE_ACCOUNT) {
            com.grapsee.grapmail.ui.screens.security.DeleteAccountScreen(
                onBack = { nav.popBackStack() },
                onDeleted = {
                    // The server confirmed the deletion; the same teardown a
                    // sign-out runs, because everything the device still holds
                    // for this account is now material about an account that
                    // no longer exists.
                    // Round 8 — B (§2.4 clearing rule 3): a deleted account is
                    // not remembered either. Forgotten after the session is
                    // cleared, so the sign-out's own "signed_out" mark cannot
                    // write the record back.
                    val context = nav.context.applicationContext
                    scope.launch {
                        val deleted = SessionStore.snapshot(context)?.address
                        leaveSignedInState {
                            if (deleted != null) {
                                scope.launch {
                                    runCatching { com.grapsee.grapmail.data.RememberedAccounts.forget(context, deleted) }
                                }
                            }
                        }
                        nav.navigate(Routes.WELCOME) { popUpTo(0) { inclusive = true } }
                    }
                },
            )
        }
        composable(Routes.SEC_SIGNOUT_ALL_DONE) {
            SignedOutAllDevicesScreen(
                onDone = { nav.navigate(Routes.SECURITY) { popUpTo(Routes.SECURITY) { inclusive = true } } },
            )
        }
        composable(Routes.SEC_SESSIONS) {
            ManageSessionsScreen(
                onBack = { nav.popBackStack() },
                onRevoke = { id, device -> nav.navigate(Routes.revoke(id, device)) },
                onRevokeAlert = { id, device -> nav.navigate(Routes.revokeFromAlert(id, device)) },
                onSignOutAll = { nav.navigate(Routes.SEC_SIGNOUT_ALL) },
            )
        }
        composable(Routes.SEC_REVOKE) { entry ->
            val id = entry.arguments?.getString("id")?.let(android.net.Uri::decode) ?: ""
            val device = entry.arguments?.getString("device")?.let(android.net.Uri::decode) ?: ""
            RevokeSessionScreen(
                sessionId = id,
                device = device,
                onBack = { nav.popBackStack() },
                onRevoke = { label ->
                    nav.navigate(Routes.revoked(label)) { popUpTo(Routes.SEC_SESSIONS) }
                },
            )
        }
        composable(Routes.SEC_REVOKED) { entry ->
            val device = entry.arguments?.getString("device")?.let(android.net.Uri::decode) ?: ""
            SessionRevokedScreen(
                device = device,
                onDone = { nav.navigate(Routes.SECURITY) { popUpTo(Routes.SECURITY) { inclusive = true } } },
            )
        }
        composable(Routes.SEC_REVOKE_ALERT) { entry ->
            val id = entry.arguments?.getString("id")?.let(android.net.Uri::decode) ?: ""
            val device = entry.arguments?.getString("device")?.let(android.net.Uri::decode) ?: ""
            ConfirmSessionRevocationScreen(
                sessionId = id,
                device = device,
                onBack = { nav.popBackStack() },
                onRevoke = { label ->
                    nav.navigate(Routes.revokedFromAlert(label)) { popUpTo(Routes.SEC_SESSIONS) }
                },
            )
        }
        composable(Routes.SEC_REVOKED_ALERT) { entry ->
            val device = entry.arguments?.getString("device")?.let(android.net.Uri::decode) ?: ""
            SessionRevokedSuspiciousScreen(
                device = device,
                onDone = { nav.navigate(Routes.SECURITY) { popUpTo(Routes.SECURITY) { inclusive = true } } },
            )
        }
        composable(Routes.SEC_ACTIVITY) {
            SecurityActivityScreen(
                onBack = { nav.popBackStack() },
                onOpenAlert = { nav.navigate(Routes.SEC_ALERT) },
                onOpenSessions = { nav.navigate(Routes.SEC_SESSIONS) },
            )
        }
        composable(Routes.SEC_ALERT) {
            SuspiciousSignInAlertScreen(
                onBack = { nav.popBackStack() },
                onSecure = { nav.navigate(Routes.SEC_SECURE) },
                onThisWasMe = { nav.popBackStack() },
            )
        }
        composable(Routes.SEC_SECURE) {
            SecureMyAccountScreen(
                onBack = { nav.popBackStack() },
                onChangePassword = { nav.navigate(Routes.SEC_PASSWORD_AFTER) },
                onBackToActivity = { nav.navigate(Routes.SEC_ACTIVITY) { popUpTo(Routes.SEC_ACTIVITY) } },
            )
        }
        composable(Routes.STEP_NAME) {
            NameStepScreen(
                vm = vm,
                onBack = { nav.popBackStack() },
                onSignIn = { nav.navigate(Routes.SIGN_IN) },
                onNext = {
                    vm.update { copy(step = 2) }
                    nav.navigate(Routes.STEP_INFO)
                },
            )
        }
        composable(Routes.STEP_INFO) {
            BasicInfoStepScreen(
                vm = vm,
                onBack = { nav.popBackStack() },
                onSignIn = { nav.navigate(Routes.SIGN_IN) },
                onNext = {
                    vm.update { copy(step = 3) }
                    nav.navigate(Routes.STEP_ADDRESS)
                },
            )
        }
        composable(Routes.STEP_ADDRESS) {
            AddressStepScreen(
                vm = vm,
                onBack = { nav.popBackStack() },
                onSignIn = { nav.navigate(Routes.SIGN_IN) },
                onNext = {
                    vm.update { copy(step = 4) }
                    nav.navigate(Routes.STEP_PASSWORD)
                },
            )
        }
        composable(Routes.STEP_PASSWORD) {
            PasswordStepScreen(
                vm = vm,
                onBack = { nav.popBackStack() },
                onSignIn = { nav.navigate(Routes.SIGN_IN) },
                onNext = {
                    vm.update { copy(step = 5) }
                    // Human verification moved BEFORE the Terms/create step
                    // (2026-11-18): the register call consumes the server-issued
                    // verificationId, so the challenge must be solved first.
                    nav.navigate(Routes.HUMAN_VERIFY)
                },
            )
        }
        composable(Routes.STEP_TERMS) {
            TermsStepScreen(
                vm = vm,
                onLegal = { nav.navigate(Routes.legal(it)) },
                onBack = { nav.popBackStack() },
                onSignIn = { nav.navigate(Routes.SIGN_IN) },
                onCreated = { address, name ->
                    autoSignIn(address, name) { signedIn ->
                        if (signedIn) {
                            // Account created and signed in. The optional
                            // recovery-email step comes next: GrapMail resets
                            // passwords by email only, so this is the moment to
                            // ask. Skipping is fine; Account Security keeps
                            // reminding until an address is verified.
                            // The previous mailbox no longer owns the active session.
                            e2e.clearForSignOut()
                            com.grapsee.grapmail.ui.screens.security.SecurityFlow.reset()
                            nav.navigate(Routes.recoveryEmailSignup(address, name)) {
                                popUpTo(0) { inclusive = true }
                            }
                        } else {
                            // Account exists, session does not. Land on sign-in with
                            // the address filled in rather than in a flow that has no
                            // token to use.
                            flow.update { copy(prefillIdentifier = address) }
                            nav.navigate(Routes.SIGN_IN) { popUpTo(Routes.STEP_NAME) { inclusive = true } }
                        }
                    }
                },
            )
        }
        composable(Routes.RECOVERY_EMAIL_SIGNUP) { entry ->
            val address = entry.arguments?.getString("address")?.let(android.net.Uri::decode) ?: ""
            val name = entry.arguments?.getString("name")?.let(android.net.Uri::decode) ?: ""
            val finish = {
                if (com.grapsee.grapmail.ui.screens.OnboardingGate.isDone(nav.context)) {
                    nav.navigate(Routes.HOME) { popUpTo(0) { inclusive = true } }
                } else {
                    nav.navigate(Routes.onboarding(address, name)) { popUpTo(Routes.RECOVERY_EMAIL_SIGNUP) { inclusive = true } }
                }
            }
            RecoveryEmailScreen(
                onBack = null,
                onDone = finish,
                onSkip = finish,
            )
        }
        composable(Routes.RECOVERY_EMAIL) {
            RecoveryEmailScreen(
                onBack = { nav.popBackStack() },
                onDone = { nav.popBackStack() },
            )
        }
        composable(Routes.HUMAN_VERIFY) {
            HumanVerifyScreen(
                vm = vm,
                onBack = { nav.popBackStack() },
                onDone = {
                    // Server-confirmed verdict only (Continue gates on it). Go
                    // to the Terms/create step — the register call there spends
                    // the verificationId; the wizard finishes from that step
                    // (2026-11-18 reorder).
                    nav.navigate(Routes.STEP_TERMS) { popUpTo(Routes.HUMAN_VERIFY) { inclusive = true } }
                },
            )
        }
        composable(Routes.CREATED) { entry ->
            val address = entry.arguments?.getString("address")?.let(android.net.Uri::decode) ?: ""
            val name = entry.arguments?.getString("name")?.let(android.net.Uri::decode) ?: ""
            AccountCreatedScreen(
                address = address,
                name = name,
                onContinueOnboarding = {
                    if (com.grapsee.grapmail.ui.screens.OnboardingGate.isDone(nav.context)) {
                        nav.navigate(Routes.HOME) { popUpTo(0) { inclusive = true } }
                    } else {
                        nav.navigate(Routes.onboarding(address, name))
                    }
                },
            )
        }
        composable(Routes.CREATED_ALT) { entry ->
            val address = entry.arguments?.getString("address")?.let(android.net.Uri::decode) ?: ""
            val name = entry.arguments?.getString("name")?.let(android.net.Uri::decode) ?: ""
            AccountCreatedAltScreen(
                address = address,
                name = name,
                onGoToMailbox = { nav.navigate(Routes.HOME) { popUpTo(Routes.WELCOME) } },
                onContinueOnboarding = {
                    if (com.grapsee.grapmail.ui.screens.OnboardingGate.isDone(nav.context)) {
                        nav.navigate(Routes.HOME) { popUpTo(0) { inclusive = true } }
                    } else {
                        nav.navigate(Routes.onboarding(address, name))
                    }
                },
            )
        }
        composable(Routes.ONBOARDING) {
            OnboardingScreen(
                onFinish = {
                    com.grapsee.grapmail.ui.screens.OnboardingGate.markDone(nav.context)
                    nav.navigate(Routes.HOME) { popUpTo(0) { inclusive = true } }
                },
            )
        }
        composable(
            Routes.HOME,
            // Phone, list row -> reader: the list dims away while the tapped
            // row grows into the reader (the row itself is drawn in the shared
            // overlay, so this fade does not touch it). Reduced motion: instant.
            exitTransition = {
                when {
                    isThreadRoute(targetState) && mailOpen.reducedMotion -> ExitTransition.None
                    opensFromRow(targetState) -> fadeOut(tween(MailOpenMillis))
                    else -> navExit()
                }
            },
            popEnterTransition = {
                when {
                    isThreadRoute(initialState) && mailOpen.reducedMotion -> EnterTransition.None
                    opensFromRow(initialState) -> fadeIn(tween(MailOpenMillis))
                    else -> navPopEnter()
                }
            },
        ) { entry ->
            val profile = viewModel<com.grapsee.grapmail.logic.ProfileViewModel>(entry)
            val personal by profile.state.collectAsStateWithLifecycle()
            LaunchedEffect(profile) {
                profile.startWatchingAvatar(activityLifecycle)
                val session = SessionStore.snapshot(nav.context.applicationContext)
                val signup = vm.state.value
                val photo = signup.photoBytes
                if (session != null && session.address.equals(signup.createdAddress, ignoreCase = true) && photo != null) {
                    vm.update { copy(photoUri = null, photoBytes = null, photoSaved = false) }
                    profile.showSignupAvatar(photo, session)
                    if (signup.photoSaved) {
                        profile.load()
                    } else {
                        profile.uploadAvatar(photo, "profile.png", "image/png")
                    }
                } else {
                    profile.load()
                }
            }
            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                profile.load()
            }
            LaunchedEffect(personal.profile?.avatarUrl, personal.busy) {
                if (!personal.busy) profile.loadAvatar()
            }
            val mailbox: MailboxViewModel = viewModel(entry)
            // ── adaptive two-pane home ─────────────────────────────────────
            // Compact windows (< 600dp: phones, folded foldables) keep the
            // single-pane flow: a tap pushes Routes.MAIL_THREAD. Medium and
            // expanded windows (tablets, unfolded foldables, large landscape)
            // show the list and the reader side by side, and a tap only
            // selects. The selection is saveable, so it survives rotation and
            // the recreate a fold / unfold causes; if the window shrinks to
            // compact with a thread selected, that reader is shown full screen.
            // The width comes from the configuration (the window's own width,
            // multi-window included), so no adaptive library is needed.
            val minimumPaneWidth = when {
                androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.3f -> 420.dp
                androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.15f -> 368.dp
                else -> 336.dp
            }
            val twoPane = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= minimumPaneWidth.value * 2
            var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
            var selectedThread by rememberSaveable { mutableStateOf(false) }
            var selectedFocus by rememberSaveable { mutableStateOf<String?>(null) }

            fun selectMessage(id: String, isThread: Boolean, focus: String?) {
                selectedId = id
                selectedThread = isThread
                selectedFocus = focus?.takeIf { isThread }
            }

            fun clearSelection() {
                selectedId = null
                selectedThread = false
                selectedFocus = null
            }

            // Back clears the selection first; with nothing selected it is
            // disabled and back behaves as it always has. Handlers the list
            // registers later (drawer, search, multi-select) still win while
            // they are active.
            val openId = selectedId
            BackHandler(enabled = openId != null) { clearSelection() }

            // grapmail://inbox (openDeepLink): the Inbox, with no reader
            // selected beside it and no multi-select left over.
            LaunchedEffect(inboxRequest) {
                if (!inboxRequest) return@LaunchedEffect
                inboxRequest = false
                clearSelection()
                mailbox.clearSelection()
                mailbox.open(MailBox.Inbox)
            }

            val mailList: @Composable () -> Unit = {
                MailboxScreen(
                    vm = mailbox,
                    accountPhoto = personal.avatar,
                    highlightedId = if (twoPane) openId else null,
                    // Phones only: the one row the reader is growing out of.
                    sharedRowId = if (twoPane || reducedMotion) null else mailOpen.rowId,
                    onOpenThread = { threadId, isThread, messageId ->
                        if (twoPane) selectMessage(threadId, isThread, messageId)
                        else openFromRow(threadId, isThread, messageId)
                    },
                    onCompose = { nav.navigate(Routes.mailCompose("", "reply")) },
                    // A draft opens in the composer, not the reader: the row is
                    // the person's own unfinished mail, and the only useful tap
                    // is the one that lets them finish it.
                    onOpenDraft = { id -> nav.navigate(Routes.mailCompose(id, "draft")) },
                    onAccount = { nav.navigate(Routes.ACCOUNT_HUB) { launchSingleTop = true } },
                    onSettings = { nav.navigate(Routes.MAIL_SETTINGS) },
                    onSecurity = { nav.navigate(Routes.SECURITY) },
                    onHelp = { openSupport() },
                    onLabels = { nav.navigate(Routes.MAIL_LABELS) },
                    onContacts = { nav.navigate(Routes.MAIL_CONTACTS) },
                    onFiles = { nav.navigate(Routes.MAIL_FILES) },
                    onScreener = { nav.navigate(Routes.MAIL_SCREENER) },
                    onSubscriptions = { nav.navigate(Routes.MAIL_SUBSCRIPTIONS) },
                    onScheduled = { nav.navigate(Routes.MAIL_SCHEDULED) { launchSingleTop = true } },
                    // Round 8 — B: asks first, with "Also remove from this device".
                    onSignOut = { requestSignOut() },
                )
            }

            // The reader takes the whole selection as one value: in the
            // two-pane crossfade the outgoing pane must keep ITS thread's flags
            // and focus, not the incoming selection's (it would otherwise be
            // recomposed as the old id with the new flags and reload).
            val readerProfile: com.grapsee.grapmail.logic.ProfileViewModel = signedInViewModel(nav, entry)
            val reader: @Composable (PaneSelection, Boolean) -> Unit = { sel, inPane ->
                key(sel) {
                    ThreadContent(
                        vm = mailbox,
                        profile = readerProfile,
                        e2e = e2e,
                        threadId = sel.id,
                        isThread = sel.isThread,
                        initialMessageId = sel.focus,
                        openMessageActions = false,
                        showBackButton = !inPane,
                        onBack = { clearSelection() },
                        onContacts = { nav.navigate(Routes.MAIL_CONTACTS) },
                        onForward = { message -> nav.navigate(Routes.mailCompose(message.id, "forward")) },
                        onStepPrev = { step -> selectMessage(step.id, step.isThread, step.messageId) },
                        onStepNext = { step -> selectMessage(step.id, step.isThread, step.messageId) },
                    )
                }
            }
            val openSelection = openId?.let { PaneSelection(it, selectedThread, selectedFocus) }

            // The list rows read this destination's AnimatedContentScope for the
            // phone's shared-bounds opening (MailOpenTransition.kt).
            CompositionLocalProvider(LocalMailAnimatedScope provides this) {
            when {
                twoPane -> BoxWithConstraints(Modifier.fillMaxSize()) {
                    val listWidth = (maxWidth * 0.42f).coerceAtMost(460.dp)
                        .coerceAtLeast(minimumPaneWidth).coerceAtMost(maxWidth / 2)
                    Row(Modifier.fillMaxSize()) {
                        Box(Modifier.width(listWidth).fillMaxHeight()) { mailList() }
                        VerticalDivider(color = com.grapsee.grapmail.ui.theme.LocalPalette.current.border)
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            // Two-pane: no shared element. A changed selection
                            // fades / slides the pane's content instead; the
                            // outgoing pane leaves quickly because the reader's
                            // thread state is shared and already loading the
                            // next mail. Reduced motion: an instant switch.
                            if (reducedMotion) {
                                if (openSelection != null) reader(openSelection, true) else ReaderPaneEmptyState()
                            } else {
                                AnimatedContent(
                                    targetState = openSelection,
                                    transitionSpec = {
                                        (fadeIn(tween(200, delayMillis = 40)) +
                                            slideInHorizontally(tween(200)) { it / 24 }) togetherWith
                                            fadeOut(tween(90))
                                    },
                                    label = "reader-pane",
                                ) { sel ->
                                    if (sel != null) reader(sel, true) else ReaderPaneEmptyState()
                                }
                            }
                        }
                    }
                }
                // The window shrank (fold, split screen) while a thread was
                // selected: the reader full screen, exactly as on a phone.
                openSelection != null -> reader(openSelection, false)
                else -> mailList()
            }
            } // CompositionLocalProvider
        }
        composable(Routes.MAIL_THREAD, arguments = listOf(androidx.navigation.navArgument("focus") {
            type = androidx.navigation.NavType.StringType
            nullable = true
            defaultValue = null
        }, androidx.navigation.navArgument("more") {
            type = androidx.navigation.NavType.BoolType
            defaultValue = false
        }, androidx.navigation.navArgument("reply") {
            type = androidx.navigation.NavType.BoolType
            defaultValue = false
        }),
            // Opened from a list row: the reader is the row's container growing
            // (shared bounds), so the route itself only fades. From anywhere
            // else (notification, deep link, widget, previous / next): the
            // usual slide + fade. Reduced motion: an instant switch both ways.
            enterTransition = {
                when {
                    mailOpen.reducedMotion -> EnterTransition.None
                    opensFromRow(targetState) -> fadeIn(tween(MailOpenMillis))
                    else -> navEnter()
                }
            },
            exitTransition = { if (mailOpen.reducedMotion) ExitTransition.None else navExit() },
            popEnterTransition = { if (mailOpen.reducedMotion) EnterTransition.None else navPopEnter() },
            popExitTransition = {
                when {
                    mailOpen.reducedMotion -> ExitTransition.None
                    opensFromRow(initialState) -> fadeOut(tween(MailOpenMillis))
                    else -> navPopExit()
                }
            },
        ) { entry ->
            val mail: MailboxViewModel = signedInViewModel(nav, entry)
            val profile: com.grapsee.grapmail.logic.ProfileViewModel = signedInViewModel(nav, entry)
            val id = entry.arguments?.getString("id")?.let(android.net.Uri::decode) ?: ""
            // A row that has no thread id is opened through the message route;
            // the thread route answers a message id with a 404, and a tap that
            // opens nothing is the bug the flag exists to prevent.
            val isThread = entry.arguments?.getString("thread") != "0"
            // This destination's scope, for the reader side of the shared bounds.
            CompositionLocalProvider(LocalMailAnimatedScope provides this) {
            ThreadScreen(
                vm = mail,
                profile = profile,
                e2e = e2e,
                threadId = id,
                isThread = isThread,
                initialMessageId = entry.arguments?.getString("focus"),
                openMessageActions = entry.arguments?.getBoolean("more") == true,
                openReply = entry.arguments?.getBoolean("reply") == true,
                // Non-null only when this reader was opened from its list row
                // on a phone, with animations on (MailOpenTransition.kt).
                sharedElementKey = mailOpen.readerKey(id),
                onBack = { nav.popBackStack() },
                onContacts = { nav.navigate(Routes.MAIL_CONTACTS) },
                onForward = { message -> nav.navigate(Routes.mailCompose(message.id, "forward")) },
                // Stepping replaces the reader rather than pushing another
                // copy of it: five nexts must not bury the list under five
                // identical screens the back button has to unwind one at a
                // time. The target's own flag decides the route, exactly as the
                // list's tap does — a neighbour that is a single message would
                // otherwise be opened on the thread route and 404.
                onStepPrev = { step ->
                    // A neighbour has no source row in the list: plain slide,
                    // and Back from it is plain too.
                    mailOpen.clear()
                    nav.navigate(Routes.mailThread(step.id, step.isThread, focus = step.messageId.takeIf { step.isThread })) {
                        popUpTo(Routes.MAIL_THREAD) { inclusive = true }
                    }
                },
                onStepNext = { step ->
                    mailOpen.clear()
                    nav.navigate(Routes.mailThread(step.id, step.isThread, focus = step.messageId.takeIf { step.isThread })) {
                        popUpTo(Routes.MAIL_THREAD) { inclusive = true }
                    }
                },
            )
            } // CompositionLocalProvider
        }
        composable(Routes.MAIL_COMPOSE) { entry ->
            val profile: com.grapsee.grapmail.logic.ProfileViewModel = signedInViewModel(nav, entry)
            val mail: MailboxViewModel = signedInViewModel(nav, entry)
            val reply = entry.arguments?.getString("reply")?.let(android.net.Uri::decode) ?: ""
            val mode = entry.arguments?.getString("mode") ?: "reply"
            val to = entry.arguments?.getString("to").orEmpty()
            ComposeScreen(vm = mail, profile = profile, e2e = e2e, replyId = reply, mode = mode,
                initialRecipient = to, onBack = { nav.popBackStack() })
        }
        composable(Routes.MAIL_LABELS) { entry ->
            val mail: MailboxViewModel = signedInViewModel(nav, entry)
            LabelsScreen(
                vm = mail,
                onBack = { nav.popBackStack() },
                onCreate = { nav.navigate(Routes.labelCreate("")) },
                onEdit = { nav.navigate(Routes.labelCreate(it.id)) },
            )
        }
        composable(Routes.MAIL_LABEL_CREATE) { entry ->
            val mail: MailboxViewModel = signedInViewModel(nav, entry)
            val id = entry.arguments?.getString("id")?.let(android.net.Uri::decode) ?: ""
            // The row that opened this screen owns the label. If the list has not
            // loaded it, the screen opens as a new one rather than inventing a
            // name or a colour to show.
            val editing = if (id.isEmpty()) null
                else mail.state.value.labels.firstOrNull { it.id == id }
            LabelCreateScreen(vm = mail, onDone = { nav.popBackStack() }, editing = editing)
        }
        composable(Routes.MAIL_CONTACTS) { entry ->
            val mail: MailboxViewModel = signedInViewModel(nav, entry)
            ContactsScreen(
                vm = mail,
                onBack = { nav.popBackStack() },
                onOpen = { nav.navigate(Routes.mailContact(it)) },
            )
        }
        composable(Routes.MAIL_CONTACT) { entry ->
            val mail: MailboxViewModel = signedInViewModel(nav, entry)
            val address = entry.arguments?.getString("address")?.let(android.net.Uri::decode) ?: ""
            ContactDetailScreen(
                vm = mail,
                address = address,
                onBack = { nav.popBackStack() },
                onWrite = { nav.navigate(Routes.mailCompose("", "reply", to = address)) },
            )
        }
        composable(Routes.MAIL_FILES) { entry ->
            val mail: MailboxViewModel = signedInViewModel(nav, entry)
            FilesScreen(
                vm = mail,
                onBack = { nav.popBackStack() },
                onOpen = { nav.navigate(Routes.mailAttachment(it)) },
            )
        }
        composable(Routes.MAIL_ATTACHMENT) { entry ->
            val mail: MailboxViewModel = signedInViewModel(nav, entry)
            val id = entry.arguments?.getString("id")?.let(android.net.Uri::decode) ?: ""
            AttachmentPreviewScreen(vm = mail, attachmentId = id, onBack = { nav.popBackStack() })
        }
        composable(Routes.ACCOUNT_HUB) { entry ->
            val mail: MailboxViewModel = signedInViewModel(nav, entry)
            val profile: com.grapsee.grapmail.logic.ProfileViewModel = signedInViewModel(nav, entry)
            val personal by profile.state.collectAsStateWithLifecycle()
            LaunchedEffect(profile) { profile.load() }
            com.grapsee.grapmail.ui.screens.mail.AccountHub(
                vm = mail, profileName = personal.profile?.name, accountPhoto = personal.avatar,
                onBack = { nav.popBackStack() },
                onProfile = { nav.navigate(Routes.ACCOUNT_PROFILE) },
                onSettings = { nav.navigate(Routes.MAIL_SETTINGS) },
                onAddAccount = {
                    flow.clearSignIn()
                    flow.update { copy(identifier = "", prefillIdentifier = null) }
                    nav.navigate(Routes.SIGN_IN)
                },
                onCreateAccount = { startRegistration() },
                onSignOut = { requestSignOut() },
                onSwitched = {
                    com.grapsee.grapmail.ui.screens.security.SecurityFlow.reset()
                    e2e.clearForSignOut()
                    nav.navigate(Routes.HOME) { popUpTo(Routes.HOME) { inclusive = true } }
                },
            )
        }
        composable(Routes.MAIL_SETTINGS) { entry ->
            val mail: MailboxViewModel = signedInViewModel(nav, entry)
            val profile: com.grapsee.grapmail.logic.ProfileViewModel = signedInViewModel(nav, entry)
            val personal by profile.state.collectAsStateWithLifecycle()
            LaunchedEffect(profile) { profile.load() }
            LaunchedEffect(profile, personal.profile?.avatarUrl, personal.busy) {
                if (!personal.busy) profile.loadAvatar()
            }
            MailSettingsScreen(
                vm = mail,
                accountPhoto = personal.avatar,
                profileName = personal.profile?.name,
                onBack = { nav.popBackStack() },
                onSecurity = { nav.navigate(Routes.SECURITY) },
                onScreener = { nav.navigate(Routes.MAIL_SCREENER) },
                onSubscriptions = { nav.navigate(Routes.MAIL_SUBSCRIPTIONS) },
                onLabels = { nav.navigate(Routes.MAIL_LABELS) },
                onNotes = { nav.navigate(Routes.MAIL_NOTES) },
                onTasks = { nav.navigate(Routes.MAIL_TASKS) },
                onPrefs = { nav.navigate(Routes.MAIL_PREFS) },
                onAddresses = { nav.navigate(Routes.MAIL_ADDRESSES) },
                onConnections = { nav.navigate(Routes.MAIL_CONNECTIONS) },
                onProfile = { nav.navigate(Routes.ACCOUNT_PROFILE) },
                onPrivacy = { nav.navigate(Routes.ACCOUNT_PRIVACY) },
                onEncryption = { nav.navigate(Routes.E2E_STATUS) },
                onNotificationPrefs = { nav.navigate(Routes.MAIL_NOTIFY_PREFS) },
                onPerAccountNotifications = { nav.navigate(Routes.MAIL_PER_ACCOUNT_NOTIFY) },
                onHelp = { nav.navigate(Routes.MAIL_SUPPORT) },
                onSignOut = { requestSignOut() },
                onPlan = { nav.navigate(Routes.MAIL_PLAN) },
                onProviders = { nav.navigate(Routes.MAIL_PROVIDERS) },
            )
        }
        composable(Routes.MAIL_PER_ACCOUNT_NOTIFY) {
            com.grapsee.grapmail.ui.screens.mail.PerAccountNotificationsScreen(
                onBack = { nav.popBackStack() },
            )
        }
        composable(Routes.MAIL_PLAN) {
            com.grapsee.grapmail.ui.screens.mail.PlanScreen(onBack = { nav.popBackStack() })
        }
        composable(Routes.MAIL_PROVIDERS) {
            com.grapsee.grapmail.ui.screens.mail.ConnectedAccountsScreen(onBack = { nav.popBackStack() })
        }
        composable(Routes.MAIL_NOTES) { entry ->
            val profile: com.grapsee.grapmail.logic.ProfileViewModel = signedInViewModel(nav, entry)
            com.grapsee.grapmail.ui.screens.mail.NotesScreen(vm = profile, onBack = { nav.popBackStack() })
        }
        composable(Routes.MAIL_TASKS) { entry ->
            val profile: com.grapsee.grapmail.logic.ProfileViewModel = signedInViewModel(nav, entry)
            com.grapsee.grapmail.ui.screens.mail.TasksScreen(vm = profile, onBack = { nav.popBackStack() })
        }
        composable(Routes.MAIL_PREFS) { entry ->
            val profile: com.grapsee.grapmail.logic.ProfileViewModel = signedInViewModel(nav, entry)
            com.grapsee.grapmail.ui.screens.mail.MailPrefsScreen(vm = profile, onBack = { nav.popBackStack() })
        }
        composable(Routes.MAIL_ADDRESSES) { entry ->
            val profile: com.grapsee.grapmail.logic.ProfileViewModel = signedInViewModel(nav, entry)
            com.grapsee.grapmail.ui.screens.mail.AddressesScreen(vm = profile, onBack = { nav.popBackStack() })
        }
        composable(Routes.MAIL_CONNECTIONS) { entry ->
            val profile: com.grapsee.grapmail.logic.ProfileViewModel = signedInViewModel(nav, entry)
            com.grapsee.grapmail.ui.screens.mail.ConnectionsScreen(
                vm = profile, onBack = { nav.popBackStack() },
                onOpen = { nav.navigate("mail/settings/connections/${android.net.Uri.encode(it)}") },
            )
        }
        // The web links the same detail from its list; the product rides as an
        // encoded path segment so the screen is a real destination with a real
        // back stack, and an unknown name opens the honest "not connected"
        // answer rather than a redirect.
        composable(Routes.MAIL_CONNECTION_DETAIL) { entry ->
            val profile: com.grapsee.grapmail.logic.ProfileViewModel = signedInViewModel(nav, entry)
            val product = entry.arguments?.getString("product")?.let(android.net.Uri::decode) ?: ""
            com.grapsee.grapmail.ui.screens.mail.ConnectionDetailScreen(
                vm = profile, product = product,
                onBack = { nav.popBackStack() },
                onSupport = { nav.navigate(Routes.MAIL_SUPPORT) },
            )
        }
        composable(Routes.ACCOUNT_PROFILE) { entry ->
            val profile: com.grapsee.grapmail.logic.ProfileViewModel = signedInViewModel(nav, entry)
            com.grapsee.grapmail.ui.screens.mail.ProfileEditScreen(
                vm = profile,
                onBack = { nav.popBackStack() },
                onRecoveryEmail = { nav.navigate(Routes.RECOVERY_EMAIL) },
            )
        }
        composable(Routes.ACCOUNT_PRIVACY) { entry ->
            val profile: com.grapsee.grapmail.logic.ProfileViewModel = signedInViewModel(nav, entry)
            com.grapsee.grapmail.ui.screens.mail.PrivacyScreen(
                vm = profile,
                onLegal = { nav.navigate(Routes.legal(it)) },
                onBack = { nav.popBackStack() },
                onProfile = { nav.navigate(Routes.ACCOUNT_PROFILE) },
                onPhone = { nav.navigate(Routes.PHONE_VERIFY) },
                onAddresses = { nav.navigate(Routes.MAIL_ADDRESSES) },
                onPrefs = { nav.navigate(Routes.MAIL_PREFS) },
                onDeleteAccount = { nav.navigate(Routes.SEC_DELETE_ACCOUNT) },
                onSupport = { nav.navigate(Routes.MAIL_SUPPORT) },
            )
        }
        composable(Routes.MAIL_SUPPORT) { entry ->
            val profile: com.grapsee.grapmail.logic.ProfileViewModel = signedInViewModel(nav, entry)
            com.grapsee.grapmail.ui.screens.mail.SupportScreen(
                vm = profile,
                onBack = { nav.popBackStack() },
                onForgot = { nav.navigate(Routes.FORGOT_PASSWORD) },
                onPhone = { nav.navigate(Routes.PHONE_VERIFY) },
                onAddresses = { nav.navigate(Routes.MAIL_ADDRESSES) },
            )
        }
        // ── encryption band destinations ──────────────────────────────────
        composable(Routes.E2E_STATUS) {
            com.grapsee.grapmail.ui.screens.mail.E2eStatusScreen(
                vm = e2e, onBack = { nav.popBackStack() },
                onSetup = { nav.navigate(Routes.E2E_SETUP) },
                onUnlock = { nav.navigate(Routes.E2E_UNLOCK) },
                onDetails = { nav.navigate(Routes.E2E_DETAILS) },
                onPublish = { nav.navigate(Routes.E2E_PUBLISH) },
                onChangePassphrase = { nav.navigate(Routes.E2E_PASSPHRASE) },
                onRemove = { nav.navigate(Routes.E2E_REMOVE) },
                onRecipients = { nav.navigate(Routes.E2E_RECIPIENTS) },
            )
        }
        composable(Routes.E2E_SETUP) {
            com.grapsee.grapmail.ui.screens.mail.E2eSetupScreen(vm = e2e,
                onBack = { nav.popBackStack() })
        }
        composable(Routes.E2E_UNLOCK) {
            com.grapsee.grapmail.ui.screens.mail.E2eUnlockScreen(vm = e2e,
                onBack = { nav.popBackStack() })
        }
        composable(Routes.E2E_DETAILS) {
            com.grapsee.grapmail.ui.screens.mail.E2eDetailsScreen(vm = e2e,
                onBack = { nav.popBackStack() })
        }
        composable(Routes.E2E_PUBLISH) {
            com.grapsee.grapmail.ui.screens.mail.E2ePublishScreen(vm = e2e,
                onBack = { nav.popBackStack() })
        }
        composable(Routes.E2E_PASSPHRASE) {
            com.grapsee.grapmail.ui.screens.mail.E2ePassphraseScreen(vm = e2e,
                onBack = { nav.popBackStack() })
        }
        composable(Routes.E2E_REMOVE) {
            com.grapsee.grapmail.ui.screens.mail.E2eRemoveScreen(vm = e2e,
                onBack = { nav.popBackStack() })
        }
        composable(Routes.E2E_RECIPIENTS) {
            com.grapsee.grapmail.ui.screens.mail.E2eRecipientsScreen(vm = e2e,
                onBack = { nav.popBackStack() },
                onCompose = { nav.navigate(Routes.mailCompose("", "reply")) })
        }
        composable(Routes.MAIL_SCREENER) { entry ->
            val mail: MailboxViewModel = signedInViewModel(nav, entry)
            ScreenerScreen(
                vm = mail,
                onBack = { nav.popBackStack() },
                onOpenQueue = {
                    mail.open(MailBox.Screener)
                    nav.navigate(Routes.HOME) {
                        popUpTo(Routes.HOME)
                        launchSingleTop = true
                    }
                },
            )
        }
        // The subscriptions band sits with the other doors off Settings and
        // the drawer: one screen over the mail this device has loaded, no
        // state of its own the mailbox does not already hold.
        composable(Routes.MAIL_SUBSCRIPTIONS) { entry ->
            val mail: MailboxViewModel = signedInViewModel(nav, entry)
            SubscriptionsScreen(vm = mail, onBack = { nav.popBackStack() })
        }
        composable(Routes.MAIL_SCHEDULED) { entry ->
            val mail: MailboxViewModel = signedInViewModel(nav, entry)
            ScheduledScreen(vm = mail, onBack = { nav.popBackStack() })
        }
    }
    } // CompositionLocalProvider
    } // SharedTransitionLayout

    // Round 8 — B (§2.4): the sign-out confirmation, over whichever screen
    // asked. Unticked, the account stays remembered for welcome-back
    // (reason `signed_out`); ticked, the record and its photo are removed.
    signOutAsk?.let { (sessionId, address) ->
        com.grapsee.grapmail.ui.screens.account.SignOutConfirmDialog(
            address = address,
            onConfirm = { removeFromDevice ->
                signOutAsk = null
                signOutOfMailbox(removeFromDevice = removeFromDevice, address = address, sessionId = sessionId)
            },
            onDismiss = { signOutAsk = null },
        )
    }

    activeNativeSignIn?.let { sid ->
        com.grapsee.grapmail.ui.screens.account.NativeSignInSheet(
            sessionId = sid,
            accountsVersion = nativeSignInAccountsVersion,
            onUseAnotherAccount = {
                parkedNativeSignIn = sid
                activeNativeSignIn = null
                nav.navigate(Routes.SIGN_IN)
            },
            onCreateAccount = {
                parkedNativeSignIn = sid
                activeNativeSignIn = null
                nav.navigate(Routes.STEP_NAME)
            },
            onDismiss = {
                activeNativeSignIn = null
                parkedNativeSignIn = null
            },
        )
    }
}


// The design's motion contract: 320ms slide + fade between destinations
// (forward slides in from the right, back from the left). Named so the reader
// route can fall back to exactly these when it has no list row to grow from.
private fun navEnter(): EnterTransition =
    slideInHorizontally(animationSpec = tween(320)) { it / 4 } + fadeIn(tween(320))

private fun navExit(): ExitTransition =
    slideOutHorizontally(animationSpec = tween(320)) { -it / 4 } + fadeOut(tween(320))

private fun navPopEnter(): EnterTransition =
    slideInHorizontally(animationSpec = tween(320)) { -it / 4 } + fadeIn(tween(320))

private fun navPopExit(): ExitTransition =
    slideOutHorizontally(animationSpec = tween(320)) { it / 4 } + fadeOut(tween(320))

/** The two-pane reader's selection as one value, so the pane can animate
 *  from one selection to the next and each side keeps its own flags. */
private data class PaneSelection(val id: String, val isThread: Boolean, val focus: String?)

// Popping the signed-in home clears its models and cancels their requests.
@Composable
private inline fun <reified VM : androidx.lifecycle.ViewModel> signedInViewModel(
    nav: androidx.navigation.NavHostController,
    destination: androidx.navigation.NavBackStackEntry,
): VM {
    val home = remember(nav, destination) { nav.getBackStackEntry(Routes.HOME) }
    return viewModel(home)
}


/**
 * The Activity behind a Compose `LocalContext`, or `navController.context`.
 *
 * Compose wraps the Activity in a `ContextThemeWrapper` for theming, and a
 * wrapper is not an `Activity`, so the direct cast is null in this app. Every
 * screen that asked for "the Activity" (the snapshot entry point, the
 * back-to-home handler) silently got nothing. Walk the base-context chain.
 */
internal fun android.content.Context.findActivity(): android.app.Activity? {
    var context: android.content.Context = this
    while (context is android.content.ContextWrapper) {
        if (context is android.app.Activity) return context
        context = context.baseContext
    }
    return context as? android.app.Activity
}
