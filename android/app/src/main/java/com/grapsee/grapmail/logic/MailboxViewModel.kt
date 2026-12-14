package com.grapsee.grapmail.logic

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.grapsee.grapmail.R
import com.grapsee.grapmail.ui.i18n.CoreStrings
import com.grapsee.grapmail.data.Api
import com.grapsee.grapmail.data.ApiException
import com.grapsee.grapmail.data.AssignmentsRead
import com.grapsee.grapmail.data.LabelMark
import com.grapsee.grapmail.data.MailAction
import com.grapsee.grapmail.data.MailAttachmentDto
import com.grapsee.grapmail.data.MailBox
import com.grapsee.grapmail.data.MailDecision
import com.grapsee.grapmail.data.MailDraftRequest
import com.grapsee.grapmail.data.MailFilter
import com.grapsee.grapmail.data.MailLabelDto
import com.grapsee.grapmail.data.MailMessageDto
import com.grapsee.grapmail.data.MailMessageFullDto
import com.grapsee.grapmail.data.MailSendRequest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import com.grapsee.grapmail.data.MailScheduledDto
import com.grapsee.grapmail.data.MailSenderScope
import com.grapsee.grapmail.data.MailSort
import com.grapsee.grapmail.data.MailStore
import com.grapsee.grapmail.data.inverse
import com.grapsee.grapmail.data.pastLine
import com.grapsee.grapmail.data.SessionStore
import com.grapsee.grapmail.data.SessionSnapshot
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * What the reader's next/prev controls need to open a row: which resource, and
 * whether it is a conversation.
 *
 * The flag travels with the target rather than being assumed by the caller,
 * because the two thread routes are different resources — `GET /thread/:id`
 * answers a message id with a 404, and the list already had to learn that
 * (`isThread` exists on its tap for the same reason). A stepper that hardcoded
 * `true` would reopen the same dead end one button further in.
 */
data class MailStep(val id: String, val isThread: Boolean, val messageId: String)

/**
 * The mailbox's state and its only writer.
 *
 * ── WHAT A FAILED REFRESH IS ALLOWED TO DO ──────────────────────────────────
 * None of the loaders blank data that is already on screen. The hub in this app
 * did exactly that — one rate-limited refetch out of the eight a visit makes set
 * `failed = true`, which disabled its own toggle and left a screen showing
 * nothing over data the app still held. Here a refresh failure keeps the list and
 * records the problem separately, so `error` explains a stale list rather than
 * replacing it. `loading` is only true when there is nothing to show.
 *
 * ── WHY SORT AND FILTER LIVE HERE AND SAY WHAT THEY SCOPED ──────────────────
 * The server orders by UID descending and nothing else (`grapmail-boxes.ts:34-39`),
 * and `/inbox` has no filter parameter. So `sender A→Z` and `unread` are applied
 * by the client to the pages that have been fetched. That is honest only if the UI
 * says so: [MailboxUiState.sortScope] is the number actually sorted, and the sort
 * sheet prints it rather than implying the whole box was reordered.
 */
/**
 * The mailbox's state and its only writer.
 *
 * `snapshotMode` is set by the CI snapshot host and by nothing else. It suppresses
 * the boot reads of `/labels` and `/me`, which would otherwise race the host's own
 * seed: the seed lands first so the first frame is the populated one, then the
 * network answer arrives and overwrites it with the CI account's real (empty) label
 * list -- so `72-mail-labels` could photograph "No labels yet" and the walk's
 * settled marker for that screen would either fail or, worse, pass on a frame of the
 * wrong branch. Seeding and fetching cannot both own the same field.
 *
 * `@JvmOverloads` is not decoration, and the build cannot say why it is needed —
 * only a run can. A Kotlin default parameter does NOT emit the shorter Java
 * constructor unless asked, so adding `snapshotMode: Boolean = false` left this
 * class with one Java constructor, `(Application, boolean)`. The default
 * `ViewModelProvider` factory builds an `AndroidViewModel` subclass by reflecting
 * for `<init>(Application)`, did not find it, and threw
 * `NoSuchMethodException: com.grapsee.grapmail.logic.MailboxViewModel.<init>
 * [class android.app.Application]` inside the first `setContent` — which is not a
 * mailbox crash but a whole-app one, on every screen, from the commit that added
 * the flag until this line. Eight Android runs photographed the Pixel launcher
 * before this was readable from a log.
 */
/** A preview reads this much at most, and draws no larger than this. */
private const val PREVIEW_BYTE_LIMIT = 12 * 1024 * 1024
private const val PREVIEW_MAX_PX = 2048

