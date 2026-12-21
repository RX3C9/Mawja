/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.orbit

import android.content.Context
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.Immutable
import app.mawja.android.BuildConfig
import app.mawja.android.R
import app.mawja.android.account.AccountBackend
import app.mawja.android.account.AccountState
import app.mawja.android.account.EntitlementsRepository
import app.mawja.android.account.FirestoreRest
import app.mawja.android.data.local.PlayerPreferences
import app.mawja.android.data.local.ViewHistory
import app.mawja.android.data.localmedia.LocalMediaIds
import app.mawja.android.data.model.Video
import app.mawja.android.data.video.downloader.request.DownloadRequest
import app.mawja.android.data.video.downloader.request.sourceUrlFor
import app.mawja.android.data.video.downloader.tags.DownloadKind
import app.mawja.android.data.video.downloader.tags.DownloadTags
import app.mawja.android.data.video.downloader.work.DownloadController
import app.mawja.android.data.video.downloader.work.EnqueueOutcome
import app.mawja.android.player.EnhancedPlayerManager
import app.mawja.android.player.GlobalPlayerState
import app.mawja.android.sync.crypto.SyncBytes
import app.mawja.android.sync.crypto.SyncCrypto
import app.mawja.android.sync.identity.DeviceIdentity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.security.KeyPair
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/** Whether Orbit can run here: it needs the account service, a signed-in user and the switch on. */
enum class OrbitAvailability { UNSUPPORTED, SIGNED_OUT, OFF, READY }

enum class OrbitPairError { LIMIT, EXPIRED, WRONG_CODE, NOT_FOUND, NETWORK, SIGNED_OUT }

/** The pairing in progress on the settings page. */
sealed interface OrbitPairing {
    data object Idle : OrbitPairing

    /** This device shows a QR code and a code, and waits for the other one to answer. */
    data class Offering(
        val qr: String,
        val code: String,
    ) : OrbitPairing

    data object Joining : OrbitPairing

    data class Paired(
        val name: String,
    ) : OrbitPairing

    data class Failed(
        val error: OrbitPairError,
    ) : OrbitPairing
}

@Immutable
data class OrbitDevice(
    val id: String,
    val name: String,
    val pairedAt: Long,
    val lastSeenAt: Long,
    /** False for devices above the Free limit after a downgrade (kept, but paused). */
    val active: Boolean,
    /** What it last said it was playing, for the remote control. */
    val status: HandoffPayload?,
)

@Immutable
data class OrbitHandoffCard(
    val peerId: String,
    val peerName: String,
    val payload: HandoffPayload,
    val resumeMs: Long,
)

/** A link card: [peerId] null means the link was copied here and can be sent to the other devices. */
@Immutable
data class OrbitClipCard(
    val videoId: String,
    val peerId: String?,
    val peerName: String?,
)

@Immutable
data class OrbitDownloadCard(
    val peerId: String,
    val peerName: String,
    val payload: DownloadPayload,
)

@Immutable
data class OrbitState(
    val availability: OrbitAvailability = OrbitAvailability.UNSUPPORTED,
    val deviceName: String = "",
    val devices: List<OrbitDevice> = emptyList(),
    val pairing: OrbitPairing = OrbitPairing.Idle,
    val handoff: OrbitHandoffCard? = null,
    val clip: OrbitClipCard? = null,
    val download: OrbitDownloadCard? = null,
    val allowRemoteDownloads: Boolean = false,
    val isFree: Boolean = true,
    val canAddDevice: Boolean = true,
)

/**
 * Orbit «المدار» (Mawja 3.x): the user's own devices, paired once, pass along what plays (continue
 * here), copied video links, remote control commands and download requests. Everything travels
 * through the user's own account documents (`users/{uid}/orbit/{to}_{slot}`), sealed with the pair
 * key, so the server stores only ciphertext. Polls only while the app is in front and a device is
 * paired ([OrbitPollPolicy]).
 */
@Singleton
class OrbitRepository
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val account: AccountBackend,
        private val entitlements: EntitlementsRepository,
        private val identity: DeviceIdentity,
        private val downloads: dagger.Lazy<DownloadController>,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val store = OrbitStore(context)
        private val pollMutex = Mutex()
        private val supported = account.available && BuildConfig.FIREBASE_PROJECT_ID.isNotBlank()
        private val rest by lazy { FirestoreRest(BuildConfig.FIREBASE_PROJECT_ID) { account.idToken() } }

        private val _state = MutableStateFlow(OrbitState(allowRemoteDownloads = store.allowRemoteDownloads))
        val state: StateFlow<OrbitState> = _state.asStateFlow()

        @Volatile private var foreground = false

        @Volatile private var lastActivityMs = 0L

        @Volatile private var remoteActiveUntilMs = 0L
        private var loopJob: Job? = null
        private var pairJob: Job? = null
        private var openOfferId: String? = null
        private var lastPublished: HandoffPayload? = null
        private val statusByPeer = HashMap<String, HandoffPayload>()
        private val remoteOutbox = HashMap<String, List<RemoteCommand>>()

        init {
            scope.launch {
                account.state.collect { refresh() }
            }
            scope.launch {
                entitlements.entitlements.collect { refresh() }
            }
        }

        // ---- availability and devices ------------------------------------------------------------

        private fun uid(): String? = (account.state.value as? AccountState.SignedIn)?.profile?.uid

        private fun availability(): OrbitAvailability =
            when {
                !supported -> OrbitAvailability.UNSUPPORTED
                uid() == null -> OrbitAvailability.SIGNED_OUT
                !store.enabled -> OrbitAvailability.OFF
                else -> OrbitAvailability.READY
            }

        private fun isFree(): Boolean = entitlements.entitlements.value.isFree

        /** Paired devices that may talk now (oldest first, within the tier's limit). */
        private fun activePeers(): List<OrbitPeer> {
            val peers = store.peers()
            val ids = OrbitDeviceLimit.activePeers(isFree(), peers.map { it.id }).toSet()
            return peers.filter { it.id in ids }
        }

        private fun refresh() {
            val uid = uid()
            if (uid != null && store.ownerUid != uid) {
                // Pairings belong to one account: signing in as someone else starts clean.
                if (store.ownerUid != null) store.clearAll()
                store.ownerUid = uid
            }
            val peers = store.peers()
            val free = isFree()
            val activeIds = OrbitDeviceLimit.activePeers(free, peers.map { it.id }).toSet()
            _state.update { s ->
                s.copy(
                    availability = availability(),
                    deviceName = orbitName(),
                    devices =
                        peers.map { p ->
                            OrbitDevice(p.id, p.name, p.pairedAt, p.lastSeenAt, p.id in activeIds, synchronized(statusByPeer) { statusByPeer[p.id] })
                        },
                    allowRemoteDownloads = store.allowRemoteDownloads,
                    isFree = free,
                    canAddDevice = OrbitDeviceLimit.canAddPeer(free, peers.size),
                )
            }
            // The session often restores after onStart: start polling once there is something to poll.
            if (foreground && loopJob?.isActive != true && availability() == OrbitAvailability.READY && activeIds.isNotEmpty()) ensureLoop()
        }

        /** The name the other devices see: "Mawja (model)". */
        fun orbitName(): String {
            val model = Build.MODEL?.trim().orEmpty()
            return if (model.isEmpty()) "Mawja (Android)" else "Mawja ($model)"
        }

        fun setEnabled(on: Boolean) {
            store.enabled = on
            refresh()
            if (on) ensureLoop() else loopJob?.cancel()
        }

        fun setAllowRemoteDownloads(on: Boolean) {
            store.allowRemoteDownloads = on
            refresh()
        }

        // ---- foreground loop ----------------------------------------------------------------------

        /** The app came to the front (MainActivity.onStart). */
        fun start() {
            foreground = true
            touch()
            ensureLoop()
        }

        /** The app went to the back: stop polling and leave a handoff for the other devices. */
        fun stop() {
            foreground = false
            loopJob?.cancel()
            if (availability() != OrbitAvailability.READY || activePeers().isEmpty()) return
            val payload = runCatching { captureHandoff() }.getOrNull() ?: return
            OrbitSendWorker.enqueueHandoff(context, payload)
        }

        /** Something happened worth polling sooner for. */
        fun touch() {
            lastActivityMs = System.currentTimeMillis()
        }

        @Synchronized
        private fun ensureLoop() {
            if (loopJob?.isActive == true) return
            loopJob =
                scope.launch {
                    while (isActive) {
                        val interval =
                            OrbitPollPolicy.intervalMs(
                                peerCount = if (availability() == OrbitAvailability.READY) activePeers().size else 0,
                                foreground = foreground,
                                remoteActiveUntilMs = remoteActiveUntilMs,
                                lastActivityMs = lastActivityMs,
                                nowMs = System.currentTimeMillis(),
                            ) ?: break
                        tick()
                        delay(interval)
                    }
                }
        }

        private suspend fun tick() {
            try {
                poll()
                val payload = withContext(Dispatchers.Main) { captureHandoff() }
                if (payload != null && OrbitHandoffPolicy.changedEnough(lastPublished, payload)) {
                    touch()
                    publishHandoff(payload)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Orbit tick failed: ${e.javaClass.simpleName}")
            }
        }

        // ---- handoff ------------------------------------------------------------------------------

        /** What plays here now, when it is worth handing off. Main thread. */
        fun captureHandoff(): HandoffPayload? {
            val manager = EnhancedPlayerManager.getInstance()
            val player = manager.playerState.value
            val videoId = player.currentVideoId ?: return null
            val position = manager.getCurrentPosition()
            val duration = manager.getDuration()
            if (!OrbitHandoffPolicy.shouldPublish(videoId, position, duration, player.isLive, LocalMediaIds.isLocal(videoId), historyBlocked = false)) {
                return null
            }
            val video = GlobalPlayerState.currentVideo.value?.takeIf { it.id == videoId }
            return HandoffPayload(
                videoId = videoId,
                title = video?.title.orEmpty().take(200),
                channelName = video?.channelName.orEmpty().take(100),
                channelId = video?.channelId.orEmpty().take(64),
                thumbnailUrl = video?.thumbnailUrl.orEmpty().take(300),
                positionMs = position,
                durationMs = duration.coerceAtLeast(0L),
                playing = player.isPlaying,
                isShort = video?.isShort ?: false,
                isMusic = video?.isMusic ?: false,
                deviceName = orbitName(),
            )
        }

        /** For a cold worker: waits briefly for the signed-in session to restore. */
        suspend fun awaitAccount(): Boolean =
            withTimeoutOrNull(ACCOUNT_WAIT_MS) { account.state.first { it !is AccountState.Loading } } != null

        /** Sends [payload] to every active device, unless watch history saving is paused here. */
        suspend fun publishHandoff(payload: HandoffPayload) {
            if (PlayerPreferences(context).isWatchHistorySavingBlocked()) return
            if (availability() != OrbitAvailability.READY) return
            val bytes = OrbitCodec.encode(HandoffPayload.serializer(), payload)
            var sent = false
            activePeers().forEach { peer -> if (send(peer, OrbitSlots.HANDOFF, bytes)) sent = true }
            if (sent) lastPublished = payload
        }

        /** «Continue here»: stores the position for the player to resume at, then opens the video. */
        fun acceptHandoff(onOpenVideo: (String) -> Unit) {
            val card = _state.value.handoff ?: return
            _state.update { it.copy(handoff = null) }
            store.setDismissedHandoff(card.peerId, card.payload.videoId)
            val p = card.payload
            scope.launch {
                runCatching {
                    ViewHistory.getInstance(context).savePlaybackPosition(
                        videoId = p.videoId,
                        position = card.resumeMs,
                        duration = p.durationMs,
                        title = p.title,
                        thumbnailUrl = p.thumbnailUrl,
                        channelName = p.channelName,
                        channelId = p.channelId,
                        isMusic = p.isMusic,
                        isShort = p.isShort,
                    )
                }
                withContext(Dispatchers.Main) { onOpenVideo(p.videoId) }
            }
        }

        fun dismissHandoff() {
            val card = _state.value.handoff ?: return
            store.setDismissedHandoff(card.peerId, card.payload.videoId)
            _state.update { it.copy(handoff = null) }
        }

        // ---- clipboard ----------------------------------------------------------------------------

        /** Whether reading the clipboard could lead anywhere (Orbit on, a device to send to). */
        fun wantsClipboard(): Boolean = availability() == OrbitAvailability.READY && activePeers().isNotEmpty()

        /** The window got focus: [text] is what the clipboard holds. Offers a video link once. */
        fun onClipboardText(text: String?) {
            if (availability() != OrbitAvailability.READY) return
            val videoId = OrbitClipboardPolicy.videoIdFrom(text) ?: return
            val current = EnhancedPlayerManager.getInstance().playerState.value.currentVideoId
            if (!OrbitClipboardPolicy.shouldOffer(videoId, store.lastOfferedClip, current, activePeers().size)) return
            store.lastOfferedClip = videoId
            _state.update { it.copy(clip = OrbitClipCard(videoId, null, null)) }
        }

        fun sendClip() {
            val card = _state.value.clip ?: return
            _state.update { it.copy(clip = null) }
            if (card.peerId != null) return
            touch()
            scope.launch {
                val bytes = OrbitCodec.encode(ClipPayload.serializer(), ClipPayload(card.videoId, orbitName()))
                val sent = activePeers().count { send(it, OrbitSlots.CLIP, bytes) }
                toast(if (sent > 0) R.string.orbit_sent else R.string.orbit_send_failed)
            }
        }

        fun dismissClip() {
            _state.update { it.copy(clip = null) }
        }

        // ---- remote control -----------------------------------------------------------------------

        fun sendRemote(
            peerId: String,
            action: RemoteAction,
            arg: Long = 0L,
        ) {
            val peer = activePeers().firstOrNull { it.id == peerId } ?: return
            remoteActiveUntilMs = System.currentTimeMillis() + OrbitPollPolicy.REMOTE_LINGER_MS
            touch()
            ensureLoop()
            scope.launch {
                val seq = store.nextSeq(System.currentTimeMillis())
                val commands =
                    synchronized(remoteOutbox) {
                        OrbitRemoteQueue.push(remoteOutbox[peerId].orEmpty(), action, arg, seq).also { remoteOutbox[peerId] = it }
                    }
                if (!send(peer, OrbitSlots.REMOTE, OrbitCodec.encode(RemotePayload.serializer(), RemotePayload(commands)))) {
                    toast(R.string.orbit_send_failed)
                }
            }
        }

        private suspend fun runRemote(
            peerId: String,
            payload: RemotePayload,
        ) {
            val pending = OrbitRemoteQueue.collapse(OrbitRemoteQueue.pending(payload.commands, store.remoteRunSeq(peerId)))
            if (pending.isEmpty()) return
            store.setRemoteRunSeq(peerId, pending.maxOf { it.seq })
            remoteActiveUntilMs = System.currentTimeMillis() + OrbitPollPolicy.REMOTE_LINGER_MS
            withContext(Dispatchers.Main) {
                val manager = EnhancedPlayerManager.getInstance()
                if (manager.playerState.value.currentVideoId == null) return@withContext
                pending.forEach { command -> applyCommand(manager, command) }
            }
            // Tell the remote what happened soon, instead of at the next 20 s change.
            delay(REMOTE_ECHO_DELAY_MS)
            withContext(Dispatchers.Main) { captureHandoff() }?.let { publishHandoff(it) }
        }

        private fun applyCommand(
            manager: EnhancedPlayerManager,
            command: RemoteCommand,
        ) {
            val state = manager.playerState.value
            when (command.action) {
                RemoteAction.PLAY -> manager.play()
                RemoteAction.PAUSE -> manager.pause()
                RemoteAction.TOGGLE -> if (state.isPlaying) manager.pause() else manager.play()
                RemoteAction.SEEK_TO -> if (!state.isLive) manager.seekTo(clampPosition(manager, command.arg))
                RemoteAction.SEEK_BY ->
                    if (!state.isLive) manager.seekTo(clampPosition(manager, manager.getCurrentPosition() + command.arg))
                RemoteAction.NEXT -> manager.playNext()
                RemoteAction.PREVIOUS -> manager.playPrevious()
            }
        }

        private fun clampPosition(
            manager: EnhancedPlayerManager,
            position: Long,
        ): Long {
            val duration = manager.getDuration()
            val max = if (duration > 0) duration else Long.MAX_VALUE
            return position.coerceIn(0L, max)
        }

        // ---- downloads ----------------------------------------------------------------------------

        /** Asks [peerId] to download [video]. */
        fun sendDownload(
            peerId: String,
            video: Video,
            audioOnly: Boolean = false,
        ) {
            val peer = activePeers().firstOrNull { it.id == peerId } ?: return
            touch()
            scope.launch {
                val payload =
                    DownloadPayload(
                        requestId = SyncBytes.b64urlEncode(SyncCrypto.randomBytes(9)),
                        videoId = video.id,
                        title = video.title.take(200),
                        channelName = video.channelName.take(100),
                        channelId = video.channelId.take(64),
                        thumbnailUrl = video.thumbnailUrl.take(300),
                        durationSeconds = video.duration,
                        audioOnly = audioOnly || video.isMusic,
                        isMusic = video.isMusic,
                        isShort = video.isShort,
                        deviceName = orbitName(),
                    )
                val ok = send(peer, OrbitSlots.DOWNLOAD, OrbitCodec.encode(DownloadPayload.serializer(), payload))
                toast(if (ok) R.string.orbit_sent else R.string.orbit_send_failed)
            }
        }

        /** The download card's "Download": queue it here once. */
        fun acceptDownload() {
            val card = _state.value.download ?: return
            _state.update { it.copy(download = null) }
            scope.launch { enqueueDownload(card.payload) }
        }

        fun dismissDownload() {
            _state.update { it.copy(download = null) }
        }

        private suspend fun enqueueDownload(p: DownloadPayload) {
            val kind =
                when {
                    p.isMusic -> DownloadKind.MUSIC
                    p.isShort -> DownloadKind.SHORT
                    else -> DownloadKind.VIDEO
                }
            val request =
                DownloadRequest(
                    tags =
                        DownloadTags(
                            kind = kind,
                            videoId = p.videoId,
                            title = p.title.ifBlank { p.videoId },
                            channelId = p.channelId.takeIf { it.isNotBlank() },
                            channelName = p.channelName.takeIf { it.isNotBlank() },
                            sourceUrl = sourceUrlFor(kind, p.videoId),
                            thumbnailUrl = p.thumbnailUrl.takeIf { it.isNotBlank() },
                        ),
                    audioOnly = p.audioOnly,
                    targetHeight = p.targetHeight,
                    durationSeconds = p.durationSeconds.coerceAtLeast(0),
                )
            when (runCatching { downloads.get().enqueue(request) }.getOrNull()) {
                EnqueueOutcome.QUEUED -> toast(R.string.orbit_download_queued)
                EnqueueOutcome.ALREADY_DOWNLOADED, EnqueueOutcome.ALREADY_QUEUED -> toast(R.string.orbit_download_exists)
                else -> Unit
            }
        }

        // ---- pairing ------------------------------------------------------------------------------

        /** Shows a QR code and code for another device to scan or type. */
        fun startOffer() {
            pairJob?.cancel()
            val uid = uid()
            if (uid == null || availability() != OrbitAvailability.READY) {
                _state.update { it.copy(pairing = OrbitPairing.Failed(OrbitPairError.SIGNED_OUT)) }
                return
            }
            if (!OrbitDeviceLimit.canAddPeer(isFree(), store.peers().size)) {
                _state.update { it.copy(pairing = OrbitPairing.Failed(OrbitPairError.LIMIT)) }
                return
            }
            pairJob =
                scope.launch {
                    val keys = OrbitCrypto.newKeyPair()
                    val offerId = OrbitCrypto.newOfferId()
                    val code = OrbitCrypto.newCode()
                    val pubA = OrbitCrypto.encodePublicKey(keys.public)
                    val me = identity.deviceId()
                    val path = pairPath(uid, offerId)
                    try {
                        rest.commit(
                            listOf(
                                FirestoreRest.Update(
                                    path,
                                    mapOf("state" to "open", "fromId" to me, "fromName" to orbitName(), "pubA" to pubA),
                                    serverTimeFields = listOf("createdAt"),
                                    mustExist = false,
                                ),
                            ),
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        _state.update { it.copy(pairing = OrbitPairing.Failed(OrbitPairError.NETWORK)) }
                        return@launch
                    }
                    openOfferId = offerId
                    _state.update { it.copy(pairing = OrbitPairing.Offering(OrbitCrypto.qrPayload(OrbitQrOffer(offerId, code)), code)) }
                    val result = awaitAnswer(uid, me, path, offerId, code, pubA, keys)
                    openOfferId = null
                    _state.update { it.copy(pairing = result) }
                    refresh()
                    ensureLoop()
                }
        }

        private suspend fun awaitAnswer(
            uid: String,
            me: String,
            path: String,
            offerId: String,
            code: String,
            pubA: String,
            keys: KeyPair,
        ): OrbitPairing {
            val deadline = System.currentTimeMillis() + OFFER_LIFETIME_MS
            while (System.currentTimeMillis() < deadline) {
                delay(PAIR_POLL_MS)
                val doc = runCatching { rest.batchGet(listOf(path)).docs[path] }.getOrElse { continue } ?: return OrbitPairing.Failed(OrbitPairError.EXPIRED)
                if (doc.fields["state"] != "answered") continue
                val pubB = doc.fields["pubB"] as? String
                val toId = doc.fields["toId"] as? String
                val toName = (doc.fields["toName"] as? String).orEmpty().take(64)
                val shared = pubB?.let { OrbitCrypto.sharedSecret(keys.private, it) }
                if (pubB == null || toId == null || toId == me || shared == null) {
                    deleteQuietly(path)
                    return OrbitPairing.Failed(OrbitPairError.WRONG_CODE)
                }
                val derived = OrbitCrypto.deriveKeys(shared, offerId, code, pubA, pubB)
                shared.fill(0)
                if (!OrbitCrypto.verifyConfirm(derived.confirmKey, OrbitCrypto.ROLE_ANSWER, offerId, pubA, pubB, doc.fields["macB"] as? String)) {
                    deleteQuietly(path)
                    return OrbitPairing.Failed(OrbitPairError.WRONG_CODE)
                }
                if (!OrbitDeviceLimit.canAddPeer(isFree(), store.peers().count { it.id != toId })) {
                    deleteQuietly(path)
                    return OrbitPairing.Failed(OrbitPairError.LIMIT)
                }
                val macA = OrbitCrypto.confirmTag(derived.confirmKey, OrbitCrypto.ROLE_OFFER, offerId, pubA, pubB)
                return try {
                    rest.commit(listOf(FirestoreRest.Update(path, mapOf("state" to "done", "macA" to macA), mustExist = true)))
                    store.savePeer(OrbitPeer(toId, toName.ifBlank { DEFAULT_PEER_NAME }, System.currentTimeMillis(), store.sealKey(derived.pairKey)))
                    derived.pairKey.fill(0)
                    OrbitPairing.Paired(toName.ifBlank { DEFAULT_PEER_NAME })
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    OrbitPairing.Failed(OrbitPairError.NETWORK)
                }
            }
            deleteQuietly(path)
            return OrbitPairing.Failed(OrbitPairError.EXPIRED)
        }

        /** A scanned QR code; false when it is not an Orbit code. */
        fun joinWithQr(text: String): Boolean {
            val offer = OrbitCrypto.parseQr(text) ?: return false
            join(offer.offerId, offer.code)
            return true
        }

        /** A typed 6-digit code: answers the newest open offer on this account. */
        fun joinWithCode(typed: String) {
            val code = OrbitCrypto.normalizeCode(typed)
            if (!OrbitCrypto.isValidCode(code)) {
                _state.update { it.copy(pairing = OrbitPairing.Failed(OrbitPairError.WRONG_CODE)) }
                return
            }
            join(offerId = null, code = code)
        }

        private fun join(
            offerId: String?,
            code: String,
        ) {
            pairJob?.cancel()
            val uid = uid()
            if (uid == null || availability() != OrbitAvailability.READY) {
                _state.update { it.copy(pairing = OrbitPairing.Failed(OrbitPairError.SIGNED_OUT)) }
                return
            }
            if (!OrbitDeviceLimit.canAddPeer(isFree(), store.peers().size)) {
                _state.update { it.copy(pairing = OrbitPairing.Failed(OrbitPairError.LIMIT)) }
                return
            }
            _state.update { it.copy(pairing = OrbitPairing.Joining) }
            pairJob =
                scope.launch {
                    val result =
                        try {
                            answer(uid, offerId, code)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            OrbitPairing.Failed(OrbitPairError.NETWORK)
                        }
                    _state.update { it.copy(pairing = result) }
                    refresh()
                    ensureLoop()
                }
        }

        private suspend fun answer(
            uid: String,
            knownOfferId: String?,
            code: String,
        ): OrbitPairing {
            val me = identity.deviceId()
            val offer =
                if (knownOfferId != null) {
                    val path = pairPath(uid, knownOfferId)
                    val snap = rest.batchGet(listOf(path))
                    val doc = snap.docs[path] ?: return OrbitPairing.Failed(OrbitPairError.NOT_FOUND)
                    if (!OrbitFreshness.isFresh(doc.fields["createdAt"] as? Instant, snap.readTime, OFFER_LIFETIME_MS)) {
                        return OrbitPairing.Failed(OrbitPairError.EXPIRED)
                    }
                    doc
                } else {
                    val result = rest.runQueryTimed("users/$uid", PAIR_COLLECTION, where = rest.fieldEquals("state", "open"))
                    result.docs
                        .filter { it.fields["fromId"] != me }
                        .filter { OrbitFreshness.isFresh(it.fields["createdAt"] as? Instant, result.readTime, OFFER_LIFETIME_MS) }
                        .maxByOrNull { (it.fields["createdAt"] as? Instant) ?: Instant.EPOCH }
                        ?: return OrbitPairing.Failed(OrbitPairError.NOT_FOUND)
                }
            val offerId = offer.path.substringAfterLast('/')
            val path = pairPath(uid, offerId)
            if (offer.fields["state"] != "open") return OrbitPairing.Failed(OrbitPairError.EXPIRED)
            val fromId = offer.fields["fromId"] as? String ?: return OrbitPairing.Failed(OrbitPairError.NOT_FOUND)
            if (fromId == me) return OrbitPairing.Failed(OrbitPairError.NOT_FOUND)
            val fromName = (offer.fields["fromName"] as? String).orEmpty().take(64).ifBlank { DEFAULT_PEER_NAME }
            val pubA = offer.fields["pubA"] as? String ?: return OrbitPairing.Failed(OrbitPairError.NOT_FOUND)
            val keys = OrbitCrypto.newKeyPair()
            val pubB = OrbitCrypto.encodePublicKey(keys.public)
            val shared = OrbitCrypto.sharedSecret(keys.private, pubA) ?: return OrbitPairing.Failed(OrbitPairError.NOT_FOUND)
            val derived = OrbitCrypto.deriveKeys(shared, offerId, code, pubA, pubB)
            shared.fill(0)
            val macB = OrbitCrypto.confirmTag(derived.confirmKey, OrbitCrypto.ROLE_ANSWER, offerId, pubA, pubB)
            rest.commit(
                listOf(
                    FirestoreRest.Update(
                        path,
                        mapOf("state" to "answered", "toId" to me, "toName" to orbitName(), "pubB" to pubB, "macB" to macB),
                        serverTimeFields = listOf("answeredAt"),
                        mustExist = true,
                    ),
                ),
            )
            val deadline = System.currentTimeMillis() + ANSWER_WAIT_MS
            while (System.currentTimeMillis() < deadline) {
                delay(PAIR_POLL_MS)
                val doc = runCatching { rest.batchGet(listOf(path)).docs[path] }.getOrElse { continue }
                    ?: return OrbitPairing.Failed(OrbitPairError.WRONG_CODE)
                if (doc.fields["state"] != "done") continue
                if (!OrbitCrypto.verifyConfirm(derived.confirmKey, OrbitCrypto.ROLE_OFFER, offerId, pubA, pubB, doc.fields["macA"] as? String)) {
                    deleteQuietly(path)
                    return OrbitPairing.Failed(OrbitPairError.WRONG_CODE)
                }
                store.savePeer(OrbitPeer(fromId, fromName, System.currentTimeMillis(), store.sealKey(derived.pairKey)))
                derived.pairKey.fill(0)
                deleteQuietly(path)
                return OrbitPairing.Paired(fromName)
            }
            return OrbitPairing.Failed(OrbitPairError.EXPIRED)
        }

        /** Closes the pairing panel (and withdraws an open offer). */
        fun cancelPairing() {
            pairJob?.cancel()
            val uid = uid()
            openOfferId?.let { id -> if (uid != null) scope.launch { deleteQuietly(pairPath(uid, id)) } }
            openOfferId = null
            _state.update { it.copy(pairing = OrbitPairing.Idle) }
        }

        /** Forgets [peerId] here and tells it to forget this device too. */
        fun unpair(peerId: String) {
            val peer = store.peers().firstOrNull { it.id == peerId } ?: return
            scope.launch {
                runCatching { send(peer, OrbitSlots.BYE, OrbitCodec.encode(ByePayload.serializer(), ByePayload(orbitName()))) }
                store.removePeer(peerId)
                synchronized(statusByPeer) { statusByPeer.remove(peerId) }
                synchronized(remoteOutbox) { remoteOutbox.remove(peerId) }
                refresh()
            }
        }

        // ---- transport ----------------------------------------------------------------------------

        private suspend fun send(
            peer: OrbitPeer,
            slot: String,
            plaintext: ByteArray,
        ): Boolean {
            val uid = uid() ?: return false
            val key = store.openKey(peer) ?: return false
            return try {
                val me = identity.deviceId()
                val env = OrbitSeal(key).seal(me, peer.id, slot, store.nextSeq(System.currentTimeMillis()), plaintext)
                key.fill(0)
                rest.commit(
                    listOf(
                        FirestoreRest.Update(
                            msgPath(uid, peer.id, slot),
                            mapOf(
                                "from" to env.from,
                                "to" to env.to,
                                "slot" to env.slot,
                                "seq" to env.seq,
                                "n" to env.nonce,
                                "c" to env.cipher,
                                "m" to env.mac,
                            ),
                            serverTimeFields = listOf("at"),
                        ),
                    ),
                )
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Orbit send failed: ${e.javaClass.simpleName}")
                false
            }
        }

        /** Reads everything addressed to this device and acts on what is new, sealed and fresh. */
        private suspend fun poll() =
            pollMutex.withLock {
                val uid = uid() ?: return@withLock
                val me = identity.deviceId()
                val peers = activePeers().associateBy { it.id }
                if (peers.isEmpty()) return@withLock
                val result = rest.runQueryTimed("users/$uid", MSG_COLLECTION, where = rest.fieldEquals("to", me))
                val guard = store.replayGuard()
                val seen = HashSet<String>()
                for (doc in result.docs) {
                    val f = doc.fields
                    val from = f["from"] as? String ?: continue
                    val slot = f["slot"] as? String ?: continue
                    val peer = peers[from] ?: continue
                    if (f["to"] != me || slot !in OrbitSlots.ALL) continue
                    val age = OrbitFreshness.ageMs(f["at"] as? Instant, result.readTime) ?: continue
                    if (age > OrbitSlots.windowMs(slot)) continue
                    val env =
                        OrbitEnvelope(
                            from = from,
                            to = me,
                            slot = slot,
                            seq = (f["seq"] as? Long) ?: continue,
                            nonce = f["n"] as? String ?: continue,
                            cipher = f["c"] as? String ?: continue,
                            mac = f["m"] as? String ?: continue,
                        )
                    val key = store.openKey(peer) ?: continue
                    val plain = OrbitSeal(key).open(env)
                    key.fill(0)
                    if (plain == null) continue
                    seen += from
                    val fresh = guard.accept(from, slot, env.seq)
                    handle(uid, peer, slot, plain, age, fresh, doc.path)
                }
                store.saveReplayGuard(guard)
                store.markSeen(seen, System.currentTimeMillis())
                refresh()
            }

        private suspend fun handle(
            uid: String,
            peer: OrbitPeer,
            slot: String,
            plain: ByteArray,
            ageMs: Long,
            fresh: Boolean,
            docPath: String,
        ) {
            when (slot) {
                OrbitSlots.HANDOFF -> {
                    val p = OrbitCodec.decode(HandoffPayload.serializer(), plain) ?: return
                    synchronized(statusByPeer) { statusByPeer[peer.id] = p }
                    if (!fresh) return
                    val here = withContext(Dispatchers.Main) { EnhancedPlayerManager.getInstance().playerState.value.currentVideoId }
                    if (OrbitHandoffPolicy.shouldOffer(p, ageMs, here, store.dismissedHandoff(peer.id))) {
                        _state.update { it.copy(handoff = OrbitHandoffCard(peer.id, peer.name, p, OrbitHandoffPolicy.resumePositionMs(p, ageMs))) }
                    }
                }

                OrbitSlots.CLIP -> {
                    if (!fresh) return
                    val p = OrbitCodec.decode(ClipPayload.serializer(), plain) ?: return
                    if (!OrbitVideoIds.isValid(p.videoId)) return
                    _state.update { it.copy(clip = OrbitClipCard(p.videoId, peer.id, peer.name)) }
                    deleteQuietly(docPath)
                }

                OrbitSlots.REMOTE -> {
                    if (!fresh) return
                    val p = OrbitCodec.decode(RemotePayload.serializer(), plain) ?: return
                    runRemote(peer.id, p)
                }

                OrbitSlots.DOWNLOAD -> {
                    if (!fresh) return
                    val p = OrbitCodec.decode(DownloadPayload.serializer(), plain) ?: return
                    val seen = store.seenDownloads()
                    val decision = OrbitDownloadPolicy.decide(p, ageMs, store.allowRemoteDownloads, seen)
                    if (decision != OrbitDownloadPolicy.Decision.INVALID) store.setSeenDownloads(OrbitDownloadPolicy.remember(seen, p.requestId))
                    when (decision) {
                        OrbitDownloadPolicy.Decision.ENQUEUE -> enqueueDownload(p)
                        OrbitDownloadPolicy.Decision.DISABLED -> _state.update { it.copy(download = OrbitDownloadCard(peer.id, peer.name, p)) }
                        else -> Unit
                    }
                    deleteQuietly(docPath)
                }

                OrbitSlots.BYE -> {
                    if (!fresh) return
                    store.removePeer(peer.id)
                    synchronized(statusByPeer) { statusByPeer.remove(peer.id) }
                    deleteQuietly(docPath)
                    // Clears what this device left for the one that left.
                    OrbitSlots.ALL.forEach { deleteQuietly(msgPath(uid, peer.id, it)) }
                }
            }
        }

        private suspend fun deleteQuietly(path: String) {
            runCatching { rest.commit(listOf(FirestoreRest.Delete(path))) }
        }

        private suspend fun toast(res: Int) {
            withContext(Dispatchers.Main) { runCatching { Toast.makeText(context, res, Toast.LENGTH_SHORT).show() } }
        }

        /** Clears the account's Orbit documents from this device's side when the user turns Orbit off. */
        fun forgetAll() {
            scope.launch {
                store.peers().forEach { peer ->
                    runCatching { send(peer, OrbitSlots.BYE, OrbitCodec.encode(ByePayload.serializer(), ByePayload(orbitName()))) }
                    store.removePeer(peer.id)
                }
                refresh()
            }
        }

        companion object {
            private const val TAG = "Orbit"
            const val MSG_COLLECTION = "orbit"
            const val PAIR_COLLECTION = "orbitPair"
            const val OFFER_LIFETIME_MS = 5L * 60 * 1000
            private const val ANSWER_WAIT_MS = 2L * 60 * 1000
            private const val PAIR_POLL_MS = 2_000L
            private const val REMOTE_ECHO_DELAY_MS = 800L
            private const val DEFAULT_PEER_NAME = "Mawja"
            private const val ACCOUNT_WAIT_MS = 15_000L

            fun msgPath(
                uid: String,
                to: String,
                slot: String,
            ) = "users/$uid/$MSG_COLLECTION/${to}_$slot"

            fun pairPath(
                uid: String,
                offerId: String,
            ) = "users/$uid/$PAIR_COLLECTION/$offerId"
        }
    }