class MailboxViewModel @JvmOverloads constructor(
    app: Application,
    private val snapshotMode: Boolean = false,
) :
    AndroidViewModel(app) {

    @androidx.compose.runtime.Immutable
    data class MailboxUiState(
        val box: MailBox = MailBox.Inbox,
        val query: String = "",
        val filter: MailFilter = MailFilter.All,
        val sort: MailSort = MailSort.Newest,
        /** Rows after the client's filter and sort — what the list renders. */
        val rows: List<MailMessageDto> = emptyList(),
        /** Rows fetched for this box, before filtering. */
        val loaded: Int = 0,
        /** Rows the box contains, per the server. 0 until the first page lands. */
        val total: Int = 0,
        val pages: Int = 0,
        val loading: Boolean = false,
        val loadingMore: Boolean = false,
        /** A refresh that failed while rows were on screen. Non-null with rows
         *  present means "this list may be stale", not "there is no mail". */
        val staleError: String? = null,
        val actionError: String? = null,
        /** A load that failed with nothing to show. This is the error screen. */
        val fatal: String? = null,
        /** True when the server said this account has no mailbox at all. */
        val noMailbox: Boolean = false,
        /**
         * Whether this device has a path to the network, as the system last
         * said. `null` means no reading has landed yet — which draws no banner,
         * because "offline" before the callback has spoken is a claim about a
         * network nobody checked.
         *
         * The stale-list chip can only report a refresh that was refused. This
         * says why, while the list is still on screen, so a list that has not
         * moved for ten minutes is not mistaken for a quiet inbox. iOS reads
         * the same fact through `NWPathMonitor` (`AppIntegration.swift`).
         */
        val online: Boolean? = null,
        val selection: Set<String> = emptySet(),
        val labels: List<MailLabelDto> = emptyList(),
        /**
         * Whether the account has been asked which messages carry which labels.
         *
         * Kept separate from [labelMarks] because the sheet must be able to say
         * “not known” out loud. Marking every label Off before the read answers
         * would offer to add a label the message already has, and the sheet would
         * look like it had checked.
         */
        val assignmentsRead: AssignmentsRead = AssignmentsRead.NotRead,
        /** Whether the label LIST has been read. Same distinction as above: an
         *  empty list is only a fact once somebody has answered. */
        val labelsRead: AssignmentsRead = AssignmentsRead.NotRead,
        /** labelId → its state against the current selection. */
        val labelMarks: Map<String, LabelMark> = emptyMap(),
        /** The Label sheet's own result line — what the last tap actually did. */
        val labelNote: String? = null,
        /**
         * The messages this session snoozed, kept so the snooze can be undone from
         * the banner the action itself raises.
         *
         * The listing's row shape (`publicRow`, `grapmail.ts:583-612`) carries no
         * `snoozedUntil`, so a row on screen can never say "this one is postponed
         * until Thursday" — the box that holds them can, and does: `?box=snoozed`
         * is answered by `grapmail-boxes.ts:178` and the drawer offers it as soon
         * as `/stats` reports the count. Undo is therefore reachable two ways: from
         * this banner, for exactly the mail the app just snoozed, and from a row in
         * the Snoozed box. Neither claim is invented — the banner lists only the
         * ids the server accepted, and the box lists only what the server lists.
         */
        val snoozeUndoIds: List<String> = emptyList(),
        val snoozeUndoNote: String? = null,
        /**
         * The last filing this session did, kept so the banner can offer its
         * exact reverse. Same rule as the snooze pair: only the ids the server
         * accepted are listed, and any newer filing supersedes the offer, so
         * "Undo" can never act on mail the app cannot name.
         */
        val undoIds: List<String> = emptyList(),
        val undoInverse: com.grapsee.grapmail.data.MailAction? = null,
        val undoNote: String? = null,
        /**
         * The advanced search's own filters, applied CLIENT-SIDE to the pages
         * this device has loaded.
         *
         * The server's `q` is a literal ILIKE over subject, body and from
         * (`grapmail-search.ts:110-118`, 2-100 chars) and nothing else -- there
         * is no from/to/attachment/date filter route to call. So these narrow
         * what is on the device, exactly like the sort does, and the sheet
         * prints [advScope] the way the sort sheet prints its scope. A whole-box
         * search is the typed term; the sheet must not imply otherwise.
         */
        val advFrom: String = "",
        val advTo: String = "",
        val advSubject: String = "",
        val advFiles: Boolean = false,
        val advAfter: String = "",   // YYYY-MM-DD
        val advBefore: String = "",   // YYYY-MM-DD
        /** Rows the advanced filters ran over -- the honest scope line. */
        val advScope: Int = 0,
        val unreadCount: Int? = null,
        /**
         * The mailbox's own identity from `GET /me`. The greeting is built from
         * these, not from the sign-in account: `/me` answers with the name the
         * mailbox carries, and null means it never said so — in which case the
         * screen shows no name rather than a plausible one.
         */
        val accountName: String? = null,
        val accountAddress: String? = null,
        /** The mailbox's own state, which is not the account's state. Shown
         *  separately so the two are never confused on screen. */
        val accountStatus: String? = null,
        val memberSince: String? = null,
        /**
         * The counts `/stats` answers for. Each is null until the server says it,
         * and a null draws no badge — `0` would claim the folder is empty when
         * nobody was asked. The list grew with the deployment: `starred`,
         * `archive`, `others` and `snoozed` are answered now
         * (`grapmail.ts:677-688`), which is why they have fields below rather
         * than the hardcoded nulls they used to have in the drawer.
         */
        val statsSent: Int? = null,
        val statsDrafts: Int? = null,
        val statsSpam: Int? = null,
        val statsTrash: Int? = null,
        /**
         * The four figures this deployment added to `/stats`
         * (`grapmail.ts:666-688`: `starred`, `archive`, `others`, `snoozed`),
         * counted by the same `boxCount` that answers the listing beside them.
         *
         * [statsSnoozed] does double duty: it is the capability signal for the
         * drawer's Snoozed row. `grapmail-box-terms.ts:43,66-68` puts `snoozed`
         * in `BOXES` and `grapmail-boxes.ts:178` answers it, so the box is real;
         * whether the server the app is talking to has that code is a fact about
         * the deployment, and the only honest way to learn it is to be answered.
         * A null therefore hides the row rather than showing a folder that might
         * answer 400 "Unknown box".
         */
        val statsStarred: Int? = null,
        val statsArchive: Int? = null,
        val statsOthers: Int? = null,
        val statsSnoozed: Int? = null,
        val busy: Boolean = false,
        /**
         * Bumped whenever a list load settles, successfully or not.
         *
         * The refresh gesture needs a signal that a load has ENDED, and cannot use
         * [loading]: part of the no-blank rule is that a refresh over a populated
         * list never raises `loading` at all, so keying the spinner's release on
         * that Boolean meant the key never changed, the effect never re-ran, and one
         * pull-to-refresh left an indeterminate spinner parked over the inbox for the
         * rest of the session.
         */
        val settleGeneration: Int = 0,
        val appendError: String? = null,
        val endOfPages: Boolean = false,
    ) {
        val selecting: Boolean get() = selection.isNotEmpty()
        val hasRows: Boolean get() = rows.isNotEmpty()
        val canLoadMore: Boolean get() = !loading && !loadingMore && !endOfPages && loaded < total
        /** How many rows the chosen sort actually re-ordered. */
        val sortScope: Int get() = loaded
    }

    private val _state = MutableStateFlow(MailboxUiState())
    val state: StateFlow<MailboxUiState> = _state.asStateFlow()

    private var loadJob: Job? = null
    private var projectedTerm: String? = null
    private val searchTerm: String?
        get() = _state.value.query.trim().takeIf { it.length >= 3 }
    private var reconcileJob: Job? = null

    /**
     * Rebase page-one totals, offsets and badges once after a burst of accepted
     * filing writes. The optimistic row move remains immediate; this delayed
     * list+stats read is bookkeeping and multiple swipes collapse into one.
     */
    private fun scheduleReconciliation() {
        reconcileJob?.cancel()
        reconcileJob = viewModelScope.launch {
            delay(400)
            load(replace = true, forceCounts = true)
        }
    }

    /**
     * The boxes this session has already asked the server about.
     *
     * A mailbox that re-reads page 1 every time the screen reappears is the hub's
     * defect wearing a different hat: it pays for a full page on every return
     * from a thread, and when one of those reads fails it looks like a load
     * failure on a list that is already on screen. So entering the home asks only
     * for a box that has never been fetched; choosing a box fetches, and
     * pull-to-refresh is the one other way page 1 is requested.
     */
    private val loadedBoxes = mutableSetOf<MailBox>()

    /// The conversation `thread` currently holds. Returning to a thread the app
    /// already has must not cost another payload read, and a snapshot that seeded
    /// a body must not have it fetched away on appear.
    private var threadLoadedFor: String? = null
    private var readerJob: Job? = null
    private var earlierThreadJob: Job? = null
    private var readerTarget: Pair<String, Boolean>? = null

    private fun loadReader(id: String, isThread: Boolean, read: suspend () -> Unit) {
        val target = id to isThread
        if (readerTarget == target && (threadLoadedFor == id || readerJob?.isActive == true)) return
        readerJob?.cancel()
        earlierThreadJob?.cancel()
        earlierThreadJob = null
        readerTarget = target
        threadLoadedFor = null
        _thread.value = ThreadState(loading = true)
        readerJob = viewModelScope.launch { read() }
    }

    fun leaveReader(id: String, isThread: Boolean) {
        if (readerTarget != (id to isThread)) return
        readerJob?.cancel()
        earlierThreadJob?.cancel()
        readerJob = null
        earlierThreadJob = null
        readerTarget = null
        threadLoadedFor = null
        _thread.value = ThreadState()
    }

    /**
     * The stored bearer, or null when there is none. Every loader treats null as
     * "sign in again" rather than calling the API anonymously: an unauthenticated
     * mail request answers 401, which the interceptor would read as a dead
     * session and act on, and a screen that was never signed in would be kicked
     * out of one.
     */
    private suspend fun token(): String? =
        SessionStore.token(getApplication())

    /**
     * The device's own connectivity, watched rather than inferred.
     *
     * A failed refresh already says the list may be stale. What it cannot say
     * is *why*, and the difference matters to a person looking at a list that
     * has not moved: the network went away, or the server is refusing. So the
     * system is asked directly, once, at the same time the mailbox starts, and
     * every change afterwards arrives through the callback.
     *
     * `registerDefaultNetworkCallback` is the API for exactly this question —
     * it tracks the network the device would actually use, rather than any one
     * transport. The first reading comes from the current network rather than
     * waiting for a change that may never happen: a mailbox opened on a device
     * that has been offline for an hour should say so on its first frame, not
     * after the next transition.
     */
    private fun setOnline(value: Boolean?) {
        _state.update { current -> if (current.online == value) current else current.copy(online = value) }
    }

    private fun watchNetwork() {
        val manager = getApplication<android.app.Application>()
            .getSystemService(android.content.Context.CONNECTIVITY_SERVICE)
            as? android.net.ConnectivityManager ?: return
        val active = manager.activeNetwork
            ?.let { manager.getNetworkCapabilities(it) }
            ?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
        setOnline(active)
        val callback = object : android.net.ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: android.net.Network) {
                setOnline(true)
            }

            override fun onLost(network: android.net.Network) {
                // The default callback reports the network the device would use
                // now. A loss that leaves another one standing (wifi off, cell
                // on) is answered by the capabilities of what is active, not by
                // a flat "offline" — saying offline while mail is still flowing
                // is worse than saying nothing.
                val still = manager.activeNetwork
                    ?.let { manager.getNetworkCapabilities(it) }
                    ?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
                setOnline(still == true)
            }

            override fun onCapabilitiesChanged(
                network: android.net.Network,
                capabilities: android.net.NetworkCapabilities,
            ) {
                setOnline(
                    capabilities.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET),
                )
            }
        }
        runCatching { manager.registerDefaultNetworkCallback(callback) }
            .onSuccess { networkCallback = callback }
    }

    private var networkCallback: android.net.ConnectivityManager.NetworkCallback? = null

    override fun onCleared() {
        // The callback outlives no view model: a leaked registration keeps a
        // mailbox's state object reachable after the screen that owned it is
        // gone, and every later connectivity change would write into it.
        val manager = getApplication<android.app.Application>()
            .getSystemService(android.content.Context.CONNECTIVITY_SERVICE)
            as? android.net.ConnectivityManager
        (networkCallback?.let { cb -> manager?.runCatching { unregisterNetworkCallback(cb) } })
        networkCallback = null
        super.onCleared()
    }

    init {
        watchNetwork()
        // The live wire: whenever a worker read lands new mail — poll or push —
        // the open mailbox answers by re-reading the inbox silently. Rows on
        // screen stay put until the server answers; a read that fails changes
        // nothing. With no mailbox open the emission is dropped.
        viewModelScope.launch {
            com.grapsee.grapmail.logic.MailboxEvents.inboxChanged.collect {
                if (snapshotMode || _state.value.busy || _state.value.selecting) return@collect
                // The same guards acceptPoll applies: a worker read may not
                // interrupt deep scrolling, an active search, pagination in
                // flight, or another folder. At the top of the inbox the
                // reload keeps the live feel; anywhere else the folder counts
                // still update through the poll result and the next natural
                // refresh answers.
                if (_state.value.box != MailBox.Inbox) return@collect
                if (searchTerm != null || loadJob?.isActive == true) return@collect
                if (!canRefreshInBackground(atTop = true)) return@collect
                load(replace = true, forceCounts = false)
            }
        }
    }

    private var accountLoadJob: Job? = null

    fun loadAccount() {
        if (snapshotMode || accountLoadJob?.isActive == true) return
        accountLoadJob = viewModelScope.launch {
            val context = getApplication<Application>()
            val current = com.grapsee.grapmail.data.SessionStore.snapshot(context) ?: return@launch
            val cached = MailStore.me()
            if (cached != null && cached.address.equals(current.address, ignoreCase = true)) {
                if (!SessionStore.isCurrent(context, current.id)) return@launch
                applyAccount(cached)
                return@launch
            }
            val me = try {
                Api.mailMe(current.token)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                return@launch
            }
            val active = com.grapsee.grapmail.data.SessionStore.snapshot(context)
            if (active?.id != current.id) return@launch
            if (!MailStore.putMe(me, context, current.id)) return@launch
            if (!SessionStore.isCurrent(context, current.id)) return@launch
            applyAccount(me)
        }
    }

    private fun applyAccount(me: com.grapsee.grapmail.data.MailMeResponse) {
        _state.update { it.copy(
            accountName = me.name,
            accountAddress = me.address,
            accountStatus = me.status,
            memberSince = me.memberSince,
        ) }
    }

    // ── list ─────────────────────────────────────────────────────────────────

    fun open(box: MailBox) {
        if (_state.value.box == box) return
        reconcileJob?.cancel()
        loadedBoxes.add(box)
        _state.update { it.copy(box = box, selection = emptySet(), rows = emptyList(),
            pages = 0, loaded = 0, total = 0, advScope = 0, loading = true,
            loadingMore = false, noMailbox = false, fatal = null, staleError = null, actionError = null,
            appendError = null, endOfPages = false) }
        load(replace = true, reuseRecentFolder = true, forceCounts = false)
    }

    /// Fetch the current box when it has never been fetched. Called on entry to
    /// the home screen — see `loadedBoxes` for why this is not just `load()`.
    fun ensureLoaded() {
        if (snapshotMode) return
        if (loadedBoxes.contains(_state.value.box)) return
        loadedBoxes.add(_state.value.box)
        viewModelScope.launch {
            // `Application.onCreate` starts the disk read, but it is asynchronous.
            // Let that local read finish before the first page load so cached mail
            // wins first paint instead of losing a race to the network response.
            MailStore.awaitDiskReady()
            reproject()
            load(replace = true)
        }
    }

    private var lastFirstPageAttempt: Long? = null

    fun refreshOnResume(atTop: Boolean) {
        if (snapshotMode || !canRefreshInBackground(atTop)) return
        val lastAttempt = lastFirstPageAttempt ?: return
        if (android.os.SystemClock.elapsedRealtime() - lastAttempt >= 60_000) {
            load(forceCounts = false)
        }
    }

    suspend fun acceptPoll(result: MailPollWorker.PollResult, atTop: Boolean) {
        if (snapshotMode || !SessionStore.isCurrent(getApplication(), result.sessionId)) return
        val previous = _state.value
        val inbox = result.stats.inbox
        val changed = inbox?.unread?.let { it != previous.unreadCount } == true ||
            (previous.box == MailBox.Inbox && inbox?.total?.let { it != previous.total } == true)
        if (!MailStore.putStats(result.stats, getApplication(), result.sessionId)) return
        if (!SessionStore.isCurrent(getApplication(), result.sessionId)) return
        countsLoadedAt = android.os.SystemClock.elapsedRealtime()
        _state.update { it.withFolderCounts(result.stats) }
        if (changed && canRefreshInBackground(atTop) && _state.value.box == MailBox.Inbox) {
            load(forceCounts = false)
        }
    }

    private fun canRefreshInBackground(atTop: Boolean): Boolean {
        val current = _state.value
        return atTop && loadJob?.isActive != true &&
            searchTerm == null && current.online != false && current.pages <= 1 && !current.selecting
    }

    /**
     * Typing. Debounced, and a term shorter than 3 characters never leaves the
     * device: a one-character `q` scans the whole mailbox server-side
     * (`grapmail.ts:688`), so every keystroke would be a full-table read.
     */
    fun query(text: String) {
        val previous = _state.value.query
        if (previous == text) return
        _state.update { it.copy(query = text) }
        if (previous.trim().takeIf { it.length >= 3 } == text.trim().takeIf { it.length >= 3 }) return
        loadJob?.cancel()
        projectionGeneration++
        _state.update {
            it.copy(rows = emptyList(), selection = emptySet(), pages = 0, loaded = 0,
                total = 0, advScope = 0, loading = true, loadingMore = false,
                endOfPages = false, noMailbox = false, appendError = null, fatal = null, staleError = null)
        }
        load(replace = true)
    }

    fun setSortAndFilter(sort: MailSort, filter: MailFilter) {
        val current = _state.value
        if (current.sort == sort && current.filter == filter) return
        _state.update { it.copy(sort = sort, filter = filter) }
        viewModelScope.launch { reproject() }
    }

    /**
     * Swap the active signed-in account and reload everything it owns. The
     * store clears the mailbox caches on the switch — list, thread cache, disk
     * snapshot are per-account — so the fresh load reads the new account's
     * mail, never the previous one's.
     */
    fun switchAccount(address: String, onFailed: () -> Unit, onSwitched: () -> Unit) {
        viewModelScope.launch {
            val context = getApplication<Application>()
            val switched = try {
                SessionStore.switchTo(context, address)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
            if (!switched) {
                onFailed()
                return@launch
            }
            loadJob?.cancel()
            onSwitched()
            com.grapsee.grapmail.logic.PushSync.registerAsync(context)
        }
    }

    suspend fun accountUnreads(
        sessions: List<com.grapsee.grapmail.data.SessionSnapshot>,
    ): Map<String, Int?> = kotlinx.coroutines.coroutineScope {
        sessions.map { snapshot ->
            async {
                val unread = try {
                    Api.parkedAccountUnread(snapshot.token)
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
                snapshot.address to unread
            }
        }.awaitAll().toMap()
    }

    /**
     * Load a page. `replace` restarts the box (refresh, new search, new box);
     * otherwise the page is appended, which is what makes scrolling cheap.
     */
    fun load(replace: Boolean = true, reuseRecentFolder: Boolean = false, forceCounts: Boolean = true) {
        if (snapshotMode) return
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val box = _state.value.box
            val term = searchTerm
            val page = if (replace) 1 else _state.value.pages + 1

            // Show the spinner only when there is nothing to show. A refresh over
            // an existing list must not blank it — the hub's defect, designed out
            // here rather than rediscovered.
            if (replace && !_state.value.hasRows) _state.update { it.copy(loading = true, staleError = null) }
            if (!replace) _state.update { it.copy(loadingMore = true, appendError = null) }

            val context = getApplication<Application>()
            val session = com.grapsee.grapmail.data.SessionStore.snapshot(context)
            if (session == null) {
                // The generation moves here too. This is an exit from a load, and the
                // refresh gesture waits on precisely that signal; leaving it out
                // parks an indeterminate spinner over the list for the rest of the
                // screen's life the moment a session has expired.
                _state.update { it.copy(loading = false, loadingMore = false,
                    fatal = CoreStrings.get(R.string.core_sign_in_again) { "Sign in again." }, settleGeneration = it.settleGeneration + 1) }
                return@launch
            }

            // Not `runCatching`: it swallows `CancellationException` like any other
            // Throwable. A box switch or a new search cancels the previous read,
            // which should leave error reporting to the request that replaced it.
            try {
                if (replace && !_state.value.hasRows) {
                    val cached = MailStore.page(box, term)
                    if (cached != null && term == searchTerm) {
                        reproject()
                        if (term != searchTerm) return@launch
                        val age = System.currentTimeMillis() - cached.loadedAtMillis
                        if (reuseRecentFolder && term == null && age in 0L..15_000L) {
                            _state.update { it.copy(loading = false,
                                settleGeneration = it.settleGeneration + 1) }
                            refreshCounts(session, force = false)
                            return@launch
                        }
                        _state.update { it.copy(loading = false) }
                    }
                }
                if (term != searchTerm) return@launch
                if (replace && term == null) lastFirstPageAttempt = android.os.SystemClock.elapsedRealtime()
                val resp = Api.mailInbox(session.token, box, page = page, q = term)
                if (term != searchTerm) return@launch
                val addedRows = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    if (!SessionStore.isCurrent(context, session.id)) return@withContext null
                    MailStore.putPage(box, term, resp, replace, context, session.id)
                } ?: return@launch
                if (!SessionStore.isCurrent(context, session.id)) return@launch
                if (term != searchTerm) return@launch
                reproject()
                if (term != searchTerm) return@launch
                _state.update { it.copy(loading = false, loadingMore = false, noMailbox = false, fatal = null,
                    staleError = null, appendError = null, endOfPages = !addedRows,
                    settleGeneration = it.settleGeneration + 1) }
                if (replace && term == null) refreshCounts(session, force = forceCounts)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e            // superseded: the read that replaced this one reports
            } catch (e: Exception) {
                if (term != searchTerm) return@launch
                val noBox = (e as? ApiException)?.code == "NO_MAILBOX"
                val msg = mailReason(e)
                if (!replace && !noBox) {
                    _state.update { it.copy(loadingMore = false, appendError = msg,
                        settleGeneration = it.settleGeneration + 1) }
                    return@launch
                }
                _state.update { cur ->
                    cur.copy(
                        loading = false, loadingMore = false,
                        noMailbox = noBox,
                        // With rows on screen this is a stale list, not an
                        // empty one. Without them it is the error screen.
                        staleError = if (cur.hasRows) msg else null,
                        fatal = if (cur.hasRows || noBox) null else msg,
                        settleGeneration = cur.settleGeneration + 1,
                    )
                }
                if (noBox) _state.update { it.copy(rows = emptyList(), loaded = 0, total = 0) }
            }
        }
    }

    private var countsJob: Job? = null
    private var countsLoadedAt: Long? = null

    private fun refreshCounts(session: com.grapsee.grapmail.data.SessionSnapshot, force: Boolean) {
        if (countsJob?.isActive == true) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (!force && countsLoadedAt?.let { now - it < 30_000L } == true) return
        countsJob = viewModelScope.launch {
            val stats = try {
                Api.mailStats(session.token)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                return@launch
            }
            if (!SessionStore.isCurrent(getApplication(), session.id)) return@launch
            if (!MailStore.putStats(stats, getApplication(), session.id)) return@launch
            if (!SessionStore.isCurrent(getApplication(), session.id)) return@launch
            countsLoadedAt = android.os.SystemClock.elapsedRealtime()
            _state.update { it.withFolderCounts(stats) }
        }
    }

    fun loadMore() {
        if (loadJob?.isActive == true ||
            projectedTerm != searchTerm || !_state.value.canLoadMore
        ) return
        load(replace = false)
    }

    /** Wait for the current request to finish before attempting automatic pagination. */
    suspend fun loadMoreWhenReady() {
        loadJob?.join()
        if (_state.value.appendError == null) loadMore()
    }

    /**
     * Re-derive the visible rows from what is loaded. Never a network call — this
     * runs on filter and sort changes, which are local operations.
     */
    private var projectionGeneration = 0L

    private suspend fun reproject() {
        val generation = ++projectionGeneration
        val s = _state.value
        val term = searchTerm
        val cache = MailStore.page(s.box, term)
        val total = cache?.total ?: s.total
        val rows = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            var rows = cache?.messages ?: s.rows

            if (s.filter == MailFilter.Unread) rows = rows.filterNot { it.isRead }

            // The advanced filters run here, on the loaded pages, before the sort.
            // Blank fields are absent filters, not empty-string matches: a screen
            // that sent "" at the server would match nothing, and one that matched
            // "" here would hide mail the person never meant to exclude.
            val advOn = s.advFrom.isNotBlank() || s.advTo.isNotBlank() ||
                s.advSubject.isNotBlank() || s.advFiles ||
                s.advAfter.isNotBlank() || s.advBefore.isNotBlank()
            if (advOn) {
                val from = s.advFrom.trim()
                val to = s.advTo.trim()
                val subject = s.advSubject.trim()
                val after = s.advAfter.trim()
                val before = s.advBefore.trim()
                rows = rows.filter { m ->
                    (from.isEmpty() || (m.from?.display ?: "").contains(from, ignoreCase = true)) &&
                    (to.isEmpty() || m.to.any { it.contains(to, ignoreCase = true) } ||
                        m.cc.any { it.contains(to, ignoreCase = true) }) &&
                    (subject.isEmpty() || (m.subject ?: "").contains(subject, ignoreCase = true)) &&
                    (!s.advFiles || m.hasAttachments) &&
                    (after.isEmpty() || (m.createdAt ?: "").take(10) >= after) &&
                    (before.isEmpty() || (m.createdAt ?: "").take(10) <= before)
                }
            }

            when (s.sort) {
                // The server's own order: covers the whole box, not just the pages.
                MailSort.Newest -> rows
                MailSort.Oldest -> rows.reversed()
                MailSort.SenderAsc, MailSort.SenderDesc, MailSort.SubjectAsc, MailSort.SubjectDesc -> {
                    val sender = s.sort == MailSort.SenderAsc || s.sort == MailSort.SenderDesc
                    val descending = s.sort == MailSort.SenderDesc || s.sort == MailSort.SubjectDesc
                    val keyed = rows.map { row ->
                        row to (if (sender) row.from?.display.orEmpty() else row.subject.orEmpty()).lowercase()
                    }
                    (if (descending) keyed.sortedByDescending { it.second } else keyed.sortedBy { it.second })
                        .map { it.first }
                }
            }
        }

        val stats = MailStore.stats()
        val current = _state.value
        if (generation != projectionGeneration || current.box != s.box || searchTerm != term ||
            current.filter != s.filter || current.sort != s.sort
        ) return
        if (cache != null) projectedTerm = term
        _state.update {
            it.copy(
                rows = rows,
                total = total,
                loaded = cache?.messages?.size ?: it.loaded,
                pages = cache?.pages ?: it.pages,
                advScope = cache?.messages?.size ?: it.loaded,
            ).withFolderCounts(stats)
        }
    }

    private fun MailboxUiState.withFolderCounts(stats: com.grapsee.grapmail.data.MailStatsResponse?) =
        copy(
            // Each stays null when the server did not answer it. A null draws no
            // badge; a 0 would claim an empty folder.
            unreadCount = stats?.inbox?.unread,
            statsSent = stats?.sent,
            statsDrafts = stats?.drafts,
            statsSpam = stats?.spam,
            statsTrash = stats?.trash,
            statsStarred = stats?.starred,
            statsArchive = stats?.archive,
            statsOthers = stats?.others,
            statsSnoozed = stats?.snoozed,
        )

    // ── selection ────────────────────────────────────────────────────────────

    fun toggleSelect(id: String) = _state.update {
        val next = it.selection.toMutableSet()
        if (!next.add(id)) next.remove(id)
        it.copy(selection = next)
    }

    fun dismissActionError() = _state.update { it.copy(actionError = null) }

    fun clearSelection() = _state.update { it.copy(selection = emptySet()) }

    fun selectAll() = _state.update { it.copy(selection = it.rows.map { r -> r.id }.toSet()) }

    // ── actions ──────────────────────────────────────────────────────────────

    /**
     * Apply one action to the selected messages.
     *
     * Filing invalidates the *destination* box rather than inserting into it: the
     * app cannot know where the server put the row in that box's order, and
     * inventing a position would show mail the server does not list there.
     */
    fun act(action: MailAction, until: String? = null) {
        val ids = _state.value.selection.toList()
        if (ids.isEmpty() || _state.value.busy || pendingRowActions.isNotEmpty()) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            val app = getApplication<Application>()
            val session = SessionStore.snapshot(app) ?: run {
                _state.update { it.copy(busy = false, actionError = CoreStrings.get(R.string.core_sign_in_again) { "Sign in again." }) }
                return@launch
            }
            // One request per message, run serially, made a selection of twenty
            // pay twenty round trips with the toolbar locked the whole time. The
            // writes are independent, so they run four at a time — same
            // per-message answers, same per-success local applies, a selection
            // that settles in a fraction of the wall clock. Four, not twenty,
            // because the server rate-limits writes and a burst that trips the
            // limit would fail the very actions the parallelism was meant to
            // speed up. `viewModelScope` is Main-confined, so the callbacks that
            // mutate `done` and `failure` stay single-threaded — only the
            // requests themselves wait in parallel.
            val writePermits = Semaphore(4)
            var failure: String? = null
            val done = mutableListOf<String>()
            // Whether one accepted write removes that row from the screen: filing
            // takes the message out of every box's view, and a restore-style
            // action takes it out of the box it is being seen in. Rows leave as
            // their own write lands, not when the whole selection has settled.
            val removesRow = actionRemovesFromBox(action, _state.value.box)
            coroutineScope {
                ids.map { id ->
                    async {
                        writePermits.withPermit {
                            try {
                                if (!SessionStore.isCurrent(app, session.id)) return@withPermit
                                Api.mailAction(session.token, id, action, until)
                                if (!SessionStore.isCurrent(app, session.id)) return@withPermit
                                done.add(id)
                                applyLocally(id, action, session.id)
                                if (!SessionStore.isCurrent(app, session.id)) return@withPermit
                                _state.update { s ->
                                    if (removesRow) s.copy(
                                        selection = s.selection - id,
                                        rows = s.rows.filterNot { it.id == id },
                                    ) else s.copy(selection = s.selection - id)
                                }
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                failure = failure ?: (e.message ?: CoreStrings.get(R.string.core_action_failed) { "That action didn't go through." })
                            }
                        }
                    }
                }.awaitAll()
            }
            if (!SessionStore.isCurrent(app, session.id)) return@launch
            if (done.isNotEmpty()) invalidateFor(action, session.id)
            if (!SessionStore.isCurrent(app, session.id)) return@launch
            _state.update { it.copy(busy = false, selection = it.selection - done, actionError = failure) }
            // Same rule as the undo below, and the same rule iOS's `act`
            // learned: the tap belongs to the write. A partial failure is a
            // failure — some mail did not move, and a success buzz would say it
            // all did.
            if (failure == null) {
                when (action) {
                    MailAction.Star, MailAction.Unstar,
                    MailAction.Read, MailAction.Unread -> GMHaptics.marking()
                    else -> GMHaptics.filing()
                }
            } else GMHaptics.failure()
            if (action == MailAction.Snooze) {
                // Only the messages the server accepted get an undo. Offering one
                // for a message whose snooze failed would unsnooze mail that is
                // still in the inbox and say it had been postponed.
                _state.update { s ->
                    if (done.isEmpty()) s else s.copy(
                        snoozeUndoIds = done,
                        snoozeUndoNote = snoozeNote(done.size, until),
                    )
                }
            } else if (action != MailAction.Unsnooze) {
                // Any other filing action supersedes the snooze offer. An
                // unsnooze keeps it deliberately: a partial undo leaves the rest
                // postponed, and the note lists what still is.
                _state.update { it.copy(snoozeUndoIds = emptyList(), snoozeUndoNote = null) }
            }
            // The filing undo, same rule as the snooze pair: only the ids the
            // server accepted, and only for the six actions that have a real
            // inverse route. Read/star do not raise it -- their rows stay on
            // screen with their own toggle.
            val inv = action.inverse()
            _state.update { s ->
                if (inv == null || done.isEmpty()) s.copy(undoIds = emptyList(),
                    undoInverse = null, undoNote = null)
                else s.copy(undoIds = done, undoInverse = inv,
                    undoNote = action.pastLine(done.size))
            }
            if (done.isNotEmpty() && MailHandledToday.counts(action)) {
                MailHandledToday.record(app, session.address, done)
            }
            if (done.isEmpty()) return@launch
            // Every accepted write already patched MailStore and the visible
            // rows above. Re-downloading page 1 here made one toolbar action
            // become N writes + one list read (+ stats elsewhere), and the
            // second render visibly chased the optimistic one. Re-project only
            // the actions whose rows stay in this box; filing rows are already
            // gone, and invalidated destination boxes refetch when opened.
            when (action) {
                MailAction.Read, MailAction.Unread -> reproject()
                MailAction.Star, MailAction.Unstar -> {
                    if (!removesRow) reproject()
                }
                else -> scheduleReconciliation()
            }
        }
    }

    /** The undo line, with the instant the server was told to hold the mail until. */
    private fun snoozeNote(count: Int, until: String?): String {
        val when_ = until?.let { raw ->
            runCatching {
                java.time.format.DateTimeFormatter.ofPattern("EEE, d MMM · h:mm a")
                    .format(java.time.ZonedDateTime.parse(raw)
                        .withZoneSameInstant(java.time.ZoneId.systemDefault()))
            }.getOrNull()
        }
        val head = CoreStrings.plural(R.plurals.core_snoozed_messages, count, count) {
            if (count == 1) "Snoozed 1 message" else "Snoozed $count messages"
        }
        return if (when_ != null) CoreStrings.get(R.string.core_snoozed_until, head, when_) { "$head until $when_" } else head
    }

    /**
     * Take the mail back out of snooze, for the ids this session just postponed.
     *
     * The banner exists because the row that was snoozed disappears from the inbox
     * the instant the action succeeds: without a record here, "undo" would have had
     * nothing to name. The Snoozed box is the other way in, and it needs no state —
     * the server already knows which mail is waiting, so `actOn(id, Unsnooze)` on a
     * row in that box is the permanent path. This is the immediate one.
     */
    /**
     * Runs one write per id in parallel, bounded by the same four permits the
     * bulk action path uses, and reports the ids whose write landed plus the
     * first failure. The undo, restore and delete paths used to issue their
     * writes serially while `busy` held the toolbar: a twenty-item undo was
     * twenty round trips with the UI locked.
     *
     * `write` throws on failure — a non-cancellation exception is recorded as
     * the run's first failure and costs that id its place in the done list.
     * A null [session] skips the is-current guard (paths that authenticate by
     * token alone).
     */
    private suspend fun parallelWrites(
        ids: List<String>,
        session: SessionSnapshot?,
        app: android.app.Application,
        defaultFailure: String = CoreStrings.get(R.string.core_action_failed) { "That action didn't go through." },
        write: suspend (String) -> Unit,
    ): Pair<List<String>, String?> {
        if (ids.isEmpty()) return emptyList<String>() to null
        val permits = Semaphore(4)
        val done = java.util.Collections.synchronizedList(mutableListOf<String>())
        var failure: String? = null
        coroutineScope {
            ids.map { id ->
                async {
                    permits.withPermit {
                        try {
                            if (session != null && !SessionStore.isCurrent(app, session.id)) return@withPermit
                            write(id)
                            done.add(id)
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            failure = failure ?: (e.message ?: defaultFailure)
                        }
                    }
                }
            }.awaitAll()
        }
        return done.toList() to failure
    }

    fun undoSnooze() {
        val ids = _state.value.snoozeUndoIds
        if (ids.isEmpty() || _state.value.busy || pendingRowActions.isNotEmpty()) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            val app = getApplication<Application>()
            val session = SessionStore.snapshot(app) ?: run {
                _state.update { it.copy(busy = false, actionError = CoreStrings.get(R.string.core_sign_in_again) { "Sign in again." }) }
                return@launch
            }
            val (restored, failure) = parallelWrites(ids, session, app) { id ->
                Api.mailAction(session.token, id, MailAction.Unsnooze, null)
            }
            if (!SessionStore.isCurrent(app, session.id)) return@launch
            if (restored.isNotEmpty()) invalidateFor(MailAction.Unsnooze, session.id)
            MailHandledToday.forget(app, session.address, restored)
            if (!SessionStore.isCurrent(app, session.id)) return@launch
            _state.update { s ->
                s.copy(
                    busy = false,
                    // Only the messages that did NOT come back stay offered. Keeping
                    // the whole list on a partial failure would make the next Undo
                    // re-send the action for mail that is already back in the inbox,
                    // and reporting `restored.size` from the full list would count
                    // them twice.
                    snoozeUndoIds = s.snoozeUndoIds - restored,
                    snoozeUndoNote = when {
                        failure != null -> CoreStrings.get(R.string.core_partial_came_back, restored.size, ids.size, failure.orEmpty()) { "${restored.size} of ${ids.size} came back. $failure" }
                        else -> null
                    },
                    actionError = failure,
                )
            }
            if (restored.isNotEmpty()) load(replace = true)
        }
    }

    fun dismissSnoozeUndo() {
        _state.update { it.copy(snoozeUndoIds = emptyList(), snoozeUndoNote = null) }
    }

    /**
     * Reverse the last filing, for exactly the ids the server accepted then.
     *
     * The inverse is another `PATCH /message/:id/:action` -- the route is
     * reversible by shape (archive/unarchive, spam/unspam, trash/restore are
     * its own pairs) -- so this is a real path back, not a local reshuffle of
     * rows the server already moved. A partial failure keeps offering the
     * ones that did NOT go back, same as the snooze undo.
     */
    fun undoFiling() {
        val ids = _state.value.undoIds
        val inv = _state.value.undoInverse
        if (ids.isEmpty() || inv == null || _state.value.busy || pendingRowActions.isNotEmpty()) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            val app = getApplication<Application>()
            val session = SessionStore.snapshot(app) ?: run {
                _state.update { it.copy(busy = false, actionError = CoreStrings.get(R.string.core_sign_in_again) { "Sign in again." }) }
                return@launch
            }
            val (redone, failure) = parallelWrites(ids, session, app) { id ->
                Api.mailAction(session.token, id, inv, null)
                applyLocally(id, inv, session.id)
            }
            if (!SessionStore.isCurrent(app, session.id)) return@launch
            if (redone.isNotEmpty()) invalidateFor(inv, session.id)
            // Mail that came back is no longer "handled today".
            MailHandledToday.forget(app, session.address, redone)
            if (!SessionStore.isCurrent(app, session.id)) return@launch
            _state.update { s ->
                val left = s.undoIds - redone
                s.copy(
                    busy = false,
                    undoIds = left,
                    undoInverse = if (left.isEmpty()) null else s.undoInverse,
                    undoNote = when {
                        failure != null -> CoreStrings.get(R.string.core_partial_reversed, redone.size, ids.size, failure.orEmpty()) { "${redone.size} of ${ids.size} reversed. $failure" }
                        else -> null
                    },
                    actionError = failure,
                )
            }
            if (redone.isNotEmpty()) load(replace = true)
        }
    }

    fun dismissUndo() {
        _state.update { it.copy(undoIds = emptyList(), undoInverse = null, undoNote = null) }
    }

    /** Write the advanced filters and re-project. No network call: these run
     *  on the loaded pages, which is what the sheet's scope line says. */
    fun setAdvanced(from: String, to: String, subject: String, files: Boolean,
                    after: String, before: String) {
        _state.update { it.copy(advFrom = from, advTo = to, advSubject = subject,
            advFiles = files, advAfter = after, advBefore = before) }
        viewModelScope.launch { reproject() }
    }

    fun clearAdvanced() = setAdvanced("", "", "", false, "", "")

    private fun actionRemovesFromBox(action: MailAction, box: MailBox): Boolean = when (action) {
        MailAction.Archive -> box != MailBox.Starred && box != MailBox.All && box != MailBox.Archive
        MailAction.Trash -> box != MailBox.Starred && box != MailBox.Trash
        MailAction.Spam -> box != MailBox.Starred && box != MailBox.Spam
        MailAction.Snooze -> box == MailBox.Inbox
        MailAction.Unstar -> box == MailBox.Starred
        MailAction.Restore -> box == MailBox.Trash
        MailAction.Unarchive -> box == MailBox.Archive
        MailAction.Unspam -> box == MailBox.Spam
        MailAction.Unsnooze -> box == MailBox.Snoozed
        else -> false
    }

    private val pendingRowActions = mutableSetOf<String>()

    fun actOn(id: String, action: MailAction, onOutcome: ((String?) -> Unit)? = null) =
        actOnRow(id, action, null, onOutcome)

    /**
     * One row's snooze, from a swipe set to Snooze (Settings → Swipe actions):
     * the same optimistic single-row path as [actOn], carrying the instant
     * the snooze sheet picked. The bulk path ([act]) stays for selections.
     */
    fun snoozeOn(id: String, until: String, onOutcome: ((String?) -> Unit)? = null) =
        actOnRow(id, MailAction.Snooze, until, onOutcome)

    private fun actOnRow(id: String, action: MailAction, until: String?, onOutcome: ((String?) -> Unit)?) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val session = SessionStore.snapshot(app)
            if (session == null) {
                onOutcome?.invoke(CoreStrings.get(R.string.core_signed_out_not_saved) { "You are signed out, so this could not be saved." })
                return@launch
            }
            if (_state.value.busy || !pendingRowActions.add(id)) {
                onOutcome?.invoke(CoreStrings.get(R.string.core_action_in_progress) { "A message action is already in progress." })
                return@launch
            }
            try {
                // ── Optimistic first paint ──────────────────────────────────────
                // The row answers the gesture before the network does: the flag
                // flips in place, or the filed row leaves the screen, in the same
                // frame as the swipe. The server's answer is still the truth —
                // a refused write re-reads the box below, the row comes back,
                // and the error names what did not go through. Nothing here
                // claims a delivery: the undo banner is raised only after the
                // server accepted, the same rule the bulk path keeps.
                applyLocally(id, action, session.id)
                if (!SessionStore.isCurrent(app, session.id)) return@launch
                val box = _state.value.box
                val removesRow = actionRemovesFromBox(action, box)
                if (removesRow) {
                    _state.update { s -> s.copy(rows = s.rows.filterNot { it.id == id }) }
                } else {
                    val read = when (action) {
                        MailAction.Read -> true
                        MailAction.Unread -> false
                        else -> null
                    }
                    val starred = when (action) {
                        MailAction.Star -> true
                        MailAction.Unstar -> false
                        else -> null
                    }
                    if (read != null || starred != null) {
                        _state.update { s -> s.copy(rows = s.rows.map {
                            if (it.id == id) it.copy(
                                isRead = read ?: it.isRead,
                                isStarred = starred ?: it.isStarred,
                            ) else it
                        }) }
                    }
                }
                // The swipe is the one filing the person cannot see land (the row
                // is already off screen), so the tap is the feedback — it fires
                // with the movement now, and a refusal corrects it below.
                when (action) {
                    MailAction.Star, MailAction.Unstar,
                    MailAction.Read, MailAction.Unread -> GMHaptics.marking()
                    else -> GMHaptics.filing()
                }
                try {
                    Api.mailAction(session.token, id, action, until)
                    if (!SessionStore.isCurrent(app, session.id)) return@launch
                    // Inbox Zero's "You handled N emails today" (MailHandledToday):
                    // counted once the server accepted, like the haptic's truth.
                    if (MailHandledToday.counts(action)) MailHandledToday.record(app, session.address, listOf(id))
                    invalidateFor(action, session.id)
                    if (!SessionStore.isCurrent(app, session.id)) return@launch
                    // A single-message action supersedes the undo offer for THAT
                    // message. Without this, snooze three, swipe one of them to
                    // Trash, press Undo, and the trashed message is
                    // unsnoozed too -- `act()` clears the offer for bulk actions but this path had no
                    // equivalent, so the banner outlived the mail it described.
                    _state.update { s ->
                        if (!s.snoozeUndoIds.contains(id)) s
                        else {
                            val left = s.snoozeUndoIds - id
                            s.copy(snoozeUndoIds = left,
                                snoozeUndoNote = if (left.isEmpty()) null else s.snoozeUndoNote)
                        }
                    }
                    // A swipe is the most common filing there is, and the mail
                    // leaves the screen the instant it succeeds -- so the banner
                    // must offer the reverse here too, or the undo would exist
                    // only for selections and the single most undoable action
                    // would have no path back. Raised here, after the server
                    // accepted — never on the optimistic frame.
                    val inv = action.inverse()
                    _state.update { s ->
                        if (inv == null) s else s.copy(
                            undoIds = listOf(id), undoInverse = inv,
                            undoNote = action.pastLine(1),
                        )
                    }
                    // The accepted write is already visible. Re-project flags
                    // in place; filing schedules one delayed page-one/stat read
                    // to rebase totals and future offsets without blocking the
                    // gesture that moved the row.
                    if (action == MailAction.Star || action == MailAction.Unstar ||
                        action == MailAction.Read || action == MailAction.Unread
                    ) reproject() else scheduleReconciliation()
                    onOutcome?.invoke(null)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (!SessionStore.isCurrent(app, session.id)) return@launch
                    GMHaptics.failure()
                    // The write was refused, so the optimistic move is not the
                    // truth. Re-read the box — the row returns exactly where
                    // the server says it is — and say what failed.
                    loadedBoxes.remove(_state.value.box)
                    MailStore.invalidate(_state.value.box)
                    load(forceCounts = false)
                    val error = (e as? ApiException)?.message ?: CoreStrings.get(R.string.core_action_failed) { "That action didn't go through." }
                    _state.update { it.copy(actionError = error) }
                    onOutcome?.invoke(error)
                }
            } finally {
                pendingRowActions.remove(id)
            }
        }
    }

    private suspend fun applyLocally(id: String, action: MailAction, sessionId: String? = null) {
        val read = when (action) {
            MailAction.Read -> true
            MailAction.Unread -> false
            else -> null
        }
        val starred = when (action) {
            MailAction.Star -> true
            MailAction.Unstar -> false
            else -> null
        }
        if (read != null || starred != null) {
            MailStore.patchFlags(id, read = read, starred = starred,
                sessionContext = getApplication(), sessionId = sessionId)
            if (sessionId != null && !SessionStore.isCurrent(getApplication(), sessionId)) return
            _thread.update { state ->
                val index = state.messages.indexOfFirst { it.id == id }
                if (index < 0) state else {
                    val messages = state.messages.toMutableList()
                    val message = messages[index]
                    messages[index] = message.copy(
                        isRead = read ?: message.isRead,
                        isStarred = starred ?: message.isStarred,
                    )
                    state.copy(messages = messages)
                }
            }
        } else {
            when (action) {
                MailAction.Trash, MailAction.Archive, MailAction.Spam, MailAction.Snooze ->
                    if (actionRemovesFromBox(action, _state.value.box)) {
                        MailStore.remove(id, _state.value.box, getApplication(), sessionId)
                    }
                else -> Unit
            }
        }
    }

    private suspend fun invalidateFor(action: MailAction, sessionId: String? = null) {
        val context = getApplication<Application>()
        if (sessionId != null && !SessionStore.isCurrent(context, sessionId)) return
        when (action) {
            MailAction.Star, MailAction.Unstar -> {
                loadedBoxes.remove(MailBox.Starred)
                MailStore.invalidate(MailBox.Starred, context, sessionId)
            }
            MailAction.Trash -> {
                MailStore.invalidate(MailBox.Trash, context, sessionId)
                MailStore.invalidate(MailBox.All, context, sessionId)
            }
            MailAction.Archive -> MailStore.invalidate(MailBox.Archive, context, sessionId)
            MailAction.Spam -> {
                MailStore.invalidate(MailBox.Spam, context, sessionId)
                MailStore.invalidate(MailBox.All, context, sessionId)
            }
            MailAction.Restore, MailAction.Unarchive, MailAction.Unspam ->
                MailStore.invalidateAllBoxes(context, sessionId)
            // A snooze moves the message out of the inbox's view and into the
            // snoozed box's (`grapmail-boxes.ts:178` lists it over every folder),
            // so both listings are wrong the moment the action succeeds and
            // neither may be shown from the cache it just invalidated.
            MailAction.Snooze -> MailStore.invalidate(MailBox.Snoozed, context, sessionId)
            // Undoing a snooze returns the mail to the listing it was hidden from,
            // which is the inbox — so that is the box that must be re-read, and the
            // snoozed box loses it at the same moment.
            MailAction.Unsnooze -> {
                MailStore.invalidate(MailBox.Inbox, context, sessionId)
                MailStore.invalidate(MailBox.Snoozed, context, sessionId)
            }
            else -> Unit
        }
    }

    /**
     * Permanent destruction, from Trash only. Separate from [act] because it is
     * the one action that cannot be undone and therefore never rides along with a
     * bulk "delete" — the reference's Delete button trashes; this is the second,
     * explicit step the design's confirmation screen is for.
     */
    fun deletePermanently(messageId: String? = null, onResult: (String?) -> Unit = {}) {
        val current = _state.value
        val ids = messageId?.let { listOf(it) } ?: current.selection.toList()
        val blocked = when {
            current.box != MailBox.Trash || ids.isEmpty() ->
                CoreStrings.get(R.string.core_message_not_deleted) { "That message could not be deleted." }
            current.busy || pendingRowActions.isNotEmpty() ->
                CoreStrings.get(R.string.core_action_in_progress) { "A message action is already in progress." }
            else -> null
        }
        if (blocked != null) {
            _state.update { it.copy(actionError = blocked) }
            onResult(blocked)
            return
        }
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            val app = getApplication<Application>()
            val session = SessionStore.snapshot(app) ?: run {
                val reason = CoreStrings.get(R.string.core_sign_in_again) { "Sign in again." }
                _state.update { it.copy(busy = false, actionError = reason) }
                onResult(reason)
                return@launch
            }
            val (removedIds, failure) = parallelWrites(ids, session, app, defaultFailure = CoreStrings.get(R.string.core_message_not_deleted) { "That message could not be deleted." }) { id ->
                Api.mailDeletePermanent(session.token, id)
                MailStore.remove(id, MailBox.Trash, app, session.id)
                MailStore.forgetBody(id, app, session.id)
                // The message is gone, so its label pairs are gone with it.
                // Left in the map they would be resurrected if the same id
                // ever appeared again, showing a tick for mail that does not
                // exist — and the next read would say nothing about it.
                MailStore.forgetAssignments(id, app, session.id)
            }
            if (!SessionStore.isCurrent(app, session.id)) {
                _state.update { it.copy(busy = false) }
                return@launch
            }
            val removed = removedIds.toSet()
            if (removed.isNotEmpty()) {
                MailHandledToday.record(app, session.address, removed)
            }
            _state.update {
                it.copy(busy = false, selection = it.selection - removed, actionError = failure,
                    rows = it.rows.filterNot { row -> row.id in removed })
            }
            if (removed.isNotEmpty()) load(replace = true)
            onResult(failure)
        }
    }

    /**
     * Read the account's label pairs, if that has not already happened.
     *
     * Asked once per session, not once per sheet opening: the route returns the
     * whole set, so a second call buys nothing the first one did not already
     * contain, and a sheet that re-read on every appearance inherits the hub's
     * defect — a failed refresh that reads as a failed load.
     */
    fun ensureAssignments() {
        if (_state.value.labelsRead != AssignmentsRead.Read && !_labels.value.loading) refreshLabels()
        // A note from the previous selection must not be sitting there when the
        // sheet opens for a different set of messages.
        _state.update { it.copy(labelNote = null) }
        when (_state.value.assignmentsRead) {
            AssignmentsRead.Reading -> return
            AssignmentsRead.Read -> refreshMarks()
            else -> loadAssignments()
        }
    }

    private fun loadAssignments() {
        val ids = _state.value.selection.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val context = getApplication<Application>()
            val session = SessionStore.snapshot(context) ?: return@launch
            _state.update { it.copy(assignmentsRead = AssignmentsRead.Reading, labelNote = null) }
            runCatching { Api.mailLabelAssignments(session.token) }
                .onSuccess {
                    if (!MailStore.putAssignments(it.assignments, context, session.id)) return@launch
                    if (!SessionStore.isCurrent(context, session.id)) return@launch
                    _state.update { s -> s.copy(assignmentsRead = AssignmentsRead.Read) }
                    applyMarks()
                }
                .onFailure { e ->
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    if (!SessionStore.isCurrent(context, session.id)) return@launch
                    // Either way the flag has to leave `Reading`, or a second failure
                    // is impossible to notice: `ensureAssignments` short-circuits on
                    // Reading, so a state left there silently stops every later read
                    // for the rest of the session and the sheet keeps drawing marks
                    // it computed from an empty map.
                    //
                    // With a cached map the marks already on screen stay (a refresh
                    // may not blank what is displayed) and the state resolves to Read,
                    // which is the truth about the cache; without one, Failed, which is
                    // the honest unknown. Both report the failure.
                    val hadMap = MailStore.assignments() != null
                    _state.update { s ->
                        s.copy(
                            assignmentsRead = if (hadMap) AssignmentsRead.Read else AssignmentsRead.Failed,
                            staleError = e.message ?: CoreStrings.get(R.string.core_labels_not_read) { "The labels could not be read." },
                        )
                    }
                    if (hadMap) applyMarks()
                }
        }
    }

    fun refreshMarks() { viewModelScope.launch { applyMarks() } }

    /** Recompute the sheet's marks from the store. Cheap, and never a network call. */
    private suspend fun applyMarks() {
        val ids = _state.value.selection.toList()
        val map = MailStore.assignments()
        val marks = _state.value.labels.associate { l ->
            val with = ids.count { (map?.get(it) ?: emptySet()).contains(l.id) }
            l.id to when {
                map == null || ids.isEmpty() -> LabelMark.Unknown
                with == 0 -> LabelMark.Off
                with == ids.size -> LabelMark.On
                else -> LabelMark.Mixed
            }
        }
        _state.update { it.copy(labelMarks = marks) }
    }

    /**
     * Tap a label in the sheet: apply it to the selection, or take it off.
     *
     * The direction comes from the state the read produced, and the two ambiguous
     * cases are resolved toward adding rather than removing:
     *
     *  - `Mixed` completes the label across the selection. Half-checked means the
     *    user is mid-operation on a group; finishing is what every mail client does
     *    and un-tagging the ones that have it would discard work they did not ask
     *    to discard.
     *  - `Unknown` (the read never answered) only ever assigns. Both writes are
     *    idempotent server-side, so adding a label that happens to be there costs
     *    nothing — while REMOVING one on an unknown baseline could take off a label
     *    the user never meant to touch. The sheet says the state is not known, so
     *    the tap is not made on a false claim.
     *
     * The store is patched only for the messages the server accepted, and the
     * sheet stays open to show the result: unlike a filing action, nothing in the
     * list visibly changes here, so a sheet that closed would leave the user
     * without an answer.
     */
    fun toggleLabel(labelId: String) {
        val ids = _state.value.selection.toList()
        if (ids.isEmpty() || _state.value.busy || pendingRowActions.isNotEmpty()) return
        val mark = _state.value.labelMarks[labelId] ?: LabelMark.Unknown
        val remove = mark == LabelMark.On
        viewModelScope.launch {
            val t = token() ?: return@launch
            _state.update { it.copy(busy = true, labelNote = null) }
            // On `Mixed` only the messages that lack it are written; on `On` only
            // the ones carrying it are. Writing all of either way would report a
            // count the server never changed.
            val targets = ids.filter { id ->
                val has = (MailStore.assignments()?.get(id) ?: emptySet()).contains(labelId)
                if (remove) has else !has
            }
            if (targets.isEmpty()) {
                _state.update { it.copy(busy = false) }
                return@launch
            }
            var done = 0
            var failure: String? = null
            val labelName = _state.value.labels.firstOrNull { it.id == labelId }?.name ?: "label"
            val permits = Semaphore(4)
            coroutineScope {
                targets.map { id ->
                    async {
                        permits.withPermit {
                            try {
                                if (remove) Api.mailLabelDetach(t, id, labelId)
                                else Api.mailLabelAssign(t, id, labelId)
                                if (remove) MailStore.markUnassigned(id, labelId)
                                else MailStore.markAssigned(id, labelId)
                                true to null
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                false to ((e as? ApiException)?.message ?: CoreStrings.get(R.string.core_label_not_saved) { "The label was not saved." })
                            }
                        }
                    }
                }.awaitAll().forEach { (accepted, error) ->
                    if (accepted) done++ else if (failure == null) failure = error
                }
            }
            _state.update { s ->
                s.copy(
                    busy = false,
                    // `done == 0` is tested FIRST, and the failure string can never
                    // be null: `Throwable.message` is nullable, so a bare
                    // `it.message` made "every write failed, none said why" fall
                    // through to the success wording and render "Labelled 0
                    // messages" over a selection that was not labelled at all.
                    labelNote = when {
                        done == 0 -> failure ?: CoreStrings.get(R.string.core_label_not_saved) { "The label was not saved." }
                        failure != null -> CoreStrings.get(R.string.core_partial_saved, done, targets.size, failure.orEmpty()) { "$done of ${targets.size} saved. $failure" }
                        remove -> CoreStrings.get(R.string.core_label_removed_from, labelName.toString(), done) { "Removed \"$labelName\" from $done" }
                        else -> CoreStrings.plural(R.plurals.core_labelled_messages, done, done) {
                            if (done == 1) "Labelled 1 message" else "Labelled $done messages"
                        }
                    },
                )
            }
            refreshMarks()
        }
    }

    // ── compose ──────────────────────────────────────────────────────────────

    data class ComposeState(
        val to: String = "", val cc: String = "", val bcc: String = "",
        val subject: String = "", val body: String = "",
        val bodyHtml: String? = null,
        val draftPreviewHtml: String? = null,
        val attachments: List<MailAttachmentDto> = emptyList(),
        val inReplyTo: String? = null,
        /** The draft row this compose was opened FROM. Non-empty means the
         *  person is continuing a saved message, and a successful send
         *  deletes it — see [send]. The autosave loop keeps it current: the
         *  first autosave records the id its insert produced, and every later
         *  one updates that row. */
        val draftId: String = "",
        val requestReadReceipt: Boolean = false,
        val sending: Boolean = false,
        /** The server's own verdict, shown verbatim. Never a local "Sent". */
        val result: String? = null,
        val resultStatus: String? = null,
        val error: String? = null,
        /** The autosave's own quiet state, deliberately separate from
         *  [result]: a background save must never read like a send receipt,
         *  and the composer draws it as one small tertiary line. */
        val autosaving: Boolean = false,
        val autosaveNote: String? = null,
        /** True once the person has edited this compose. The signature seed
         *  and a loaded draft fill fields without an edit, so a composer
         *  nobody touched neither autosaves nor saves on close. */
        val userEdited: Boolean = false,
        /** Send later: the scheduled row the server created, and the instant
         *  it recorded (its own `scheduledFor` echo). Set together with
         *  `resultStatus = "scheduled"`, in the same update, so the screen that
         *  reacts to the status always reads the time with it. */
        val scheduledId: String? = null,
        val scheduledFor: String? = null,
    ) {
        val accepted: Boolean get() = resultStatus == "sent" || resultStatus == "queued" || resultStatus == "delivered" || resultStatus == "sending" || resultStatus == "scheduled"
    }

    private val _compose = MutableStateFlow(ComposeState())
    val compose: StateFlow<ComposeState> = _compose.asStateFlow()

    fun composeUpdate(transform: (ComposeState) -> ComposeState) {
        // A person's own change: the compose is now theirs, so the autosave
        // may carry it.
        _compose.update { s ->
            val changed = transform(s)
            changed.copy(userEdited = true, draftPreviewHtml = s.draftPreviewHtml.takeIf { changed.bodyHtml == s.bodyHtml })
        }
        scheduleAutosave()
    }

    /** A programmatic fill — the signature seed, nothing the person did.
     *  It arms no autosave: a composer nobody edited is not written to
     *  Drafts (see [ComposeState.userEdited]). */
    fun composeSeed(transform: (ComposeState) -> ComposeState) {
        _compose.update(transform)
    }

    // ── autosave ─────────────────────────────────────────────────────────────
    //
    // The compose box saves itself. Every edit schedules a debounced draft
    // write; the first save inserts and records the row's id, and every save
    // after it updates that row in place, so a compose that stays open for an
    // afternoon is ONE draft, not one draft per keystroke batch.

    private var composeGeneration = 0L
    private var autosaveJob: kotlinx.coroutines.Job? = null
    private var autosaveInFlight = false
    private var autosaveNeedsFollowUp = false

    /**
     * The rules the debounce obeys, each one a refusal rather than a feature:
     * an EMPTY compose saves nothing (a person opening the composer and
     * leaving must not find an empty draft row named after nothing); a composer
     * nobody edited saves nothing either — the seeded signature is a fill, not
     * an edit; a send or
     * a manual save in flight is not interrupted; and the autosave never
     * writes the receipt — its outcome is the composer's own quiet line, not
     * the "Saved to Drafts" banner the manual save earns.
     */
    private fun scheduleAutosave() {
        val s = _compose.value
        if (s.sending || s.accepted) return
        if (!s.userEdited) return
        if (autosaveInFlight) {
            autosaveNeedsFollowUp = true
            return
        }
        autosaveJob?.cancel()
        if (s.to.isBlank() && s.cc.isBlank() && s.bcc.isBlank() && s.subject.isBlank() && s.body.isBlank() && s.bodyHtml.isNullOrBlank() && s.attachments.isEmpty()) return
        val generation = composeGeneration
        autosaveJob = viewModelScope.launch {
            kotlinx.coroutines.delay(2_000)
            val app = getApplication<Application>()
            val session = SessionStore.snapshot(app) ?: return@launch
            val cur = _compose.value
            if (generation != composeGeneration || cur.sending || autosaveInFlight) return@launch
            autosaveInFlight = true
            autosaveNeedsFollowUp = false
            _compose.update { it.copy(autosaving = true) }
            try {
                val r = Api.mailDraft(session.token, MailDraftRequest(
                    to = splitAddresses(cur.to), cc = splitAddresses(cur.cc), bcc = splitAddresses(cur.bcc),
                    attachmentIds = draftFileIds(cur),
                    subject = cur.subject, bodyText = cur.body, bodyHtml = cur.bodyHtml, inReplyTo = cur.inReplyTo,
                    id = cur.draftId.takeIf { it.isNotEmpty() },
                ))
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                if (!SessionStore.isCurrent(app, session.id) || generation != composeGeneration) return@launch
                val filesSaved = draftFileIds(cur).isEmpty() || r.attachmentsSaved
                _compose.update {
                    it.copy(
                        autosaving = false,
                        autosaveNote = if (filesSaved) CoreStrings.get(R.string.core_draft_autosaved) { "Draft saved" }
                            else CoreStrings.get(R.string.core_draft_files_not_saved) { "The draft files were not saved." },
                        draftId = r.id ?: it.draftId,
                    )
                }
                loadedBoxes.remove(MailBox.Drafts)
                MailStore.invalidate(MailBox.Drafts, app, session.id)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                if (!SessionStore.isCurrent(app, session.id) || generation != composeGeneration) return@launch
                _compose.update {
                    it.copy(autosaving = false, autosaveNote = CoreStrings.get(R.string.core_draft_autosave_failed) { "Draft not saved — it will be saved on the next change." })
                }
            } finally {
                autosaveInFlight = false
                if (autosaveNeedsFollowUp && kotlinx.coroutines.currentCoroutineContext().isActive) {
                    autosaveNeedsFollowUp = false
                    scheduleAutosave()
                }
            }
        }
    }


    /** Reply: prefill the thread's addressing and carry In-Reply-To. */
    fun startReply(m: MailMessageDto) = _compose.update {
        it.copy(to = m.from?.address ?: "", subject = replySubject(m.subject), inReplyTo = m.id)
    }

    /**
     * Prepare a reply, reply-all or forward from the FULL message row.
     *
     * The quote is built from what the server actually said the message
     * contains (`GET /message/:id` -- bodyText, the to/cc lists, the date),
     * never from the snippet the list row carries: a quoted reply that got
     * the first 90 characters would look complete and be wrong. Reply-all
     * adds the original To and Cc minus this account's own address, because
     * "reply all" that drops the thread's other recipients is a lie about
     * who will read it. Forward carries no In-Reply-To: the server threads
     * replies by that header, and a forwarded message is not a reply.
     */
    fun prepareReply(id: String, mode: String, signature: String, inlineReply: Boolean = false) {
        val generation = composeGeneration
        viewModelScope.launch {
            val context = getApplication<Application>()
            val session = SessionStore.snapshot(context) ?: return@launch
            if (generation != composeGeneration) return@launch
            _compose.update { it.copy(error = null) }
            val cached = if (mode == "draft") null else _thread.value.messages.firstOrNull { it.id == id }
                ?: MailStore.body(id)
                ?: MailStore.notificationMessage(context, id, session.id)
            val full = cached ?: runCatching { Api.mailMessage(session.token, id) }
                .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                .getOrNull()?.message
            if (!SessionStore.isCurrent(context, session.id) || generation != composeGeneration) return@launch
            if (full == null) {
                _compose.update { it.copy(error = if (mode == "draft")
                    CoreStrings.get(R.string.core_compose_draft_open_failed) { "Could not open this draft." }
                else
                    CoreStrings.get(R.string.core_compose_original_load_failed) { "Could not load the original message." }) }
                return@launch
            }
            val renderedDraft = if (mode == "draft" && full.hasHtml) {
                runCatching { Api.mailBody(session.token, id, false, editingDraft = true) }
                    .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                    .getOrNull()
            } else null
            if (!SessionStore.isCurrent(context, session.id) || generation != composeGeneration) return@launch
            val draftHtml = renderedDraft?.draftHtml ?: renderedDraft?.bodyHtml
            if (mode == "draft" && full.hasHtml && draftHtml.isNullOrBlank()) {
                _compose.update { it.copy(error = CoreStrings.get(R.string.core_compose_draft_formatting_failed) { "Could not load the draft formatting." }) }
                return@launch
            }
            val me = (listOfNotNull(_state.value.accountAddress, session.address)
                + _aliases.value.list.map { it.address })
                .map { it.trim().lowercase() }.toSet()
            val quoted = if (inlineReply) "" else quoteOf(full)
            val sentByMe = full.direction == "outbound"
            val primary = if (sentByMe) full.to else listOfNotNull(full.from?.address)
            val recipients = primary.map(String::trim).filter { it.isNotEmpty() && it.lowercase() !in me }
            when (mode) {
                // A draft is not a reply: the row IS the person's own
                // half-written message, so it loads verbatim — no quote
                // block, no "Re:", no second signature (the draft already
                // carries the one they saved). This is the leg the app was
                // missing: tapping a draft used to open a read-only thread,
                // so a saved message could never be finished or sent.
                "draft" -> _compose.update { it.copy(
                    to = full.to.joinToString(", "),
                    cc = full.cc.joinToString(", "),
                    bcc = full.bcc.joinToString(", "),
                    subject = full.subject ?: "",
                    body = full.bodyText ?: "",
                    bodyHtml = draftHtml,
                    draftPreviewHtml = renderedDraft?.bodyHtml,
                    attachments = full.attachments,
                    inReplyTo = full.inReplyTo,
                    draftId = full.id,
                    result = null, resultStatus = null, error = null,
                ) }
                "all" -> {
                    val seen = mutableSetOf<String>()
                    fun addresses(values: List<String>) = values.map(String::trim).filter {
                        it.isNotEmpty() && it.lowercase() !in me && seen.add(it.lowercase())
                    }
                    val to = addresses(primary + full.to)
                    val cc = addresses(full.cc)
                    _compose.update { it.copy(
                        to = to.joinToString(", "),
                        cc = cc.joinToString(", "),
                        subject = replySubject(full.subject),
                        body = quoted + signatureBlock(signature),
                        inReplyTo = full.id,
                    ) }
                }
                "forward" -> {
                    val head = forwardHeader(full)
                    _compose.update { it.copy(
                        to = "", subject = forwardSubject(full.subject),
                        body = head + quoted + signatureBlock(signature),
                        inReplyTo = null,
                    ) }
                }
                else -> {
                    _compose.update { it.copy(
                        to = (recipients.firstOrNull() ?: primary.firstOrNull()).orEmpty(),
                        subject = replySubject(full.subject),
                        body = quoted + signatureBlock(signature),
                        inReplyTo = full.id,
                    ) }
                }
            }
        }
    }

    /** The forwarded-message header block that opens a forward's body. */
    private fun forwardHeader(full: MailMessageFullDto): String {
        val fwFrom = full.from?.display ?: full.from?.address ?: ""
        val fwDate = full.createdAt ?: ""
        val fwSubject = full.subject ?: CoreStrings.get(R.string.core_notif_no_subject) { "(no subject)" }
        val fwTo = full.to.joinToString(", ")
        return CoreStrings.get(R.string.core_forward_header, fwFrom, fwDate, fwSubject, fwTo) {
            "Forwarded message\nFrom: $fwFrom\nDate: $fwDate\nSubject: $fwSubject\nTo: $fwTo\n\n"
        }
    }

    /** The quote block: every body line prefixed, the way the web's replies
     *  read. An empty body quotes nothing -- inventing a blank line under the
     *  header would claim the message had a body. */
    private fun quoteOf(m: MailMessageFullDto): String {
        val body = m.bodyText?.trim() ?: ""
        val onDate = m.createdAt ?: CoreStrings.get(R.string.core_quote_unknown_date) { "an unknown date" }
        if (body.isEmpty()) return "\n\n" +
            CoreStrings.get(R.string.core_quote_header, onDate, (m.from?.display ?: m.from?.address ?: "")) {
                "On $onDate, ${(m.from?.display ?: m.from?.address ?: "")} wrote:"
            } + "\n"
        val who = (m.from?.display ?: m.from?.address ?: "")
        val lines = body.lines().joinToString("\n") { if (it.isEmpty()) ">" else "> $it" }
        return "\n\n" + CoreStrings.get(R.string.core_quote_header, onDate, who) { "On $onDate, $who wrote:" } + "\n$lines\n"
    }

    /**
     * The signature arrives as EDITABLE text appended when the compose opens,
     * the same way the web client appends it client-side -- what the person
     * sees in the body is what is sent; nothing is stitched on behind the
     * scenes at send time. Per-address override first (`settings.signatures`),
     * then the default, because the profile keys one per alias.
     */
    private fun signatureBlock(signature: String): String =
        if (signature.isBlank()) "" else "\n\n-- \n$signature"

    private fun forwardSubject(s: String?): String {
        val t = s?.trim()?.takeIf { it.isNotEmpty() } ?: return "Fwd:"
        if (t.startsWith("Fwd:", true)) return t
        return "Fwd: $t"
    }

    private fun replySubject(s: String?): String {
        val t = s?.trim()?.takeIf { it.isNotEmpty() } ?: return "Re:"
        if (t.startsWith("Re:", true) || t.startsWith("Fwd:", true)) return t
        return "Re: $t"
    }

    fun resetCompose(initialRecipient: String = "") {
        if (snapshotMode) return
        composeGeneration++
        autosaveNeedsFollowUp = false
        autosaveJob?.cancel()
        autosaveJob = null
        _compose.value = ComposeState(to = initialRecipient)
    }

    private fun stopAutosaveDebounce(): Job? {
        autosaveNeedsFollowUp = false
        val pending = autosaveJob
        if (!autosaveInFlight) pending?.cancel()
        return pending
    }

    /**
     * Send. The receipt shows `status` and `deliveryError` as the server reported
     * them — a message the queue has only accepted is not a delivered message,
     * and saying otherwise is the exact dishonesty the send-status test exists to
     * pin.
     */
    private data class SendSnapshot(
        val to: String, val cc: String, val bcc: String,
        val subject: String, val body: String, val bodyHtml: String?, val inReplyTo: String?,
        val draftId: String, val e2eEnvelope: String?, val attachmentIds: List<String>,
        val generation: Long,
        val requestReadReceipt: Boolean = false,
        /** Send later: the wire instant ([com.grapsee.grapmail.data.MailSchedule.toWire]), or null to send now. */
        val sendAt: String? = null,
    )

    /** Compose toggle "Request read receipt". Sent with /send; reset with each new compose. */
    fun toggleComposeReadReceipt() {
        _compose.update { it.copy(requestReadReceipt = !it.requestReadReceipt) }
    }

    fun send(e2eEnvelope: String? = null, attachmentIds: List<String> = emptyList()) {
        val s = _compose.value
        if (s.sending || s.accepted) return
        if (!hasComposeRecipient(s)) {
            _compose.update { it.copy(error = CoreStrings.get(R.string.core_api_no_recipient) { "Add at least one recipient." }) }
            return
        }
        val send = SendSnapshot(
            to = s.to, cc = s.cc, bcc = s.bcc, subject = s.subject, body = s.body, bodyHtml = s.bodyHtml,
            inReplyTo = s.inReplyTo, draftId = s.draftId,
            e2eEnvelope = e2eEnvelope, attachmentIds = attachmentIds,
            generation = composeGeneration,
            requestReadReceipt = s.requestReadReceipt && e2eEnvelope == null,
        )
        executeSend(send)
    }

    // ── send later ───────────────────────────────────────────────────────────
    //
    // Scheduling is the same `POST /send` with a `sendAt`, so it is validated
    // the way Send is (a To, the screen's own upload / sealing gates) and goes
    // out through [executeSend]. Nothing leaves
    // the account until the chosen time, and the receipt's Undo
    // (`DELETE /scheduled/:id`, [undoScheduledSend]) is the take-back.
    //
    // If scheduling fails offline, the composer keeps the message.

    /**
     * Schedule the composed message for [at]. Refuses here, with the server's
     * own window ([com.grapsee.grapmail.data.MailSchedule.check]), a time the
     * route would refuse, so the person learns it in the composer rather than
     * from a 400.
     */
    fun scheduleSend(at: java.time.Instant, e2eEnvelope: String? = null, attachmentIds: List<String> = emptyList()) {
        val s = _compose.value
        if (s.sending || s.accepted) return
        if (!hasComposeRecipient(s)) {
            _compose.update { it.copy(error = CoreStrings.get(R.string.core_api_no_recipient) { "Add at least one recipient." }) }
            return
        }
        when (com.grapsee.grapmail.data.MailSchedule.check(at, System.currentTimeMillis())) {
            com.grapsee.grapmail.data.MailSchedule.Verdict.TOO_SOON -> {
                _compose.update { it.copy(error = CoreStrings.get(R.string.compose_send_later_too_soon) { "Pick a time at least a minute from now." }) }
                GMHaptics.failure()
                return
            }
            com.grapsee.grapmail.data.MailSchedule.Verdict.TOO_FAR -> {
                _compose.update { it.copy(error = CoreStrings.get(R.string.compose_send_later_too_far) { "Pick a time no more than 30 days ahead." }) }
                GMHaptics.failure()
                return
            }
            com.grapsee.grapmail.data.MailSchedule.Verdict.OK -> Unit
        }
        val generation = composeGeneration
        val pending = stopAutosaveDebounce()
        _compose.update { it.copy(sending = true, error = null, result = null, resultStatus = null) }
        viewModelScope.launch {
            // Capture the draft id after any in-flight autosave settles.
            pending?.join()
            if (generation != composeGeneration) return@launch
            executeSend(SendSnapshot(
                to = s.to, cc = s.cc, bcc = s.bcc, subject = s.subject, body = s.body, bodyHtml = s.bodyHtml,
                inReplyTo = s.inReplyTo, draftId = _compose.value.draftId,
                e2eEnvelope = e2eEnvelope, attachmentIds = attachmentIds,
                generation = generation,
                requestReadReceipt = s.requestReadReceipt && e2eEnvelope == null,
                sendAt = com.grapsee.grapmail.data.MailSchedule.toWire(at),
            ))
        }
    }

    /**
     * The receipt's Undo: `DELETE /scheduled/:id`. The server turns the row
     * back into a draft (it moves to Drafts, body and attachments kept), so
     * nothing is lost. [onResult] gets null on success, or the reason. Runs on
     * this model's scope, which outlives the closed composer (HOME-scoped).
     */
    fun undoScheduledSend(id: String, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            val t = token() ?: run {
                onResult(CoreStrings.get(R.string.core_sign_in_again) { "Sign in again." })
                return@launch
            }
            try {
                Api.mailScheduledCancel(t, id)
                _scheduled.update { it.copy(messages = it.messages.filterNot { m -> m.id == id }) }
                loadedBoxes.remove(MailBox.Drafts)
                MailStore.invalidate(MailBox.Drafts)
                GMHaptics.marking()
                onResult(null)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                GMHaptics.failure()
                onResult(mailReason(e))
            }
        }
    }

    // ── scheduled send list ──────────────────────────────────────────────────

    data class ScheduledState(
        val loading: Boolean = false,
        val loaded: Boolean = false,
        val error: String? = null,
        val messages: List<MailScheduledDto> = emptyList(),
        val cancellingId: String? = null,
        val note: String? = null,
    )

    private val _scheduled = MutableStateFlow(ScheduledState())
    val scheduled: StateFlow<ScheduledState> = _scheduled.asStateFlow()

    fun loadScheduled() {
        if (_scheduled.value.loading) return
        _scheduled.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            val t = token() ?: run {
                _scheduled.update { it.copy(loading = false, error = CoreStrings.get(R.string.core_sign_in_again) { "Sign in again." }) }
                return@launch
            }
            try {
                val r = Api.mailScheduledList(t)
                if (!r.success) {
                    _scheduled.update { it.copy(loading = false, loaded = true,
                        error = CoreStrings.get(R.string.core_scheduled_no_listing) { "The server returned no listing." }) }
                    return@launch
                }
                _scheduled.update { it.copy(loading = false, loaded = true, messages = r.messages) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _scheduled.update { it.copy(loading = false, error = mailReason(e)) }
            }
        }
    }

    /** Take one future send back. The server clears `scheduled_at`; the row
     *  stops being mail the worker will deliver — which is the honest sentence
     *  the note prints, not "deleted". */
    fun cancelScheduled(id: String) {
        if (_scheduled.value.cancellingId != null) return
        _scheduled.update { it.copy(cancellingId = id) }
        viewModelScope.launch {
            val t = token() ?: run {
                _scheduled.update { it.copy(cancellingId = null, error = CoreStrings.get(R.string.core_sign_in_again) { "Sign in again." }) }
                return@launch
            }
            try {
                Api.mailScheduledCancel(t, id)
                _scheduled.update { it.copy(cancellingId = null,
                    messages = it.messages.filterNot { m -> m.id == id },
                    note = CoreStrings.get(R.string.core_scheduled_cancelled) { "Cancelled — it will not be sent." }) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _scheduled.update { it.copy(cancellingId = null, error = mailReason(e)) }
            }
        }
    }

    private fun executeSend(send: SendSnapshot) {
        if (send.generation != composeGeneration) return
        val pending = stopAutosaveDebounce()
        _compose.update { it.copy(sending = true, error = null, result = null, resultStatus = null) }
        viewModelScope.launch {
            val t = token() ?: run {
                if (send.generation == composeGeneration) _compose.update { it.copy(sending = false, error = CoreStrings.get(R.string.core_sign_in_again) { "Sign in again." }) }
                return@launch
            }
            // The envelope goes on the wire as the JSON OBJECT the route
            // parses — a string is silently dropped by sanitiseE2eEnvelope
            // and the sealed send would then 400 on its deliberate empty
            // body. Unparseable text refuses the send whole: the alternative
            // reading of "no envelope" would send the plaintext the envelope
            // exists to keep private.
            val envelope = send.e2eEnvelope?.let {
                try { Json.parseToJsonElement(it).jsonObject }
                catch (e: Exception) {
                    _compose.update { s -> s.copy(sending = false, error = CoreStrings.get(R.string.core_compose_envelope_failed) { "The encrypted envelope could not be prepared — nothing was sent." }) }
                    null
                }
            }
            if (send.e2eEnvelope != null && envelope == null) return@launch
            val request = MailSendRequest(
                    to = splitAddresses(send.to), cc = splitAddresses(send.cc),
                    bcc = splitAddresses(send.bcc), subject = send.subject,
                    // With an envelope the plaintext does not travel: the
                    // route stores its notice in place of a body, and a
                    // client that sent both would leak exactly what the
                    // envelope exists to keep private.
                    bodyText = if (envelope != null) "" else send.body,
                    bodyHtml = if (envelope != null) null else send.bodyHtml,
                    inReplyTo = send.inReplyTo,
                    e2eEnvelope = envelope,
                    attachmentIds = send.attachmentIds,
                    requestReadReceipt = send.requestReadReceipt,
                    sendAt = send.sendAt,
                )
            runCatching {
                Api.mailSend(t, request)
            }.onSuccess { r ->
                // The request is already submitted. Let any in-flight autosave
                // finish before looking up the draft to remove on acceptance.
                pending?.join()
                val generation = send.generation
                val draftId = if (generation == composeGeneration) _compose.value.draftId else send.draftId
                val accepted = r.status in listOf("sent", "queued", "delivered", "sending", "scheduled")
                val scheduled = r.status == "scheduled"
                // The server's own echo of the instant, then the one asked for.
                val scheduledAt = if (scheduled) r.scheduledFor ?: send.sendAt else null
                if (!accepted) android.util.Log.w("GrapMailApi", "Send was not accepted; delivery error present=${r.deliveryError != null}")
                // One write, framed by the server: its message (or error /
                // deliveryError) verbatim. The local sentence survives only
                // as the last resort of a refusal — a delivered send with no
                // server text shows none.
                if (generation == composeGeneration) _compose.update { it.copy(sending = false,
                    result = r.message ?: r.error, resultStatus = r.status,
                    scheduledId = if (scheduled) r.id else null, scheduledFor = scheduledAt,
                    error = r.deliveryError ?: r.error
                        ?: if (accepted) null else CoreStrings.get(R.string.core_compose_send_failed_retry) { "Could not send this message. Try again." }) }
                if (accepted) {
                    // A delivered send is the app having proven itself — the
                    // review ask counts it and fires the store's flow when the
                    // third send since the last ask lands.
                    com.grapsee.grapmail.logic.AppReview.countSend(getApplication())
                }
                // A draft that was just sent is no longer a draft. The order
                // is the whole point: the delete runs only AFTER the server
                // accepted the message, so a failed send leaves the draft
                // exactly where it was. Deleting first would trade a
                // half-written mail for an error message.
                // Send later: the Scheduled list shows the new row at once,
                // before its next `GET /scheduled` replaces it with the server's.
                val newScheduledId = r.id
                if (scheduled && newScheduledId != null) {
                    _scheduled.update { st ->
                        st.copy(messages = (st.messages.filterNot { m -> m.id == newScheduledId } + MailScheduledDto(
                            id = newScheduledId, subject = send.subject, to = splitAddresses(send.to), scheduledFor = scheduledAt,
                        )).sortedBy { m -> com.grapsee.grapmail.data.MailSchedule.parse(m.scheduledFor) ?: java.time.Instant.MAX })
                    }
                }
                if (accepted) {
                    loadedBoxes.remove(MailBox.Sent)
                    loadedBoxes.remove(MailBox.Inbox)
                    MailStore.invalidate(MailBox.Sent)
                    MailStore.invalidate(MailBox.Inbox)
                }
                val replyId = r.id
                val parentId = send.inReplyTo
                if (accepted && !scheduled && replyId != null && parentId != null) {
                    addReplyToOpenReader(replyId, parentId)
                }
                if (draftId.isNotEmpty() && accepted) {
                    runCatching { Api.mailDeleteMessage(t, draftId) }
                        .onSuccess {
                            loadedBoxes.remove(MailBox.Drafts)
                            MailStore.invalidate(MailBox.Drafts)
                        }
                        // The mail IS sent. A draft row that outlives its
                        // send is a stale copy, not a lost message, so this
                        // says nothing and does not fail the receipt.
                        .onFailure { }
                    if (generation == composeGeneration) _compose.update { it.copy(draftId = "") }
                }
                if (accepted) load(replace = true)
                // The feel follows the answer. A send the relay has only
                // QUEUED gets the same tap a delivered one would, and the
                // receipt already says in words that those are different
                // claims; a refused send gets the failure tap.
                if (accepted) GMHaptics.success() else GMHaptics.failure()
            }.onFailure { e ->
                if (e is kotlinx.coroutines.CancellationException) throw e
                if ((e !is ApiException || e.status == 408) && send.sendAt != null) {
                    if (send.generation == composeGeneration) _compose.update { it.copy(sending = false,
                        error = CoreStrings.get(R.string.compose_send_unconfirmed) { "GrapMail could not confirm the send. Check Sent or Scheduled before retrying." }) }
                    GMHaptics.failure()
                    return@onFailure
                }
                if (send.generation != composeGeneration) return@onFailure
                _compose.update { it.copy(sending = false,
                    error = e.message ?: CoreStrings.get(R.string.core_compose_send_failed) { "The message could not be sent." }) }
                GMHaptics.failure()
            }
        }
    }

    /** Save as a draft. Discarding a half-written message without asking is the
     *  other way a mail app loses something; this is what the back button does. */
    fun saveDraft(onSaved: () -> Unit = {}) {
        val s = _compose.value
        if (s.sending || s.accepted) return
        val generation = composeGeneration
        val pending = stopAutosaveDebounce()
        _compose.update { it.copy(sending = true, error = null) }
        viewModelScope.launch {
            pending?.join()
            val app = getApplication<Application>()
            val session = SessionStore.snapshot(app)
            val draftId = _compose.value.draftId
            // A close may have opened another composer while the save waited.
            if (generation != composeGeneration) return@launch
            if (session == null) {
                _compose.update { it.copy(sending = false, error = CoreStrings.get(R.string.core_sign_in_again) { "Sign in again." }) }
                return@launch
            }
            runCatching {
                Api.mailDraft(session.token, MailDraftRequest(
                    to = splitAddresses(s.to), cc = splitAddresses(s.cc), bcc = splitAddresses(s.bcc),
                    attachmentIds = draftFileIds(s),
                    subject = s.subject, bodyText = s.body, bodyHtml = s.bodyHtml, inReplyTo = s.inReplyTo,
                    id = draftId.takeIf { it.isNotEmpty() },
                ))
            }.onSuccess { r ->
                if (!SessionStore.isCurrent(app, session.id)) return@onSuccess
                if (draftFileIds(s).isNotEmpty() && !r.attachmentsSaved) {
                    if (generation == composeGeneration) _compose.update {
                        it.copy(sending = false, draftId = r.id ?: it.draftId,
                            error = CoreStrings.get(R.string.core_draft_files_not_saved) { "The draft files were not saved." })
                    }
                    return@onSuccess
                }
                // The manual save keeps the draft's id current too: continuing
                // a saved message and pressing Save updates that row now
                // instead of inserting a second one.
                if (generation == composeGeneration) _compose.update {
                    it.copy(
                        sending = false, result = CoreStrings.get(R.string.core_compose_saved_to_drafts) { "Saved to Drafts" }, resultStatus = "draft",
                        draftId = r.id ?: it.draftId,
                    )
                }
                loadedBoxes.remove(MailBox.Drafts)
                MailStore.invalidate(MailBox.Drafts, app, session.id)
                if (SessionStore.isCurrent(app, session.id) && generation == composeGeneration) onSaved()
            }.onFailure { e ->
                if (e is kotlinx.coroutines.CancellationException) throw e
                if (SessionStore.isCurrent(app, session.id) && generation == composeGeneration) {
                    _compose.update { it.copy(sending = false, error = e.message ?: CoreStrings.get(R.string.core_compose_draft_not_saved) { "The draft was not saved." }) }
                }
            }
        }
    }

    private fun draftFileIds(state: ComposeState): List<String> =
        state.attachments.filter { it.contentId == null || state.bodyHtml?.contains("cid:${it.contentId}") == true }
            .map { it.id }

    fun addComposeAttachment(file: MailAttachmentDto) =
        composeUpdate { it.copy(attachments = it.attachments + file) }

    fun removeComposeAttachment(id: String) =
        composeUpdate { it.copy(attachments = it.attachments.filterNot { file -> file.id == id }) }

    fun hasComposeRecipient(state: ComposeState): Boolean =
        listOf(state.to, state.cc, state.bcc).any { splitAddresses(it).isNotEmpty() }

    private fun splitAddresses(raw: String): List<String> =
        raw.split(',', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() }

    /**
     * Save an attachment into the app's own files directory and report what
     * actually happened.
     *
     * The callback receives the exact text the row shows, and a failure never
     * receives a path. The file lands in `getExternalFilesDir`, which the app
     * owns and which the system removes with the app — not shared storage,
     * because a downloaded email attachment has no business being readable by
     * every other app on the device.
     *
     * Opening is not attempted here on purpose: this function only saves. The
     * open path lives in `openAttachment()` below — FileProvider URI, MIME-typed
     * ACTION_VIEW — so the handoff is written out rather than left implicit.
     */
    fun downloadAttachment(a: MailAttachmentDto, then: (String) -> Unit) {
        viewModelScope.launch {
            val app = getApplication<android.app.Application>()
            val session = SessionStore.snapshot(app) ?: run { then(CoreStrings.get(R.string.core_sign_in_to_save) { "Sign in again to save this." }); return@launch }
            val dir = app.getExternalFilesDir(null)
                ?: run { then(CoreStrings.get(R.string.core_attachment_no_storage) { "No app storage available." }); return@launch }
            val file = java.io.File(dir, "${java.util.UUID.randomUUID()}-${attachmentFilename(a.name)}")
            runCatching { Api.mailAttachmentFile(session.token, a.id, file) }
                .onSuccess {
                    if (!SessionStore.isCurrent(app, session.id)) {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { file.delete() }
                        then(CoreStrings.get(R.string.core_attachment_account_changed_save) { "The account changed before this file could be saved." })
                    } else then(CoreStrings.get(R.string.core_attachment_saved_to, file.absolutePath) { "Saved to ${file.absolutePath}" })
                }
                .onFailure { e ->
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    then((e as? ApiException)?.message ?: CoreStrings.get(R.string.core_attachment_download_failed) { "This attachment could not be downloaded." })
                }
        }
    }

    /**
     * Decode a raster image attachment for the in-app preview.
     *
     * Only the four types [isPreviewableImage] names ever reach the decoder; an
     * SVG is not one of them. The bytes are bounded before decoding and the
     * bitmap is sampled down, because a 40-megapixel JPEG decodes to ~160 MB and
     * would take the process with it - a preview is not worth an OOM kill. The
     * callback receives (bitmap, error); exactly one is non-null.
     */
    fun previewAttachment(a: MailAttachmentDto, then: (android.graphics.Bitmap?, String?) -> Unit) {
        if (!com.grapsee.grapmail.data.isPreviewableImage(a.mimeType)) {
            then(null, CoreStrings.get(R.string.core_attachment_preview_unsupported) { "This file cannot be previewed here." })
            return
        }
        viewModelScope.launch {
            val app = getApplication<android.app.Application>()
            val session = SessionStore.snapshot(app) ?: run {
                then(null, CoreStrings.get(R.string.core_sign_in_to_open) { "Sign in again to open this." })
                return@launch
            }
            val outcome = runCatching {
                val bytes = Api.mailAttachmentBytes(session.token, a.id)
                if (!SessionStore.isCurrent(app, session.id)) return@runCatching null
                if (bytes.size > PREVIEW_BYTE_LIMIT) return@runCatching null
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    var sample = 1
                    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > PREVIEW_MAX_PX) sample *= 2
                    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
                        android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
                }
            }
            val bitmap = outcome.getOrNull()
            then(bitmap, if (bitmap == null) CoreStrings.get(R.string.core_attachment_preview_failed) { "This image could not be shown." } else null)
        }
    }

    /**
     * Open an attachment in another app.
     *
     * This is the half `downloadAttachment` deliberately left undone — it said
     * "saved to a path" and stopped, because handing a `file://` URI to
     * ACTION_VIEW is rejected outright on modern Android. With a FileProvider
     * declared in the manifest the handoff works: the bytes go into the
     * attachment cache directory the provider exposes, the URI carries a
     * per-grant read permission, and the MIME type comes from the server's own
     * field rather than a guessed extension.
     *
     * Two honest limits: a file the person never saved is downloaded first
     * (nothing is invented about its contents), and when no app on the device
     * claims that type the message says so — "Nothing on this device can open
     * this" — instead of failing silently or pretending the open happened.
     */
    fun openAttachment(a: MailAttachmentDto, then: (String) -> Unit) {
        viewModelScope.launch {
            val app = getApplication<android.app.Application>()
            val session = SessionStore.snapshot(app) ?: run { then(CoreStrings.get(R.string.core_sign_in_to_open) { "Sign in again to open this." }); return@launch }
            val outcome = runCatching {
                val file = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val root = java.io.File(app.cacheDir, "attachments").apply { mkdirs() }
                    val dir = java.nio.file.Files.createTempDirectory(root.toPath(), "preview-").toFile()
                    java.io.File(dir, attachmentFilename(a.name))
                }
                Api.mailAttachmentFile(session.token, a.id, file)
                if (!SessionStore.isCurrent(app, session.id)) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { file.delete() }
                    return@runCatching CoreStrings.get(R.string.core_attachment_account_changed_open) { "The account changed before this file could be opened." }
                }
                val uri = androidx.core.content.FileProvider.getUriForFile(
                    app, "${app.packageName}.fileprovider", file)
                // The server's own type wins; a filename extension is a guess
                // about a file the server described differently.
                val mime = a.mimeType?.takeIf { it.isNotBlank() } ?: "*/*"
                val intent = android.content.Intent(android.content.Intent.ACTION_VIEW)
                    .setDataAndType(uri, mime)
                    .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                val chooser = android.content.Intent.createChooser(intent, null)
                    .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                // Asked by trying, not by resolveActivity: from API 30 a
                // visibility query returns null for apps this one cannot see,
                // which would say "nothing can open this" on a phone that has
                // a viewer installed. The exception is the honest answer.
                try {
                    app.startActivity(chooser)
                    CoreStrings.get(R.string.core_attachment_opened) { "Opened." }
                } catch (e: android.content.ActivityNotFoundException) {
                    CoreStrings.get(R.string.core_attachment_no_viewer, mime.toString()) {
                        "Nothing on this device can open a $mime file. Save it with " +
                            "Save to this device and open it from Files."
                    }
                }
            }.getOrElse { error ->
                if (error is kotlinx.coroutines.CancellationException) throw error
                if (error is ApiException) return@getOrElse error.message ?: CoreStrings.get(R.string.core_attachment_download_failed) { "This attachment could not be downloaded." }
                CoreStrings.get(R.string.core_attachment_handoff_failed) { "This attachment could not be handed to another app." }
            }
            then(outcome)
        }
    }

    /**
     * Local copy of an image attachment for the thumbnail loader (fixpack A2).
     *
     * Same rules as `downloadAttachment`: the app-owned cache, a session check
     * on both sides of the request, and a file that is deleted rather than kept
     * when the account changes mid-flight. One difference — a thumbnail that
     * cannot load returns null so the screen can fall back to the type icon,
     * instead of a message about a file the person never asked to save.
     *
     * The cached name is derived from the attachment id, so a second visit is a
     * file-length check rather than a download.
     */
    suspend fun attachmentPreviewFile(a: MailAttachmentDto): java.io.File? {
        val app = getApplication<android.app.Application>()
        val session = SessionStore.snapshot(app) ?: return null
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            // A thumbnail only needs a few kilobytes; the poll worker caps its
            // own image fetches at 2 MB for the same reason. Bigger attachments
            // keep the fallback icon instead of pulling a 20 MB file to draw a
            // 38dp square.
            if ((a.sizeBytes ?: 0) > 2_000_000) return@withContext null
            val root = java.io.File(app.cacheDir, "attachment-previews").apply { mkdirs() }
            val file = java.io.File(
                root,
                a.id.replace(Regex("[^A-Za-z0-9._-]"), "_").take(96) + ".img",
            )
            if (file.length() > 0L) return@withContext file
            runCatching { Api.mailAttachmentFile(session.token, a.id, file) }
                .mapCatching {
                    if (!SessionStore.isCurrent(app, session.id)) {
                        file.delete(); null
                    } else if (file.length() > 0L) file
                    else { file.delete(); null }
                }
                .getOrElse { error ->
                    if (error is kotlinx.coroutines.CancellationException) throw error
                    file.delete()
                    null
                }
        }
    }

    private fun attachmentFilename(raw: String?): String =
        raw.orEmpty().replace(Regex("[^A-Za-z0-9._-]"), "_")
            .take(120).takeUnless { it.isBlank() || it == "." || it == ".." } ?: "attachment"

    // ── people ───────────────────────────────────────────────────────────────

    /**
     * The contacts the app can actually name: everyone who appears in the mail
     * it has loaded.
     *
     * There is no contacts endpoint on the GrapMail API — the web client derives
     * people the same way, from `?box=inbox` plus `?box=sent`
     * (`src/app/(mail)/mail/contacts/page.tsx:26-28`). Saying "contacts" while
     * reading the mailbox is honest; showing a list that looks like an address
     * book the user never filled in would not be.
     */
    data class Person(val address: String, val name: String?, val seen: Int)

    suspend fun people(): List<Person> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
        val counts = LinkedHashMap<String, Pair<String?, Int>>()
        val seenMessages = HashSet<String>()
        MailBox.tabOrder.forEach { box ->
            MailStore.page(box, null)?.messages?.forEach { m ->
                if (seenMessages.add(m.id)) {
                    m.from?.address?.takeIf { it.isNotBlank() }?.let { a ->
                        val prior = counts[a]
                        counts[a] = (m.from?.name ?: prior?.first) to ((prior?.second ?: 0) + 1)
                    }
                    m.to.forEach { a -> if (a.isNotBlank()) counts.putIfAbsent(a, null to 0) }
                }
            }
        }
        counts.map { (addr, v) -> Person(addr, v.first, v.second) }
            .sortedWith(compareByDescending<Person> { it.seen }.thenBy { it.address.lowercase() })
    }

    // ── attachments ─────────────────────────────────────────────────────────
    /**
     * The addresses this mailbox also receives as. This is what the reference's
     * account chip can honestly show: one signed-in account and its aliases, not
     * a switcher between accounts the app cannot hold — `SessionStore` stores
     * exactly one session.
     */
    suspend fun aliases(): List<com.grapsee.grapmail.data.MailAliasDto> {
        MailStore.aliases()?.let { return it }
        val t = token() ?: return emptyList()
        val fetched = runCatching { Api.mailAliases(t) }.getOrNull() ?: return emptyList()
        MailStore.putAliases(fetched.aliases)
        return fetched.aliases
    }

    /**
     * Upload bytes picked by the compose screen. The route answers with the row
     * it wrote, and the returned id is what a send carries — an attachment that
     * was never uploaded is a filename the recipient cannot open.
     */
    suspend fun uploadAttachment(file: java.io.File, filename: String, mimeType: String, sessionId: String, inline: Boolean = false): MailAttachmentDto {
        val app = getApplication<android.app.Application>()
        val session = SessionStore.snapshot(app) ?: throw IllegalStateException(CoreStrings.get(R.string.core_sign_in_to_attach) { "Sign in again to attach a file." })
        check(session.id == sessionId) { CoreStrings.get(R.string.core_attachment_account_changed_attach) { "The account changed before this file could be attached." } }
        val attachment = Api.mailAttachmentUploadFile(session.token, file, filename, mimeType, inline)
        check(SessionStore.isCurrent(app, session.id)) { CoreStrings.get(R.string.core_attachment_account_changed_attach) { "The account changed before this file could be attached." } }
        return attachment
    }

    // ── thread ──────────────────────────────────────────────────────────────

    @androidx.compose.runtime.Immutable
    data class ThreadState(
        val messages: List<com.grapsee.grapmail.data.MailMessageFullDto> = emptyList(),
        val loading: Boolean = false,
        val loadingEarlier: Boolean = false,
        val nextCursor: String? = null,
        val hasMore: Boolean = false,
        val error: String? = null,
        val waitingForNetwork: Boolean = false,
    )

    private val _thread = MutableStateFlow(ThreadState())
    val thread: StateFlow<ThreadState> = _thread.asStateFlow()

    // ── the reader's formatted body ─────────────────────────────────────────
    //
    // One render per message, keyed by id. The html IS the server's answer: the
    // body endpoint sanitized it with the web's untrusted-email profile before
    // it left the app's origin, so this map is the only source a WebView is
    // ever fed from. `allowImages` is stored with the render because the two
    // variants are different answers, not a reload of one: without it, an
    // images-off render would be mistaken for the opt-in one and the gate's
    // second fetch would be skipped.

    data class BodyRender(
        val html: String? = null,
        val bodyText: String? = null,
        val blockedImages: Int = 0,
        val allowImages: Boolean = false,
        val loading: Boolean = false,
        val error: String? = null,
        /** Gmail would clip this message; the reader says so instead of pretending. */
        val gmailClipped: Boolean = false,
    )

    private val formattedBodyCache = android.util.LruCache<String, BodyRender>(24)

    /**
     * The snapshot host's pre-seeded renders, keyed by message id. The host
     * seeds the render beside the row it belongs to, so the walk photographs
     * the formatted branch without a session or a backend.
     */
    private val snapshotBodies = mutableMapOf<String, BodyRender>()

    /** Test-only seam, in the shape of [seedThreadForSnapshot]: the host plants
     *  the images-off render the body endpoint would have answered. */
    fun seedBodyForSnapshot(messageId: String, render: BodyRender) {
        snapshotBodies[messageId] = render
    }

    suspend fun loadBody(messageId: String, allowImages: Boolean): BodyRender {
        if (snapshotMode) return snapshotBodies[messageId] ?: BodyRender()
        if (!allowImages) formattedBodyCache.get(messageId)?.let { return it }
        val t = token() ?: return BodyRender(allowImages = allowImages, error = CoreStrings.get(R.string.core_sign_in_again) { "Sign in again." })
        return try {
            val response = Api.mailBody(t, messageId, allowImages)
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            val render = BodyRender(
                html = response.bodyHtml?.takeIf { it.isNotBlank() },
                bodyText = response.bodyText,
                blockedImages = response.blockedImages,
                allowImages = allowImages,
                gmailClipped = response.gmailClipped,
                error = if (response.hasHtml && response.bodyHtml.isNullOrBlank() && response.bodyText.isNullOrBlank())
                    CoreStrings.get(R.string.core_reader_formatted_empty) { "The formatted body was empty." } else null,
            )
            if (!allowImages && render.error == null &&
                render.html.orEmpty().length + render.bodyText.orEmpty().length <= 262_144) {
                formattedBodyCache.put(messageId, render)
            }
            render
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (error: Exception) {
            android.util.Log.w("GrapMailReader", "Formatted body fetch failed: ${error.javaClass.simpleName}")
            BodyRender(allowImages = allowImages, error = error.message ?: CoreStrings.get(R.string.core_reader_formatted_failed) { "The formatted view could not be loaded." })
        }
    }

    /**
     * Open a thread. The list payload has no bodies by design, so the bodies are
     * read here and memoised — a row re-rendering must not re-read a payload.
     */
    fun openThread(threadId: String, focusedId: String? = null) {
        if (snapshotMode && threadLoadedFor == threadId) return
        loadReader(threadId, isThread = true) {
            val context = getApplication<Application>()
            val session = SessionStore.snapshot(context) ?: run {
                _thread.value = ThreadState(error = CoreStrings.get(R.string.core_sign_in_again) { "Sign in again." })
                return@loadReader
            }
            val cached = MailStore.thread(threadId)
            val focused = focusedId?.let { id -> cached?.messages?.firstOrNull { it.id == id }
                ?: MailStore.body(id) ?: MailStore.notificationMessage(context, id, session.id) }
            val initial = (cached?.messages.orEmpty() + listOfNotNull(focused))
                .distinctBy { it.id }.sortedBy { it.createdAt.orEmpty() }
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            if (!SessionStore.isCurrent(context, session.id)) return@loadReader
            _thread.value = ThreadState(messages = initial, loading = true, waitingForNetwork = initial.isEmpty())
            runCatching { Api.mailThread(session.token, threadId) }
                .onSuccess { r ->
                    if (!SessionStore.isCurrent(context, session.id)) return@loadReader
                    val page = MailStore.putThread(
                        threadId, r.messages, r.nextCursor, r.hasMore, context, session.id,
                    )
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    if (!SessionStore.isCurrent(context, session.id)) return@loadReader
                    val exact = if (focusedId != null && focused == null && page.messages.none { it.id == focusedId }) {
                        runCatching { Api.mailMessage(session.token, focusedId).message }
                            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                            .getOrNull()?.takeIf { it.id == focusedId }
                    } else focused
                    if (!SessionStore.isCurrent(context, session.id)) return@loadReader
                    val messages = (page.messages + listOfNotNull(exact)).ifEmpty { initial }
                        .distinctBy { it.id }.sortedBy { it.createdAt.orEmpty() }
                    if (messages.isEmpty()) {
                        _thread.value = ThreadState(error = CoreStrings.get(R.string.core_thread_empty) { "This conversation has no available messages." })
                    } else {
                        threadLoadedFor = threadId
                        _thread.value = ThreadState(messages = messages, nextCursor = page.nextCursor, hasMore = page.hasMore)
                        // The conversation is open: every message in it has now
                        // been seen, so each one's alert goes.
                        messages.forEach { Notifications.dismiss(context, it.id) }
                    }
                }
                .onFailure { e ->
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    if (!SessionStore.isCurrent(context, session.id)) return@loadReader
                    if (cached != null) threadLoadedFor = threadId
                    _thread.value = if (initial.isNotEmpty()) ThreadState(
                        messages = initial, nextCursor = cached?.nextCursor, hasMore = cached?.hasMore ?: false,
                    ) else ThreadState(error = e.message ?: CoreStrings.get(R.string.core_thread_open_failed) { "This conversation could not be opened." })
                }
        }
    }

    private fun addReplyToOpenReader(id: String, parentId: String) {
        val target = readerTarget ?: return
        if (_thread.value.messages.none { it.id == parentId }) return
        viewModelScope.launch {
            val context = getApplication<Application>()
            val session = SessionStore.snapshot(context) ?: return@launch
            val reply = runCatching { Api.mailMessage(session.token, id).message }
                .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                .getOrNull()?.takeIf { it.id == id } ?: return@launch
            if (readerTarget != target || !SessionStore.isCurrent(context, session.id)) return@launch
            _thread.update { current ->
                if (current.messages.none { it.id == parentId } || current.messages.any { it.id == id }) current
                else current.copy(messages = (current.messages + reply).sortedBy { it.createdAt.orEmpty() })
            }
        }
    }

    fun loadEarlierThread(threadId: String) {
        val current = _thread.value
        val cursor = current.nextCursor ?: return
        if (!current.hasMore || current.loadingEarlier) return
        earlierThreadJob?.cancel()
        val target = threadId to true
        _thread.update { it.copy(loadingEarlier = true, error = null) }
        earlierThreadJob = viewModelScope.launch {
            val context = getApplication<Application>()
            val session = SessionStore.snapshot(context) ?: run {
                if (readerTarget == target) _thread.update { it.copy(loadingEarlier = false) }
                return@launch
            }
            try {
                val response = Api.mailThread(session.token, threadId, cursor)
                if (!SessionStore.isCurrent(context, session.id) ||
                    readerTarget != target || _thread.value.nextCursor != cursor
                ) return@launch
                val combined = (response.messages + _thread.value.messages).distinctBy { it.id }
                val page = MailStore.putThread(
                    threadId, combined, response.nextCursor, response.hasMore, context, session.id,
                )
                if (!SessionStore.isCurrent(context, session.id) ||
                    readerTarget != target || _thread.value.nextCursor != cursor
                ) return@launch
                _thread.update { it.copy(
                    messages = page.messages,
                    nextCursor = page.nextCursor,
                    hasMore = page.hasMore,
                    loadingEarlier = false,
                ) }
                earlierThreadJob = null
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!SessionStore.isCurrent(context, session.id) || readerTarget != target) return@launch
                _thread.update { it.copy(
                    loadingEarlier = false,
                    error = e.message ?: CoreStrings.get(R.string.core_thread_earlier_failed) { "Earlier messages could not be loaded." },
                ) }
                earlierThreadJob = null
            }
        }
    }

    /**
     * The neighbours of an open message, in the order the list showed them.
     *
     * Every serious mail reader can step without going back to the list, and
     * the affordance has to be honest about its range: it walks the rows this
     * device actually loaded for the current box, not the whole mailbox. The
     * reader says "3 of 12 loaded" for exactly that reason — claiming the
     * box's own total would be a number nothing on this device has seen.
     *
     * Returns null on either side when there is nothing to step to, so the
     * chevron is disabled rather than tapping into nowhere.
     */
    fun neighboursOf(id: String): Pair<MailStep?, MailStep?> {
        val rows = _state.value.rows
        val idx = rows.indexOfFirst { it.id == id || it.threadId == id }
        if (idx < 0) return null to null
        return stepOf(rows.getOrNull(idx - 1)) to stepOf(rows.getOrNull(idx + 1))
    }

    /**
     * The row as the reader must open it. A row with a `threadId` is a
     * conversation and goes to the thread route; a row without one is a single
     * message and the thread route answers its id with a 404. The list's own
     * tap makes exactly this pair of decisions (`MailboxScreen`'s `tid ?: row.id`
     * and `tid != null`), so the stepper derives its target from the row instead
     * of assuming every neighbour is a thread — a reader that opened a message id
     * on the thread route would show "could not be opened" for mail that exists.
     */
    fun stepOf(row: MailMessageDto?): MailStep? =
        row?.let { MailStep(it.threadId ?: it.id, it.threadId != null, it.id) }

    /** The reader's position within the loaded rows, 1-based; 0 when absent. */
    fun loadedPositionOf(id: String): Int {
        val rows = _state.value.rows
        val idx = rows.indexOfFirst { it.id == id || it.threadId == id }
        return if (idx < 0) 0 else idx + 1
    }

    /** How many loaded rows the reader is stepping between, for its own label. */
    fun loadedRowCount(): Int = _state.value.rows.size

    /**
     * Mark one message unread from inside the reader, and report the outcome to
     * the reader.
     *
     * `actOn` is the list's path: it files a failure into the list's stale-read
     * banner, which is not on screen here, and it leaves the conversation's own
     * copy of the message flagged as read. A control in the reader therefore
     * needs both halves — the thread's flag patched, so the button that offered
     * this stops offering it, and the real result handed back to say out loud
     * what happened. `null` means the server accepted it.
     */
    fun markUnread(id: String, onOutcome: (String?) -> Unit) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val session = SessionStore.snapshot(app)
            if (session == null) {
                onOutcome(CoreStrings.get(R.string.core_signed_out_not_saved) { "You are signed out, so this could not be saved." })
                return@launch
            }
            runCatching { Api.mailAction(session.token, id, MailAction.Unread, null) }
                .onSuccess {
                    if (!SessionStore.isCurrent(app, session.id)) return@launch
                    applyLocally(id, MailAction.Unread, session.id)
                    if (!SessionStore.isCurrent(app, session.id)) return@launch
                    reproject()
                    refreshCounts(session, force = true)
                    GMHaptics.marking()
                    onOutcome(null)
                }
                .onFailure {
                    if (it is kotlinx.coroutines.CancellationException) throw it
                    if (!SessionStore.isCurrent(app, session.id)) return@launch
                    GMHaptics.failure()
                    onOutcome((it as? ApiException)?.message
                        ?: CoreStrings.get(R.string.core_action_failed) { "That action didn't go through." })
                }
        }
    }

    suspend fun viewMessage(id: String): String? {
        if (snapshotMode) return null
        val message = _thread.value.messages.firstOrNull { it.id == id } ?: return null
        val needsAttachments = message.hasAttachments && message.attachments.isEmpty()
        if (!needsAttachments && (message.isRead || message.direction != "inbound")) return null
        val context = getApplication<Application>()
        val session = SessionStore.snapshot(context) ?: return CoreStrings.get(R.string.core_sign_in_again) { "Sign in again." }
        return try {
            val details = if (needsAttachments) Api.mailMessage(session.token, id).message else null
            if (needsAttachments && details == null) return CoreStrings.get(R.string.core_attachment_details_unavailable) { "Attachment details are unavailable." }
            if (!needsAttachments) Api.mailAction(session.token, id, MailAction.Read)
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            if (!SessionStore.isCurrent(context, session.id)) return null
            val current = _thread.value.messages.firstOrNull { it.id == id } ?: message
            val viewed = if (details != null) {
                current.copy(attachments = details.attachments, isRead = details.isRead)
            } else {
                current.copy(isRead = true)
            }
            _thread.update { state ->
                state.copy(messages = state.messages.map { if (it.id == id) viewed else it })
            }
            MailStore.putBody(viewed, context, session.id)
            if (viewed.isRead) {
                MailStore.patchFlags(id, read = true, sessionContext = context, sessionId = session.id)
                reproject()
                if (!message.isRead) refreshCounts(session, force = true)
            }
            null
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (error: Exception) {
            error.message ?: CoreStrings.get(R.string.core_message_details_failed) { "The message details could not be loaded." }
        }
    }

    fun openMessage(id: String) {
        // Opening a message is reading it, so its notification goes. This is
        // what a mail app's shade does: the alert is for mail you have not
        // looked at yet, and leaving it after you have read the message is a
        // second, stale list of the same thing.
        Notifications.dismiss(getApplication(), id)
        if (snapshotMode && threadLoadedFor == id) return
        loadReader(id, isThread = false) {
            val context = getApplication<Application>()
            val session = SessionStore.snapshot(context)
            if (session == null) {
                _thread.value = ThreadState(error = CoreStrings.get(R.string.core_sign_in_again) { "Sign in again." })
                return@loadReader
            }
            val cached = MailStore.body(id) ?: MailStore.notificationMessage(context, id, session.id)
            if (cached != null) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                if (!SessionStore.isCurrent(context, session.id)) return@loadReader
                threadLoadedFor = id
                _thread.update { it.copy(messages = listOf(cached), loading = false) }
                return@loadReader
            }
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            if (!SessionStore.isCurrent(context, session.id)) return@loadReader
            _thread.update { it.copy(waitingForNetwork = true) }
            runCatching { Api.mailMessage(session.token, id) }
                .onSuccess { r ->
                    if (!SessionStore.isCurrent(context, session.id)) return@loadReader
                    // Recorded only when a body actually arrived: caching the id for
                    // an empty response would make the guard above skip the retry and
                    // leave the screen showing nothing for a message that exists.
                    val message = r.message
                    if (message == null) {
                        _thread.value = ThreadState(error = CoreStrings.get(R.string.core_message_open_failed) { "This message could not be opened." })
                    } else {
                        MailStore.putBody(message, context, session.id)
                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                        if (!SessionStore.isCurrent(context, session.id)) return@loadReader
                        threadLoadedFor = id
                        _thread.update { s -> s.copy(messages = listOf(message), loading = false) }
                        MailStore.patchFlags(message.id, read = true, sessionContext = context, sessionId = session.id)
                        viewModelScope.launch {
                            MailStore.saveNotificationMessage(context, message, session.id)
                        }
                    }
                    reproject()
                }
                .onFailure { e ->
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    if (!SessionStore.isCurrent(context, session.id)) return@loadReader
                    _thread.update { it.copy(loading = false,
                        error = e.message ?: CoreStrings.get(R.string.core_message_open_failed) { "This message could not be opened." }) }
                }
        }
    }

    // ── labels ─────────────────────────────────────────────────────────────

    data class LabelState(
        val labels: List<MailLabelDto> = emptyList(),
        val loading: Boolean = false,
        val error: String? = null,
        val saved: String? = null,
    )

    private val _labels = MutableStateFlow(LabelState())
    val labelState: StateFlow<LabelState> = _labels.asStateFlow()

    private var labelLoad: Job? = null
    private var labelsLoadedAt: Long? = null

    fun refreshLabels(force: Boolean = false) {
        if (snapshotMode) return
        if (!force && (labelLoad?.isActive == true ||
            labelsLoadedAt?.let { android.os.SystemClock.elapsedRealtime() - it < 15_000 } == true)
        ) return
        labelLoad?.cancel()
        labelLoad = viewModelScope.launch {
            val t = token() ?: return@launch
            _labels.update { it.copy(loading = true, error = null) }
            _state.update { it.copy(labelsRead = AssignmentsRead.Reading) }
            runCatching { Api.mailLabels(t) }
                .onSuccess {
                    MailStore.putLabels(it.labels)
                    labelsLoadedAt = android.os.SystemClock.elapsedRealtime()
                    _labels.update { s -> s.copy(labels = it.labels, loading = false) }
                    _state.update { s -> s.copy(labels = it.labels, labelsRead = AssignmentsRead.Read) }
                }
                .onFailure { e ->
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    _labels.update { it.copy(loading = false,
                        error = e.message ?: CoreStrings.get(R.string.core_labels_load_failed) { "Labels could not be loaded." }) }
                    _state.update { it.copy(labelsRead = AssignmentsRead.Failed) }
                }
        }
    }

    /**
     * Create a label. The colour key the route reads is `colour`
     * (`grapmail-labels.ts:105`); sending `color` creates an uncoloured label and
     * still returns 200, so the mistake would be invisible.
     */
    fun createLabel(name: String, colour: String?, then: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val t = token() ?: run { then(false, CoreStrings.get(R.string.core_sign_in_again) { "Sign in again." }); return@launch }
            runCatching { Api.mailCreateLabel(t, name, colour) }
                .onSuccess {
                    if (!it.success || it.label == null) {
                        then(false, it.error ?: CoreStrings.get(R.string.core_label_create_failed) { "The label could not be created." })
                        return@onSuccess
                    }
                    refreshLabels(force = true)
                    then(true, CoreStrings.get(R.string.core_label_created, it.label.name) { "Created ${it.label.name}." })
                }
                .onFailure { e ->
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    then(false, (e as? ApiException)?.message ?: CoreStrings.get(R.string.core_label_create_failed) { "The label could not be created." })
                }
        }
    }

    /// Rename or recolour a label. The route is `PATCH /labels/:id` and it
    /// answers with the row it wrote, so the list is re-read rather than
    /// patched in place — the same rule the filing actions follow.
    fun renameLabel(id: String, name: String, colour: String?, then: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val t = token() ?: run { then(false, CoreStrings.get(R.string.core_sign_in_again) { "Sign in again." }); return@launch }
            runCatching { Api.mailRenameLabel(t, id, name, colour) }
                .onSuccess {
                    refreshLabels(force = true)
                    then(true, CoreStrings.get(R.string.core_profile_saved) { "Saved." })
                }
                .onFailure { e ->
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    then(false, (e as? ApiException)?.message ?: CoreStrings.get(R.string.core_label_save_failed) { "The label could not be saved." })
                }
        }
    }

    fun deleteLabel(id: String, then: (String) -> Unit) {
        viewModelScope.launch {
            val t = token() ?: run { then(CoreStrings.get(R.string.core_sign_in_again) { "Sign in again." }); return@launch }
            runCatching { Api.mailDeleteLabel(t, id) }
                .onSuccess { refreshLabels(force = true); then(CoreStrings.get(R.string.core_label_removed) { "Label removed. Its messages keep their other labels." }) }
                .onFailure { e -> then((e as? ApiException)?.message ?: CoreStrings.get(R.string.core_label_remove_failed) { "The label could not be removed." }) }
        }
    }

    // ── screener ─────────────────────────────────────────────────────────────

    data class ScreenerState(
        val loaded: Boolean = false,
        val enabled: Boolean? = null,
        val pending: Int? = null,
        val busy: Boolean = false,
        val error: String? = null,
    )

    private val _screener = MutableStateFlow(ScreenerState())
    val screener: StateFlow<ScreenerState> = _screener.asStateFlow()

    /**
     * The sentence a mail screen shows for a failed call.
     *
     * A 401 from the mail service is its own fact: that service does not accept
     * this credential. It does not follow that the person's session died — the
     * account endpoints accept it, which is why the interceptor is scoped by URL
     * — so "sign in again" would be a wrong diagnosis and silence would hide a
     * real one. Both get said instead.
     */
    private fun mailReason(e: Throwable): String = when {
        e is com.grapsee.grapmail.data.ApiException && e.status == 401 ->
            CoreStrings.get(R.string.core_mail_session_refused) {
                "The mail service did not accept this session. " +
                    "You are still signed in to your account."
            }
        else -> e.message ?: CoreStrings.get(R.string.core_mailbox_unreachable) { "Couldn't reach your mailbox." }
    }

    /**
     * Send the one-click unsubscribe the list advertised, through the app's own
     * server. This is not a message action: nothing in the mailbox moves, and
     * the only thing this can report is what it witnessed — the request was
     * accepted for delivery. What the list does with it is not observable from
     * here, so the note never says "unsubscribed".
     */
    fun unsubscribeOneClick(address: String, url: String, then: (String) -> Unit) {
        viewModelScope.launch {
            val t = token() ?: run {
                then(CoreStrings.get(R.string.core_sign_in_to_unsubscribe) { "Sign in again to unsubscribe." })
                return@launch
            }
            runCatching { Api.mailUnsubscribeOneClick(t, address, url) }
                .onSuccess { r ->
                    then(
                        if (r.success) CoreStrings.get(R.string.core_unsubscribe_sent) { "One-click request sent — the list's answer is not visible from here." }
                        else r.error ?: CoreStrings.get(R.string.core_unsubscribe_refused) { "The one-click request was not accepted." }
                    )
                }
                .onFailure { e ->
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    then(mailReason(e))
                }
        }
    }

    /**
     * Record a standing decision against one sender: future mail is refused at
     * the door. The confirmation reuses the decision's own sentence so the two
     * doors cannot drift, and nothing in front of the user moves — the same
     * rule the screener queue keeps.
     */
    fun blockSender(sender: String, then: (String) -> Unit) {
        viewModelScope.launch {
            val t = token() ?: run {
                then(CoreStrings.get(R.string.core_sign_in_to_decide) { "Sign in again to decide on this sender." })
                return@launch
            }
            runCatching { Api.mailScreenerDecision(t, sender, MailSenderScope.Address, MailDecision.Blocked) }
                .onSuccess { r ->
                    then(if (r.success) CoreStrings.get(R.string.core_decision_blocked_note, MailDecision.Blocked.note) { "Blocked. " + MailDecision.Blocked.note } else r.error ?: CoreStrings.get(R.string.core_decision_refused) { "The server refused that decision." })
                }
                .onFailure { e ->
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    then(mailReason(e))
                }
        }
    }

    // ── snapshot host only ───────────────────────────────────────────────────
    //
    // The mailbox's state is written by its loaders and nothing else. These four
    // exist so the test-only host can photograph a screen that needs content a
    // throwaway CI account cannot have: the sample values come from
    // MailSnapshotScreen, never from here, and no live path calls them. The
    // seeded shape is the real one, so what is photographed is the screen, not a
    // stand-in for it.
    fun seedForSnapshot(transform: (MailboxUiState) -> MailboxUiState) {
        _state.update { transform(it) }
    }

    fun seedThreadForSnapshot(
        messages: List<com.grapsee.grapmail.data.MailMessageFullDto>, forId: String,
    ) {
        threadLoadedFor = forId
        _thread.update { it.copy(messages = messages, loading = false, error = null) }
    }

    fun seedLabelsForSnapshot(labels: List<MailLabelDto>) {
        // Both stores. The labels screen reads `MailboxUiState.labels` and the
        // inbox's chip strip reads this one; filling only the second is how the
        // labels frame photographs "No labels yet" with the sample data set.
        _labels.update { it.copy(labels = labels, loading = false, error = null) }
        _state.update { it.copy(labels = labels) }
    }

    fun seedScreenerForSnapshot(enabled: Boolean, pending: Int) {
        _screener.update { it.copy(loaded = true, enabled = enabled, pending = pending, error = null) }
    }

    /**
     * Read the screener switch and its queue size.
     *
     * `enabled` stays null until the server answers. A switch drawn as "off"
     * because the read failed would tell the person their inbound mail is
     * unfiltered when nothing was said either way — the same rule the security
     * hub learned the hard way.
     */
    private var screenerLoad: Job? = null
    private var screenerSettingVersion = 0

    fun loadScreener() {
        if (snapshotMode || screenerLoad?.isActive == true) return
        screenerLoad = viewModelScope.launch {
            val context = getApplication<Application>()
            val session = SessionStore.snapshot(context) ?: return@launch
            val version = screenerSettingVersion
            launch settings@{
                try {
                    val response = Api.mailScreener(session.token)
                    if (version != screenerSettingVersion || !SessionStore.isCurrent(context, session.id)) return@settings
                    _screener.update { it.copy(loaded = true, enabled = response.enabled ?: it.enabled,
                        error = response.error ?: if (response.enabled == null) CoreStrings.get(R.string.core_screener_unavailable) { "Screener status is unavailable." } else null) }
                } catch (error: kotlinx.coroutines.CancellationException) {
                    throw error
                } catch (error: Exception) {
                    if (version == screenerSettingVersion && SessionStore.isCurrent(context, session.id)) {
                        _screener.update { it.copy(loaded = true, error = mailReason(error)) }
                    }
                }
            }
            launch queue@{
                val cached = MailStore.page(MailBox.Screener)
                    ?.takeIf { System.currentTimeMillis() - it.loadedAtMillis in 0L..30_000L }
                val total = cached?.total ?: try {
                    Api.mailInbox(session.token, MailBox.Screener, pageSize = 5).total
                } catch (error: kotlinx.coroutines.CancellationException) {
                    throw error
                } catch (_: Exception) {
                    return@queue
                }
                if (SessionStore.isCurrent(context, session.id)) _screener.update { it.copy(pending = total) }
            }
        }
    }

    fun setScreener(enabled: Boolean) {
        if (_screener.value.busy || _screener.value.enabled == enabled) return
        screenerSettingVersion++
        _screener.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val t = token()
            if (t == null) {
                _screener.update { it.copy(busy = false, error = CoreStrings.get(R.string.core_sign_in_again) { "Sign in again." }) }
                return@launch
            }
            try {
                val response = Api.mailScreenerSet(t, enabled)
                _screener.update { it.copy(busy = false, enabled = response.enabled ?: it.enabled,
                    error = response.error ?: if (response.enabled == null) CoreStrings.get(R.string.core_screener_unconfirmed) { "The setting could not be confirmed." } else null) }
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                _screener.update { it.copy(busy = false, error = mailReason(error)) }
            }
        }
    }

    /**
     * Decide the senders behind the selected queue entries.
     *
     * Two things make this different from a message action, and the code follows
     * both. It writes a rule about a SENDER, not about the message, so several
     * rows from one person collapse to one decision — and the effect is on the
     * NEXT delivery, which means the message on screen does not move because the
     * server accepted the rule.
     *
     * Nothing here claims to know a sender's current decision. The screener
     * surface is `PUT` and `DELETE /decision` with no read, so the sheet offers
     * the four choices and never marks one as already in force — an unknown read
     * is shown as unknown, the rule this whole sector is built on.
     */
    fun decideSenders(
        addresses: List<String>,
        scope: MailSenderScope,
        decision: MailDecision,
        then: (String) -> Unit,
    ) {
        viewModelScope.launch {
            val t = token() ?: run { then(CoreStrings.get(R.string.core_sign_in_to_decide) { "Sign in again to decide on this sender." }); return@launch }
            val senders = addresses.asSequence()
                .map { it.trim() }.filter { it.isNotEmpty() }
                .map { if (scope == MailSenderScope.Domain) it.substringAfter('@', "") else it }
                .filter { it.isNotEmpty() }
                .distinct().toList()
            if (senders.isEmpty()) { then(CoreStrings.get(R.string.core_decision_no_senders) { "Those messages name no sender to decide on." }); return@launch }

            if (_screener.value.busy) return@launch
            _screener.update { it.copy(busy = true, error = null) }
            val (decided, failure) = parallelWrites(senders, null, getApplication()) { s ->
                val r = runCatching { Api.mailScreenerDecision(t, s, scope, decision) }
                    .getOrElse { e ->
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        throw RuntimeException(mailReason(e))
                    }
                // `success` is the store's own word for the write landing.
                // A 200 that did not say so is not counted as saved.
                if (!r.success) throw RuntimeException(r.error ?: CoreStrings.get(R.string.core_decision_refused) { "The server refused that decision." })
            }
            val saved = decided.size
            _screener.update { it.copy(busy = false, error = failure) }
            then(
                when {
                    failure != null && saved == 0 -> failure!!
                    failure != null -> CoreStrings.get(R.string.core_partial_saved, saved, senders.size, failure.orEmpty()) { "$saved of ${senders.size} saved. $failure" }
                    // `done` is a word the enum carries, not a suffix appended
                    // here: "Approve" + "d" and "Keep waiting" + "d" are not both
                    // English, and a receipt that mis-spells what happened is the
                    // same defect as one that mis-states it.
                    saved == 1 -> CoreStrings.get(R.string.core_decision_done_one, decision.done, senders[0]) { "${decision.done}: ${senders[0]}" }
                    else -> CoreStrings.plural(R.plurals.core_decision_done_many, saved, decision.done, saved) { "${decision.done}: $saved senders" }
                }
            )
        }
    }

    /**
     * Forget a decision so the sender is undecided again.
     *
     * `removed: false` arrives as a 200 and means the same thing to the user as
     * `removed: true` did — there is no rule for this sender now — so it is not
     * reported as a failure. Saying "forgotten" when the server said it had
     * nothing to forget would be a small lie with a real cost: the person would
     * think a rule was still in force somewhere.
     */
    fun undoDecision(address: String, scope: MailSenderScope, then: (String) -> Unit) {
        viewModelScope.launch {
            val t = token() ?: run { then(CoreStrings.get(R.string.core_sign_in_to_change) { "Sign in again to change this." }); return@launch }
            val sender = if (scope == MailSenderScope.Domain)
                address.trim().substringAfter('@', "") else address.trim()
            if (sender.isEmpty()) { then(CoreStrings.get(R.string.core_decision_no_sender) { "That message names no sender to change." }); return@launch }
            if (_screener.value.busy) return@launch
            _screener.update { it.copy(busy = true, error = null) }
            runCatching { Api.mailScreenerDecisionRemove(t, sender, scope) }
                .onSuccess { r ->
                    _screener.update { it.copy(busy = false) }
                    then(if (r.removed == true) CoreStrings.get(R.string.core_decision_forgotten) { "Forgotten — their next message waits in the queue again." }
                    else CoreStrings.get(R.string.core_decision_nothing_to_forget) { "No decision was recorded for them, so there was nothing to forget." })
                }
                .onFailure { e ->
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    _screener.update { it.copy(busy = false, error = mailReason(e)) }
                    then(mailReason(e))
                }
        }
    }

    // ── files ────────────────────────────────────────────────────────────────

    data class FileEntry(val attachment: MailAttachmentDto, val fromMessage: String?)

    private val _filesRevision = MutableStateFlow(0)
    val filesRevision = _filesRevision.asStateFlow()

    suspend fun file(id: String): FileEntry? =
        MailStore.indexedAttachment(id)?.let { FileEntry(it.attachment, it.subject) }

    suspend fun files(): List<FileEntry> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
        MailStore.indexedAttachments().map { FileEntry(it.attachment, it.subject) }
    }

    /**
     * Take one attachment out of the message for good.
     *
     * `DELETE /attachments/:id` is scoped to the caller's own rows
     * (`grapmail-attachments.ts:412`), and the answer is the route's, not the
     * app's guess. The body cache is dropped on success because the row the app
     * is holding still lists a file that no longer exists — leaving it would let
     * the Files screen offer a download of bytes the server has thrown away.
     */
    fun deleteAttachment(id: String, then: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val t = token() ?: run { then(false, CoreStrings.get(R.string.core_sign_in_to_remove) { "Sign in again to remove this." }); return@launch }
            runCatching { Api.mailDeleteAttachment(t, id) }
                .onSuccess { r ->
                    if (r.success) {
                        MailStore.forgetAttachment(id)
                        MailStore.invalidateAllBoxes()
                        loadedBoxes.clear()
                        _thread.update { state ->
                            state.copy(messages = state.messages.map { message ->
                                val remaining = message.attachments.filterNot { it.id == id }
                                if (remaining.size == message.attachments.size) message
                                else message.copy(attachments = remaining, hasAttachments = remaining.isNotEmpty())
                            })
                        }
                        _filesRevision.update { it + 1 }
                        then(true, CoreStrings.get(R.string.core_attachment_removed) { "Removed." })
                    } else {
                        then(false, r.error ?: CoreStrings.get(R.string.core_attachment_remove_refused) { "The server refused to remove that file." })
                    }
                }
                .onFailure { e ->
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    then(false, mailReason(e))
                }
        }
    }

    // ── aliases ──────────────────────────────────────────────────────────────
    //
    // Create and delete moved to `ProfileViewModel.aliasWrite` with the Addresses
    // screen: the minted address is only knowable from the server's answer, the
    // alias list rides the profile document beside every other address claim, and
    // a second holder of the same record is a second chance to disagree about it.
    // The READ stays here because the compose sender sheet needs the aliases
    // before any account screen exists.

    /**
     * The aliases, with the state of the read that produced them.
     *
     * `isActive` and `id` are not in the route's answer, so the row type has no
     * such fields: a cached list that defaulted `isActive` to true drew a mailbox
     * whose aliases were all asserted live and gave every row the same empty
     * identity, which is the shape of a duplicate-key crash rather than a missing
     * feature. A failed read is `Failed`, not an empty list — "this mailbox has no
     * aliases" is a statement about the account, and the screen may only make it
     * when the server made it.
     */
    data class AliasesState(
        val read: AssignmentsRead = AssignmentsRead.NotRead,
        val list: List<com.grapsee.grapmail.data.MailAliasDto> = emptyList(),
        val error: String? = null,
    )

    private val _aliases = MutableStateFlow(AliasesState())
    val aliasesState: StateFlow<AliasesState> = _aliases.asStateFlow()

    fun loadAliases(force: Boolean = false) {
        when (_aliases.value.read) {
            AssignmentsRead.Reading -> return
            AssignmentsRead.Read -> if (!force) return
            else -> Unit
        }
        viewModelScope.launch {
            val t = token() ?: run {
                _aliases.update { it.copy(read = AssignmentsRead.Failed, error = CoreStrings.get(R.string.core_sign_in_again) { "Sign in again." }) }
                return@launch
            }
            _aliases.update { it.copy(read = AssignmentsRead.Reading) }
            runCatching { Api.mailAliases(t) }
                .onSuccess { r ->
                    MailStore.putAliases(r.aliases)
                    _aliases.update {
                        it.copy(read = if (r.success) AssignmentsRead.Read else AssignmentsRead.Failed,
                            list = r.aliases,
                            error = if (r.success) null else CoreStrings.get(R.string.core_alias_list_failed) { "The alias list did not load." })
                    }
                }
                .onFailure { e ->
                    val cached = MailStore.aliases()
                    _aliases.update {
                        it.copy(
                            read = if (cached != null) AssignmentsRead.Read else AssignmentsRead.Failed,
                            list = cached ?: emptyList(),
                            error = mailReason(e),
                        )
                    }
                }
        }
    }

    // ── end-to-end encryption ───────────────────────────────────────────────

    /**
     * The key directory's state, plus the last verification a screen asked for.
     *
     * Nothing here claims a message was opened. The device publishes the PUBLIC
     * halves the platform can make (`MailE2e.generateIdentity`) and asks the
     * server what it
     * knows about other people's keys (`/plan`, `/lookup`); the sealed body itself
     * is left exactly as the server stored it, because a client that showed a
     * half-implemented decrypt would be inventing plaintext.
     */
    data class E2eState(
        val read: AssignmentsRead = AssignmentsRead.NotRead,
        val keys: com.grapsee.grapmail.data.MailE2eKeysDto? = null,
        val discoverable: Boolean? = null,
        val busy: Boolean = false,
        val note: String? = null,
        val error: String? = null,
        val plan: com.grapsee.grapmail.data.MailE2ePlanDto? = null,
        val lookup: List<com.grapsee.grapmail.data.MailE2eLookupEntryDto> = emptyList(),
        val lookupFor: List<String> = emptyList(),
    )

    private val _e2e = MutableStateFlow(E2eState())
    val e2e: StateFlow<E2eState> = _e2e.asStateFlow()

    fun loadE2eKeys(force: Boolean = false) {
        when (_e2e.value.read) {
            AssignmentsRead.Reading -> return
            AssignmentsRead.Read -> if (!force) return
            else -> Unit
        }
        viewModelScope.launch {
            val t = token() ?: run { _e2e.update { it.copy(read = AssignmentsRead.Failed) }; return@launch }
            _e2e.update { it.copy(read = AssignmentsRead.Reading) }
            runCatching { Api.mailE2eKeys(t) }
                .onSuccess { r ->
                    _e2e.update {
                        it.copy(
                            read = if (r.success) AssignmentsRead.Read else AssignmentsRead.Failed,
                            keys = r.keys,
                            discoverable = r.keys?.let { k -> k.encryption != null },
                            error = if (r.success) null else (r.error ?: CoreStrings.get(R.string.core_e2e_key_directory_silent) { "The key directory did not answer." }),
                        )
                    }
                }
                .onFailure { e ->
                    _e2e.update { it.copy(read = AssignmentsRead.Failed, error = mailReason(e)) }
                }
        }
    }

    /**
     * Generate this device's keypair and publish the public halves.
     *
     * The private halves never leave: the store rejects any body carrying private
     * material with 400 (`mail-service/src/routes/e2e.ts:209`), and this client has
     * no field to put one in. When the platform cannot make an X25519 key the call
     * says which Android version introduced it rather than publishing half a
     * identity or faking one.
     */
    fun publishKeys(passphrase: String?, then: (String) -> Unit) {
        viewModelScope.launch {
            val t = token() ?: run { then(CoreStrings.get(R.string.core_sign_in_to_setup_e2e) { "Sign in again to set up encryption." }); return@launch }
            _e2e.update { it.copy(busy = true, note = null, error = null) }
            // generateIdentity is the module's own entry: it makes both pairs,
            // writes the passphrase-protected record BEFORE the network ask, and
            // throws with the device's or the passphrase's reason when either
            // refuses. runCatching keeps that reason as the answer; a publish
            // that then fails leaves a usable identity the screen can retry.
            val made = runCatching {
                com.grapsee.grapmail.data.MailE2e.generateIdentity(getApplication(), t, passphrase ?: "")
            }
            if (made.isFailure) {
                val why = made.exceptionOrNull()?.message ?: CoreStrings.get(R.string.core_e2e_create_failed) { "This device could not create the keys." }
                _e2e.update { it.copy(busy = false, error = why) }
                then(why)
                return@launch
            }
            val identity = made.getOrNull()!!
            runCatching {
                Api.mailE2ePublish(t, identity.encryption.publicKey, identity.signing?.publicKey)
            }
                .onSuccess { r ->
                    if (r.success) {
                        _e2e.update { it.copy(busy = false, keys = r.keys, read = AssignmentsRead.Read) }
                        then(if (r.discoverable == false)
                            CoreStrings.get(R.string.core_keys_published_limited) { "Published — but only people you name can use it." } else CoreStrings.get(R.string.core_keys_published) { "Published." })
                    } else {
                        val why = r.error ?: CoreStrings.get(R.string.core_e2e_directory_refused) { "The directory refused those keys." }
                        _e2e.update { it.copy(busy = false, error = why) }
                        then(why)
                    }
                }
                .onFailure { e ->
                    val why = mailReason(e)
                    _e2e.update { it.copy(busy = false, error = why) }
                    then(why)
                }
        }
    }

    fun unpublishKeys(then: (String) -> Unit) {
        viewModelScope.launch {
            val t = token() ?: run { then(CoreStrings.get(R.string.core_sign_in_to_change) { "Sign in again to change this." }); return@launch }
            _e2e.update { it.copy(busy = true, error = null) }
            runCatching { Api.mailE2eUnpublish(t) }
                .onSuccess { r ->
                    _e2e.update {
                        it.copy(busy = false, read = AssignmentsRead.Read,
                            keys = if (r.removed == true) null else it.keys,
                            discoverable = if (r.removed == true) false else it.discoverable)
                    }
                    then(if (r.removed == true) r.detail ?: CoreStrings.get(R.string.core_keys_removed) { "Keys removed." }
                    else r.detail ?: CoreStrings.get(R.string.core_keys_none_to_remove) { "No published key was found to remove." })
                }
                .onFailure { e ->
                    _e2e.update { it.copy(busy = false, error = mailReason(e)) }
                    then(mailReason(e))
                }
        }
    }

    /**
     * Ask the server whether a message to THESE people could be sealed.
     *
     * Addresses go in the body, never the URL (`grapmail-e2e.ts:194`), so a
     * recipient's address does not end up in an access log. The answer's `mode` is
     * what the compose screen shows: `seal` means every address has a key,
     * `mixed`/`plain` name the ones that do not, and the screen repeats the
     * server's reason for each rather than inventing one.
     */
    fun planEncryption(addresses: List<String>, then: (String) -> Unit) {
        viewModelScope.launch {
            val t = token() ?: run { then(CoreStrings.get(R.string.core_sign_in_to_check) { "Sign in again to check this." }); return@launch }
            _e2e.update { it.copy(busy = true, plan = null) }
            runCatching { Api.mailE2ePlan(t, addresses) }
                .onSuccess { r ->
                    _e2e.update { it.copy(busy = false, plan = r.plan, error = if (r.success) null else r.error) }
                    then(r.plan?.let { p ->
                        if (p.canSeal) CoreStrings.get(R.string.core_plan_all_sealable) { "Every recipient has a published key." }
                        else CoreStrings.get(R.string.core_plan_partial_unsealable, p.blocked.size, addresses.size) { "${p.blocked.size} of ${addresses.size} cannot be sealed." }
                    } ?: r.error ?: CoreStrings.get(R.string.core_server_silent) { "The server did not answer." })
                }
                .onFailure { e ->
                    _e2e.update { it.copy(busy = false, error = mailReason(e)) }
                    then(mailReason(e))
                }
        }
    }

    /**
     * The compose-time plan, asked synchronously by the send path: mode and
     * the keys to seal to. Null when the directory did not answer — which the
     * send treats as "not encrypted", never as "encrypt anyway": the
     * difference between "the server said this cannot be encrypted" and "we
     * could not ask" decides whether the message goes plain or not at all.
     */
    suspend fun encryptionPlan(addresses: List<String>): Pair<String, List<String>>? {
        val t = token() ?: return null
        return runCatching { Api.mailE2ePlan(t, addresses) }.getOrNull()
            ?.plan?.let { it.mode to it.keys }
    }

    /** Who has a key, and what their fingerprint is — the verification read. */
    fun lookupContacts(addresses: List<String>, then: (String) -> Unit) {
        viewModelScope.launch {
            val t = token() ?: run { then(CoreStrings.get(R.string.core_sign_in_to_lookup) { "Sign in again to look this up." }); return@launch }
            _e2e.update { it.copy(busy = true) }
            runCatching { Api.mailE2eLookup(t, addresses) }
                .onSuccess { r ->
                    _e2e.update {
                        it.copy(busy = false, lookup = r.results, lookupFor = addresses,
                            error = if (r.success) null else r.error)
                    }
                    then(if (r.success) CoreStrings.plural(R.plurals.core_lookup_checked, r.results.size, r.results.size) { "${r.results.size} addressed checked." }
                    else r.error ?: CoreStrings.get(R.string.core_e2e_directory_silent) { "The directory did not answer." })
                }
                .onFailure { e ->
                    _e2e.update { it.copy(busy = false, error = mailReason(e)) }
                    then(mailReason(e))
                }
        }
    }
}

