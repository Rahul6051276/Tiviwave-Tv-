package com.example.ui

import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem as Media3Item
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.models.AspectRatioMode
import com.example.models.ContentType
import com.example.models.EpgProgram
import com.example.models.MediaItem
import com.example.models.ResolvedStream
import com.example.models.StreamTechInfo
import com.example.models.TrackOption
import com.example.routing.RoutingManager
import com.example.ui.theme.BroadcastCyan
import com.example.ui.theme.BroadcastCyanDeep
import com.example.ui.theme.DividerSlate
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HighlightSlate
import com.example.ui.theme.LiveCrimson
import com.example.ui.theme.MidnightPanel
import com.example.ui.theme.ObsidianBase
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class TrackPickerMode { NONE, AUDIO, SUBTITLES }

private const val MAX_AUTO_RECONNECTS = 3
private const val SEEK_DEBOUNCE_MS = 360L
private const val DEFAULT_MEDIA_USER_AGENT =
    "Mozilla/5.0 (QtEmbedded; U; Linux; C) AppleWebKit/533.3 (KHTML, like Gecko) MAG200 stbapp ver: 2 rev: 250 Safari/533.3"

/**
 * Shared Media3 HTTP DataSource factory:
 * - Direct route: uses DefaultHttpDataSource.Factory with allowCrossProtocolRedirects = true,
 *   crisp 8s/12s timeouts, and proper Stalker/Xtream User-Agent + headers.
 * - Proxy route: uses proxy-configured OkHttpDataSource.Factory (redirects & SSL redirects enabled).
 */
@OptIn(UnstableApi::class)
internal fun buildMedia3DataSourceFactory(headers: Map<String, String>): DataSource.Factory {
    val routing = RoutingManager.routingState.value
    if (routing.isConnected && routing.activeNode != null) {
        val httpClient = RoutingManager.buildHttpClient(
            customHeaders = headers,
            connectTimeoutSec = 15L,
            readTimeoutSec = 30L
        )
        return OkHttpDataSource.Factory(httpClient)
    }

    val userAgent = headers.entries.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }
        ?.value
        ?.takeIf { it.isNotBlank() }
        ?: DEFAULT_MEDIA_USER_AGENT

    val filteredHeaders = headers.filter { (k, v) ->
        k.isNotBlank() && v.isNotBlank() && !k.equals("User-Agent", ignoreCase = true)
    }.toMutableMap().apply {
        putIfAbsent("Connection", "keep-alive")
    }

    return DefaultHttpDataSource.Factory()
        .setUserAgent(userAgent)
        .setConnectTimeoutMs(15_000)
        .setReadTimeoutMs(30_000)
        .setAllowCrossProtocolRedirects(true)
        .apply {
            if (filteredHeaders.isNotEmpty()) {
                setDefaultRequestProperties(filteredHeaders)
            }
        }
}

/**
 * Builds a Media3 MediaItem supporting A-to-Z live, movie, and series formats/containers:
 * .m3u8 (HLS), .mpd (DASH), .ts, .mp4, .mkv, .avi, .mov, .mp3, .aac, and raw/proxy IPTV URLs.
 */
@OptIn(UnstableApi::class)
internal fun buildMedia3MediaItem(rawUrl: String): Media3Item {
    val cleanUrl = rawUrl.trim()
    val pathNoQuery = cleanUrl.substringBefore('?').substringBefore('#').lowercase(Locale.US)
    val builder = Media3Item.Builder().setUri(cleanUrl)
    when {
        pathNoQuery.endsWith(".m3u8") || cleanUrl.contains(".m3u8", ignoreCase = true) ->
            builder.setMimeType(MimeTypes.APPLICATION_M3U8)
        pathNoQuery.endsWith(".mpd") || cleanUrl.contains(".mpd", ignoreCase = true) ->
            builder.setMimeType(MimeTypes.APPLICATION_MPD)
        pathNoQuery.endsWith(".ism") || pathNoQuery.endsWith(".isml") ->
            builder.setMimeType(MimeTypes.APPLICATION_SS)
    }
    return builder.build()
}

/**
 * Full-Screen Hardware-Accelerated Media3 TV Player:
 * - Rock-solid Live Channels Overlay D-Pad focus: opening the overlay via OK/Enter immediately
 *   moves focus to the active/first channel row; parent player does NOT swallow DPadUp/Down/Center/Enter
 *   while overlay is open; each row auto-scrolls on focus and switches stream + closes overlay on OK/Enter.
 * - Live TV zapping (UP/DOWN), bottom OSD banner, audio/subtitle switchers, aspect toggle, auto-reconnect.
 */
@OptIn(UnstableApi::class)
@Composable
fun TvPlayerScreen(
    item: MediaItem,
    resolvedStream: ResolvedStream?,
    isResolvingStream: Boolean,
    resolveError: String?,
    liveZapQueue: List<MediaItem>,
    epgByChannelId: Map<String, List<EpgProgram>>,
    onZapChannel: (Int) -> Unit,
    onSwitchLiveChannel: (MediaItem) -> Unit,
    onRefreshStream: (Long?, Boolean) -> Unit,
    onToggleFavorite: (MediaItem) -> Unit,
    onSaveResumePosition: (String, Long, Long) -> Unit,
    onExitPlayer: () -> Unit,
    initialSeekPositionMs: Long = item.resumePositionMs,
    isStalkerSource: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val rootFocusRequester = remember { FocusRequester() }
    val settingsFirstButtonFocus = remember { FocusRequester() }
    val trackPickerFirstFocus = remember { FocusRequester() }

    val isLive = item.type == ContentType.LIVE
    var showOsdBanner by remember { mutableStateOf(true) }
    var showChannelOverlay by remember { mutableStateOf(false) }
    var showSettingsBar by remember { mutableStateOf(false) }
    var trackPickerMode by remember { mutableStateOf(TrackPickerMode.NONE) }
    var osdTriggerToken by remember { mutableIntStateOf(0) }

    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var showBufferingSpinner by remember(item.id) { mutableStateOf(false) }
    var hasRenderedFirstFrame by remember(item.id) { mutableStateOf(false) }
    var playbackError by remember(item.id, resolvedStream?.url, resolvedStream?.resolvedAtMs) { mutableStateOf<String?>(null) }
    var reconnectAttempt by remember(item.id) { mutableIntStateOf(0) }
    var isAutoRecovering by remember(item.id) { mutableStateOf(false) }
    var recoveryJob by remember(item.id) { mutableStateOf<Job?>(null) }
    var seekDebounceJob by remember(item.id) { mutableStateOf<Job?>(null) }
    var aspectMode by remember { mutableStateOf(AspectRatioMode.FIT) }
    var techInfo by remember(item.id) { mutableStateOf(StreamTechInfo()) }
    var audioTracks by remember(item.id) { mutableStateOf<List<TrackOption>>(emptyList()) }
    var subtitleTracks by remember(item.id) { mutableStateOf<List<TrackOption>>(emptyList()) }
    var currentPosMs by remember(item.id) { mutableLongStateOf(initialSeekPositionMs.coerceAtLeast(0L)) }
    var desiredSeekPositionMs by remember(item.id) { mutableLongStateOf(initialSeekPositionMs.coerceAtLeast(0L)) }
    var pendingSeekTargetMs by remember(item.id) { mutableStateOf<Long?>(null) }
    var durationMs by remember(item.id) { mutableLongStateOf(item.durationMs) }

    val hasAnyInteractiveOverlay = showChannelOverlay || showSettingsBar || trackPickerMode != TrackPickerMode.NONE

    BackHandler {
        when {
            trackPickerMode != TrackPickerMode.NONE -> trackPickerMode = TrackPickerMode.NONE
            showSettingsBar -> showSettingsBar = false
            showChannelOverlay -> showChannelOverlay = false
            else -> onExitPlayer()
        }
    }

    // Re-show OSD whenever channel switches
    LaunchedEffect(item.id) {
        showOsdBanner = true
        osdTriggerToken++
    }

    // Auto-hide OSD banner after 5s when no overlay is open
    LaunchedEffect(osdTriggerToken, hasAnyInteractiveOverlay) {
        if (showOsdBanner && !hasAnyInteractiveOverlay) {
            delay(5000L)
            showOsdBanner = false
        }
    }

    // Transfer focus cleanly into Settings Bar when opened
    LaunchedEffect(showSettingsBar, trackPickerMode) {
        if (trackPickerMode != TrackPickerMode.NONE) {
            delay(80L)
            runCatching { trackPickerFirstFocus.requestFocus() }
        } else if (showSettingsBar && !showChannelOverlay) {
            delay(80L)
            runCatching { settingsFirstButtonFocus.requestFocus() }
        }
    }

    // Restore focus back to full-screen player surface whenever all overlays close
    LaunchedEffect(hasAnyInteractiveOverlay) {
        if (!hasAnyInteractiveOverlay) {
            delay(80L)
            runCatching { rootFocusRequester.requestFocus() }
        }
    }

    // Debounce buffering spinner by 900ms so brief network micro-buffers never flicker on screen
    LaunchedEffect(isBuffering, isAutoRecovering) {
        if (isBuffering || isAutoRecovering) {
            delay(900L)
            showBufferingSpinner = isBuffering || isAutoRecovering
        } else {
            showBufferingSpinner = false
        }
    }

    // Keep desiredSeekPositionMs synced whenever ViewModel updates target seek position
    LaunchedEffect(initialSeekPositionMs) {
        if (!isLive && initialSeekPositionMs > 0L && pendingSeekTargetMs == null) {
            desiredSeekPositionMs = initialSeekPositionMs
            currentPosMs = initialSeekPositionMs
        }
    }

    // Build ONE persistent Media3 ExoPlayer per item so silent token refreshes swap MediaSource
    // in-place without destroying the surface or flashing a black screen.
    // For VOD/Movies: tight active-socket window (min=45s, max=55s) + 30s backBuffer ensures
    // continuous TCP reads every ~5-10s (preventing IPTV server idle disconnects) AND makes
    // +/-15s seeks instant from RAM with zero network requests!
    val exoPlayer = remember(item.id) {
        val renderersFactory = DefaultRenderersFactory(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
            .setEnableDecoderFallback(true)
        val loadControl = if (isLive) {
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(8_000, 24_000, 1_000, 2_000)
                .build()
        } else {
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(45_000, 55_000, 1_500, 2_500)
                .setBackBuffer(30_000, true)
                .build()
        }

        ExoPlayer.Builder(context, renderersFactory)
            .setLoadControl(loadControl)
            .build()
            .apply {
                playWhenReady = true
            }
    }

    // Load or silently hot-swap MediaSource in-place whenever a stream URL or refreshed token arrives
    LaunchedEffect(exoPlayer, resolvedStream?.url, resolvedStream?.resolvedAtMs) {
        val stream = resolvedStream ?: return@LaunchedEffect
        if (stream.url.isBlank()) return@LaunchedEffect

        val dataSourceFactory = buildMedia3DataSourceFactory(stream.headers)
        val mediaSource = DefaultMediaSourceFactory(dataSourceFactory)
            .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(6))
            .createMediaSource(buildMedia3MediaItem(stream.url))

        val startSeekPos = if (!isLive) {
            desiredSeekPositionMs.takeIf { it > 2_000L }
                ?: initialSeekPositionMs.takeIf { it > 2_000L }
                ?: C.TIME_UNSET
        } else {
            C.TIME_UNSET
        }

        if (startSeekPos != C.TIME_UNSET) {
            exoPlayer.setMediaSource(mediaSource, startSeekPos)
        } else {
            exoPlayer.setMediaSource(mediaSource)
        }
        exoPlayer.playWhenReady = true
        exoPlayer.prepare()
    }

    // Debounced seek helper: merges rapid D-Pad Right/Left presses into ONE clean seek
    // so single-use Stalker play_tokens are not burned by multiple aborted HTTP Range requests.
    fun requestDebouncedSeek(deltaMs: Long) {
        if (isLive) return
        val basePos = pendingSeekTargetMs
            ?: exoPlayer.currentPosition.takeIf { it > 0L }
            ?: desiredSeekPositionMs
        val maxPos = if (durationMs > 0L) (durationMs - 1_500L).coerceAtLeast(0L) else Long.MAX_VALUE
        val target = (basePos + deltaMs).coerceIn(0L, maxPos)
        pendingSeekTargetMs = target
        desiredSeekPositionMs = target
        currentPosMs = target
        showOsdBanner = true
        osdTriggerToken++

        seekDebounceJob?.cancel()
        seekDebounceJob = scope.launch {
            delay(SEEK_DEBOUNCE_MS)
            val commitTarget = pendingSeekTargetMs ?: target
            pendingSeekTargetMs = null
            desiredSeekPositionMs = commitTarget
            if (exoPlayer.playbackState == Player.STATE_IDLE || playbackError != null) {
                // Stream already went idle: silently refresh Stalker token and jump straight to target
                onRefreshStream(commitTarget, true)
            } else {
                exoPlayer.seekTo(commitTarget)
                exoPlayer.playWhenReady = true
            }
        }
    }

    DisposableEffect(exoPlayer, item.id) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onRenderedFirstFrame() {
                hasRenderedFirstFrame = true
                isAutoRecovering = false
                playbackError = null
                reconnectAttempt = 0
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    hasRenderedFirstFrame = true
                    recoveryJob?.cancel()
                    isAutoRecovering = false
                    playbackError = null
                    reconnectAttempt = 0
                    val dur = exoPlayer.duration
                    if (dur > 0L && dur != C.TIME_UNSET) {
                        durationMs = dur
                    }
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    val resLabel = when {
                        videoSize.height >= 2160 -> "4K UHD"
                        videoSize.height >= 1080 -> "1080p FHD"
                        videoSize.height >= 720 -> "720p HD"
                        else -> "${videoSize.width}×${videoSize.height}"
                    }
                    techInfo = techInfo.copy(resolution = resLabel)
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                val foundAudio = mutableListOf<TrackOption>()
                val foundSubs = mutableListOf<TrackOption>()
                var vCodec = techInfo.videoCodec
                var aCodec = techInfo.audioCodec
                var bitrate = techInfo.bitrateKbps
                var fpsStr = techInfo.frameRate

                tracks.groups.forEachIndexed { gIdx, group ->
                    for (tIdx in 0 until group.length) {
                        val format = group.getTrackFormat(tIdx)
                        val selected = group.isTrackSelected(tIdx)
                        when (group.type) {
                            C.TRACK_TYPE_VIDEO -> if (selected) {
                                vCodec = simplifyCodec(format.sampleMimeType ?: format.codecs.orEmpty())
                                if (format.bitrate > 0) bitrate = format.bitrate / 1000
                                if (format.frameRate > 0f) fpsStr = "${format.frameRate.toInt()}fps"
                            }

                            C.TRACK_TYPE_AUDIO -> {
                                val lang = format.language?.uppercase() ?: "UND"
                                val ch = if (format.channelCount > 0) "${format.channelCount}ch" else ""
                                val label = format.label ?: "$lang ${simplifyCodec(format.sampleMimeType.orEmpty())} $ch".trim()
                                foundAudio += TrackOption(gIdx, tIdx, label, lang, selected)
                                if (selected) {
                                    aCodec = simplifyCodec(format.sampleMimeType ?: format.codecs.orEmpty())
                                }
                            }

                            C.TRACK_TYPE_TEXT -> {
                                val lang = format.language?.uppercase() ?: "SUB"
                                val label = format.label ?: "Subtitle ($lang)"
                                foundSubs += TrackOption(gIdx, tIdx, label, lang, selected)
                            }
                        }
                    }
                }
                audioTracks = foundAudio
                subtitleTracks = foundSubs
                techInfo = techInfo.copy(
                    videoCodec = vCodec,
                    audioCodec = aCodec,
                    bitrateKbps = bitrate,
                    frameRate = fpsStr
                )
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                playbackError = error.errorCodeName
                val resumeAtMs = if (!isLive) {
                    (pendingSeekTargetMs
                        ?: desiredSeekPositionMs.takeIf { it > 2_000L }
                        ?: exoPlayer.currentPosition.coerceAtLeast(0L))
                } else {
                    0L
                }
                if (!isLive && resumeAtMs > 0L) {
                    desiredSeekPositionMs = resumeAtMs
                }

                if (reconnectAttempt < MAX_AUTO_RECONNECTS) {
                    val nextTry = reconnectAttempt + 1
                    reconnectAttempt = nextTry
                    isAutoRecovering = true
                    recoveryJob?.cancel()
                    recoveryJob = scope.launch {
                        val isHttpOrTokenError = error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ||
                            error.errorCode == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE ||
                            error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                            error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
                            error.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED

                        // For Stalker portals (especially VOD seeking where one-time play_token expires)
                        // or on retry attempt 2+, immediately request a brand-new `create_link` token
                        // and resume cleanly at the exact seek/playback position.
                        val shouldRefreshTokenImmediately =
                            (isStalkerSource && (!isLive || isHttpOrTokenError)) ||
                                (!isLive && isHttpOrTokenError) ||
                                nextTry >= 2

                        delay(if (nextTry == 1) 250L else 900L * nextTry)

                        if (shouldRefreshTokenImmediately) {
                            // Always refresh silently in the background so no popup interrupts the movie
                            onRefreshStream(if (isLive) null else resumeAtMs, true)
                        } else {
                            val currentUrl = resolvedStream?.url.orEmpty()
                            val altLiveUrl = when {
                                isLive && currentUrl.endsWith(".ts", ignoreCase = true) ->
                                    currentUrl.dropLast(3) + ".m3u8"
                                isLive && currentUrl.endsWith(".m3u8", ignoreCase = true) ->
                                    currentUrl.dropLast(5) + ".ts"
                                else -> null
                            }
                            if (altLiveUrl != null) {
                                val altSource = DefaultMediaSourceFactory(
                                    buildMedia3DataSourceFactory(resolvedStream?.headers.orEmpty())
                                )
                                    .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(6))
                                    .createMediaSource(buildMedia3MediaItem(altLiveUrl))
                                exoPlayer.setMediaSource(altSource)
                            }
                            exoPlayer.prepare()
                            if (!isLive && resumeAtMs > 2_000L) {
                                exoPlayer.seekTo(resumeAtMs)
                            }
                            exoPlayer.playWhenReady = true
                        }
                    }
                } else {
                    isAutoRecovering = false
                }
            }
        }

        exoPlayer.addListener(listener)
        onDispose {
            recoveryJob?.cancel()
            seekDebounceJob?.cancel()
            if (!isLive) {
                val pos = (pendingSeekTargetMs ?: exoPlayer.currentPosition).coerceAtLeast(desiredSeekPositionMs)
                val dur = exoPlayer.duration.coerceAtLeast(durationMs).coerceAtLeast(0L)
                if (pos > 5_000L) {
                    onSaveResumePosition(item.id, pos, dur)
                }
            }
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    // Only poll playback position for VOD/Series; save resume every 30s to avoid frequent Room re-emissions
    LaunchedEffect(exoPlayer, item.id, isLive) {
        if (isLive) return@LaunchedEffect
        var tick = 0
        while (true) {
            delay(1000L)
            if (pendingSeekTargetMs == null) {
                val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                if (pos > 0L || playbackError == null) {
                    currentPosMs = pos
                    if (pos > 2_000L) {
                        desiredSeekPositionMs = pos
                    }
                }
            }
            val d = exoPlayer.duration
            if (d > 0L && d != C.TIME_UNSET) durationMs = d
            tick++
            if (tick % 30 == 0 && desiredSeekPositionMs > 5_000L) {
                onSaveResumePosition(item.id, desiredSeekPositionMs, durationMs)
            }
        }
    }

    val activeEpgKey = item.epgChannelId.ifBlank { item.id }
    val channelEpg = epgByChannelId[activeEpgKey].orEmpty()
    val nowMs = System.currentTimeMillis()
    val currentProgram = channelEpg.firstOrNull { it.isCurrentAt(nowMs) } ?: channelEpg.firstOrNull()
    val nextProgram = channelEpg.firstOrNull { it.startTimeMs > (currentProgram?.startTimeMs ?: nowMs) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val code = keyEvent.nativeKeyEvent.keyCode

                // When an interactive overlay is open, ONLY intercept Back/Escape to dismiss it;
                // NEVER swallow DPadUp, DPadDown, DPadLeft, DPadRight, DPadCenter, or Enter!
                if (hasAnyInteractiveOverlay) {
                    if (code == AndroidKeyEvent.KEYCODE_BACK || code == AndroidKeyEvent.KEYCODE_ESCAPE) {
                        when {
                            trackPickerMode != TrackPickerMode.NONE -> trackPickerMode = TrackPickerMode.NONE
                            showSettingsBar -> showSettingsBar = false
                            showChannelOverlay -> showChannelOverlay = false
                        }
                        return@onPreviewKeyEvent true
                    }
                    return@onPreviewKeyEvent false
                }

                // No overlay is open: handle full-screen playback D-Pad shortcuts cleanly
                when (code) {
                    AndroidKeyEvent.KEYCODE_DPAD_UP,
                    AndroidKeyEvent.KEYCODE_CHANNEL_UP -> {
                        if (isLive) {
                            onZapChannel(-1)
                        } else {
                            showOsdBanner = true
                            showSettingsBar = true
                            osdTriggerToken++
                        }
                        true
                    }

                    AndroidKeyEvent.KEYCODE_DPAD_DOWN,
                    AndroidKeyEvent.KEYCODE_CHANNEL_DOWN -> {
                        if (isLive) {
                            onZapChannel(+1)
                        } else {
                            showOsdBanner = true
                            showSettingsBar = true
                            osdTriggerToken++
                        }
                        true
                    }

                    AndroidKeyEvent.KEYCODE_DPAD_CENTER,
                    AndroidKeyEvent.KEYCODE_ENTER,
                    AndroidKeyEvent.KEYCODE_NUMPAD_ENTER -> {
                        if (isLive) {
                            showChannelOverlay = true
                            showOsdBanner = true
                            osdTriggerToken++
                        } else {
                            if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                            showOsdBanner = true
                            osdTriggerToken++
                        }
                        true
                    }

                    AndroidKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                        showOsdBanner = true
                        osdTriggerToken++
                        true
                    }

                    AndroidKeyEvent.KEYCODE_DPAD_LEFT,
                    AndroidKeyEvent.KEYCODE_MEDIA_REWIND -> {
                        if (!isLive) {
                            requestDebouncedSeek(-15_000L)
                        } else {
                            showChannelOverlay = true
                        }
                        true
                    }

                    AndroidKeyEvent.KEYCODE_DPAD_RIGHT,
                    AndroidKeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                        if (!isLive) {
                            requestDebouncedSeek(+15_000L)
                        } else {
                            showSettingsBar = true
                            showOsdBanner = true
                        }
                        true
                    }

                    AndroidKeyEvent.KEYCODE_MENU,
                    AndroidKeyEvent.KEYCODE_INFO -> {
                        showSettingsBar = true
                        showOsdBanner = true
                        osdTriggerToken++
                        true
                    }

                    else -> false
                }
            }
            .testTag("tv_player_root")
    ) {
        // Dedicated focus anchor for full-screen video when no overlay is open
        Box(
            modifier = Modifier
                .fillMaxSize()
                .focusRequester(rootFocusRequester)
                .focusable(enabled = !hasAnyInteractiveOverlay)
        ) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        keepScreenOn = true
                        isFocusable = false
                        isFocusableInTouchMode = false
                        player = exoPlayer
                        resizeMode = mapAspectMode(aspectMode)
                    }
                },
                update = { view ->
                    view.player = exoPlayer
                    view.resizeMode = mapAspectMode(aspectMode)
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Cinema-clean status indicator:
        // - During normal movie watching & silent background token refresh: NEVER show an intrusive
        //   "Refreshing stream token..." center banner; only show a subtle small spinner if buffering
        //   actually lasts > 900ms.
        // - Only show a full status pill on initial connect (before first frame) or after all retries fail.
        val isTerminalError = !isResolvingStream && !isAutoRecovering && (resolveError != null || playbackError != null)
        val showInitialConnectPill = !hasRenderedFirstFrame && isResolvingStream
        if (isTerminalError || showInitialConnectPill) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ObsidianVoid.copy(alpha = 0.88f))
                    .border(
                        1.dp,
                        if (isTerminalError) SignalAmber.copy(alpha = 0.65f) else DividerSlate,
                        RoundedCornerShape(12.dp)
                    )
                    .padding(horizontal = 24.dp, vertical = 16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (!isTerminalError) {
                        CircularProgressIndicator(
                            color = BroadcastCyan,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val statusText = when {
                            showInitialConnectPill -> "Connecting to stream..."
                            resolveError != null -> "Stream unavailable ($resolveError)"
                            playbackError != null -> "Stream unavailable ($playbackError)"
                            else -> "Connecting..."
                        }
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (isTerminalError) SignalAmber else TextPrimary
                        )
                        if (isTerminalError) {
                            Text(
                                text = if (isLive) {
                                    "▲▼ Zap Channel  •  OK Channel List  •  Right/Menu Retry  •  Back Exit"
                                } else {
                                    "Press Menu/Up to Reconnect or Back to Exit"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    }
                }
            }
        } else if (showBufferingSpinner && !isTerminalError) {
            CircularProgressIndicator(
                color = BroadcastCyan.copy(alpha = 0.85f),
                strokeWidth = 3.dp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(34.dp)
            )
        }

        // Top-Right Compact Aspect Badge
        AnimatedVisibility(
            visible = showOsdBanner || showSettingsBar,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(22.dp)
        ) {
            TvBadge(
                text = "ASPECT: ${aspectMode.label}",
                containerColor = ObsidianVoid.copy(alpha = 0.82f)
            )
        }

        // ---------------------------------------------------------------------
        // LIVE CHANNELS OVERLAY DRAWER (ULTRA-SMOOTH, ZERO-LAG D-PAD INDEXING)
        // ---------------------------------------------------------------------
        if (isLive && showChannelOverlay) {
            LiveChannelsOverlayDrawer(
                channels = liveZapQueue,
                currentChannelId = item.id,
                epgByChannelId = epgByChannelId,
                onSelectChannel = { selected ->
                    showChannelOverlay = false
                    if (selected.id != item.id) {
                        onSwitchLiveChannel(selected)
                    }
                },
                onClose = { showChannelOverlay = false },
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .width(430.dp)
            )
        }

        // ---------------------------------------------------------------------
        // BOTTOM TIVIMATE OSD BANNER + PLAYER CONTROLS BAR
        // ---------------------------------------------------------------------
        AnimatedVisibility(
            visible = (showOsdBanner || showSettingsBar) && !showChannelOverlay,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Transparent,
                                ObsidianVoid.copy(alpha = 0.88f),
                                ObsidianVoid.copy(alpha = 0.96f)
                            )
                        )
                    )
                    .padding(horizontal = 32.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isLive) {
                        ChannelLogoThumbnail(
                            title = item.title,
                            logoUrl = item.posterUrl,
                            modifier = Modifier.size(58.dp)
                        )
                        Spacer(Modifier.width(16.dp))
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (isLive && item.channelNumber > 0) {
                                TvBadge(
                                    text = "#${item.channelNumber}",
                                    containerColor = BroadcastCyanDeep,
                                    contentColor = Color.White
                                )
                            }
                            if (isLive) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(LiveCrimson)
                                        .padding(horizontal = 7.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(Modifier.size(6.dp).clip(CircleShape).background(Color.White))
                                    Spacer(Modifier.width(5.dp))
                                    Text("LIVE", style = MaterialTheme.typography.labelSmall, color = Color.White)
                                }
                            }
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.headlineMedium,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(Modifier.height(6.dp))

                        if (isLive) {
                            val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
                            if (currentProgram != null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${currentProgram.title}  (${timeFmt.format(Date(currentProgram.startTimeMs))} – ${timeFmt.format(Date(currentProgram.endTimeMs))})",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = BroadcastCyan,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (nextProgram != null) {
                                        Spacer(Modifier.width(14.dp))
                                        Text(
                                            text = "Next: ${nextProgram.title}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TextMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                LinearProgressIndicator(
                                    progress = { currentProgram.progressAt(nowMs) },
                                    color = BroadcastCyan,
                                    trackColor = ElevatedSlate,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                )
                            } else {
                                Text(
                                    text = "Live Broadcast",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary
                                )
                            }
                        } else {
                            val displayedPos = pendingSeekTargetMs ?: currentPosMs
                            val progress = if (durationMs > 0L) {
                                (displayedPos.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                            } else 0f
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = if (pendingSeekTargetMs != null) {
                                        "${formatDurationMs(displayedPos)}  (Seeking...)"
                                    } else {
                                        formatDurationMs(displayedPos)
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (pendingSeekTargetMs != null) SignalAmber else BroadcastCyan
                                )
                                Text(formatDurationMs(durationMs), style = MaterialTheme.typography.labelMedium, color = TextMuted)
                            }
                            Spacer(Modifier.height(4.dp))
                            LinearProgressIndicator(
                                progress = { progress },
                                color = if (pendingSeekTargetMs != null) SignalAmber else BroadcastCyan,
                                trackColor = ElevatedSlate,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(3.dp))
                            )
                        }
                    }

                    Spacer(Modifier.width(18.dp))

                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (techInfo.resolution.isNotBlank()) TvBadge(text = techInfo.resolution)
                            if (techInfo.videoCodec.isNotBlank()) TvBadge(text = techInfo.videoCodec, contentColor = SignalAmber)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (techInfo.audioCodec.isNotBlank()) TvBadge(text = techInfo.audioCodec, contentColor = TextSecondary)
                            if (techInfo.bitrateKbps > 0) TvBadge(text = "${techInfo.bitrateKbps} kbps", contentColor = TextSecondary)
                            if (techInfo.frameRate.isNotBlank()) TvBadge(text = techInfo.frameRate, contentColor = TextSecondary)
                        }
                    }
                }

                if (showSettingsBar) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TvActionButton(
                            text = if (isPlaying) "Pause" else "Play",
                            icon = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            isPrimary = true,
                            onClick = { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() },
                            modifier = Modifier.focusRequester(settingsFirstButtonFocus),
                            testTag = "player_play_pause_button"
                        )
                        if (!isLive) {
                            TvActionButton(
                                text = "-15s",
                                icon = Icons.Default.FastRewind,
                                onClick = { requestDebouncedSeek(-15_000L) },
                                testTag = "player_rewind_button"
                            )
                            TvActionButton(
                                text = "+15s",
                                icon = Icons.Default.FastForward,
                                onClick = { requestDebouncedSeek(+15_000L) },
                                testTag = "player_forward_button"
                            )
                        }
                        TvActionButton(
                            text = "Audio (${audioTracks.size})",
                            icon = Icons.Default.Audiotrack,
                            onClick = { trackPickerMode = TrackPickerMode.AUDIO },
                            testTag = "player_audio_tracks_button"
                        )
                        TvActionButton(
                            text = "Subtitles (${subtitleTracks.size})",
                            icon = Icons.Default.ClosedCaption,
                            onClick = { trackPickerMode = TrackPickerMode.SUBTITLES },
                            testTag = "player_subtitles_button"
                        )
                        TvActionButton(
                            text = "Aspect: ${aspectMode.label}",
                            icon = Icons.Default.AspectRatio,
                            onClick = {
                                val modes = AspectRatioMode.entries
                                aspectMode = modes[(modes.indexOf(aspectMode) + 1) % modes.size]
                            },
                            testTag = "player_aspect_button"
                        )
                        TvActionButton(
                            text = if (item.isFavorite) "Saved" else "Fav",
                            icon = if (item.isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                            onClick = { onToggleFavorite(item) },
                            testTag = "player_favorite_button"
                        )
                        TvActionButton(
                            text = "Reconnect",
                            icon = Icons.Default.Refresh,
                            onClick = {
                                val pos = if (isLive) null else (pendingSeekTargetMs ?: desiredSeekPositionMs.takeIf { it > 2_000L } ?: currentPosMs)
                                onRefreshStream(pos, false)
                            },
                            testTag = "player_reconnect_button"
                        )
                        TvActionButton(
                            text = "Close",
                            icon = Icons.Default.Tune,
                            onClick = { showSettingsBar = false },
                            testTag = "player_hide_controls_button"
                        )
                    }
                }
            }
        }

        // ---------------------------------------------------------------------
        // AUDIO / SUBTITLE TRACK SWITCHER OVERLAY
        // ---------------------------------------------------------------------
        if (trackPickerMode != TrackPickerMode.NONE) {
            val isAudio = trackPickerMode == TrackPickerMode.AUDIO
            val options = if (isAudio) audioTracks else subtitleTracks

            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(380.dp)
                    .background(ObsidianVoid.copy(alpha = 0.94f))
                    .border(1.dp, DividerSlate)
                    .padding(20.dp)
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isAudio) "Audio Tracks" else "Subtitle Tracks",
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary
                        )
                        TvActionButton(
                            text = "Done",
                            onClick = { trackPickerMode = TrackPickerMode.NONE },
                            modifier = if (options.isEmpty() && isAudio) Modifier.focusRequester(trackPickerFirstFocus) else Modifier
                        )
                    }
                    Spacer(Modifier.height(14.dp))

                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!isAudio) {
                            item(key = "sub_off") {
                                TvCheckboxRow(
                                    title = "Subtitles Off",
                                    checked = subtitleTracks.none { it.isSelected },
                                    onToggle = {
                                        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                            .buildUpon()
                                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                            .build()
                                        trackPickerMode = TrackPickerMode.NONE
                                    },
                                    modifier = Modifier.focusRequester(trackPickerFirstFocus)
                                )
                            }
                        }

                        if (options.isEmpty()) {
                            item(key = "no_tracks") {
                                Text(
                                    text = if (isAudio) "Using default audio track." else "No embedded subtitle tracks detected.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextMuted,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        } else {
                            itemsIndexed(options, key = { _, t -> "${t.groupIndex}_${t.trackIndex}" }) { idx, track ->
                                TvCheckboxRow(
                                    title = track.label,
                                    subtitle = track.language,
                                    checked = track.isSelected,
                                    onToggle = {
                                        val tracksGroups = exoPlayer.currentTracks.groups
                                        val mediaTrackGroup = tracksGroups.getOrNull(track.groupIndex)?.mediaTrackGroup
                                        if (mediaTrackGroup != null) {
                                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                .buildUpon()
                                                .setTrackTypeDisabled(
                                                    if (isAudio) C.TRACK_TYPE_AUDIO else C.TRACK_TYPE_TEXT,
                                                    false
                                                )
                                                .setOverrideForType(
                                                    TrackSelectionOverride(mediaTrackGroup, track.trackIndex)
                                                )
                                                .build()
                                        }
                                        trackPickerMode = TrackPickerMode.NONE
                                    },
                                    modifier = if (isAudio && idx == 0) Modifier.focusRequester(trackPickerFirstFocus) else Modifier
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveChannelsOverlayDrawer(
    channels: List<MediaItem>,
    currentChannelId: String,
    epgByChannelId: Map<String, List<EpgProgram>>,
    onSelectChannel: (MediaItem) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val overlayFocusRequester = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val openedAtMs = remember { System.currentTimeMillis() }

    val initialIndex = remember(channels, currentChannelId) {
        channels.indexOfFirst { it.id == currentChannelId }.coerceAtLeast(0)
    }
    var focusedIndex by remember(channels) { mutableIntStateOf(initialIndex) }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = (initialIndex - 3).coerceAtLeast(0)
    )
    var activeScrollJob by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(channels.size) {
        if (channels.isNotEmpty() && focusedIndex !in channels.indices) {
            focusedIndex = focusedIndex.coerceIn(0, channels.lastIndex)
        }
    }

    LaunchedEffect(Unit) {
        runCatching { overlayFocusRequester.requestFocus() }
        delay(50L)
        runCatching { overlayFocusRequester.requestFocus() }
    }

    fun moveSelection(delta: Int) {
        if (channels.isEmpty()) return
        val next = (focusedIndex + delta).coerceIn(0, channels.lastIndex)
        if (next != focusedIndex) {
            focusedIndex = next
            activeScrollJob?.cancel()
            activeScrollJob = scope.launch {
                scrollFocusedChannelIntoView(
                    listState = listState,
                    targetIndex = next,
                    totalCount = channels.size
                )
            }
        }
    }

    Column(
        modifier = modifier
            .background(ObsidianVoid.copy(alpha = 0.92f))
            .border(1.dp, DividerSlate.copy(alpha = 0.6f))
            .padding(horizontal = 16.dp, vertical = 16.dp)
            .focusRequester(overlayFocusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                val code = keyEvent.nativeKeyEvent.keyCode
                if (keyEvent.type == KeyEventType.KeyUp) {
                    return@onPreviewKeyEvent when (code) {
                        AndroidKeyEvent.KEYCODE_DPAD_UP,
                        AndroidKeyEvent.KEYCODE_DPAD_DOWN,
                        AndroidKeyEvent.KEYCODE_DPAD_LEFT,
                        AndroidKeyEvent.KEYCODE_DPAD_RIGHT,
                        AndroidKeyEvent.KEYCODE_DPAD_CENTER,
                        AndroidKeyEvent.KEYCODE_ENTER,
                        AndroidKeyEvent.KEYCODE_NUMPAD_ENTER,
                        AndroidKeyEvent.KEYCODE_CHANNEL_UP,
                        AndroidKeyEvent.KEYCODE_CHANNEL_DOWN,
                        AndroidKeyEvent.KEYCODE_PAGE_UP,
                        AndroidKeyEvent.KEYCODE_PAGE_DOWN -> true
                        else -> false
                    }
                }
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false

                when (code) {
                    AndroidKeyEvent.KEYCODE_DPAD_DOWN -> {
                        moveSelection(+1)
                        true
                    }

                    AndroidKeyEvent.KEYCODE_DPAD_UP -> {
                        moveSelection(-1)
                        true
                    }

                    AndroidKeyEvent.KEYCODE_CHANNEL_DOWN,
                    AndroidKeyEvent.KEYCODE_PAGE_DOWN -> {
                        moveSelection(+8)
                        true
                    }

                    AndroidKeyEvent.KEYCODE_CHANNEL_UP,
                    AndroidKeyEvent.KEYCODE_PAGE_UP -> {
                        moveSelection(-8)
                        true
                    }

                    AndroidKeyEvent.KEYCODE_DPAD_CENTER,
                    AndroidKeyEvent.KEYCODE_ENTER,
                    AndroidKeyEvent.KEYCODE_NUMPAD_ENTER -> {
                        if (keyEvent.nativeKeyEvent.repeatCount == 0) {
                            channels.getOrNull(focusedIndex)?.let(onSelectChannel)
                        }
                        true
                    }

                    AndroidKeyEvent.KEYCODE_BACK,
                    AndroidKeyEvent.KEYCODE_ESCAPE -> {
                        onClose()
                        true
                    }

                    AndroidKeyEvent.KEYCODE_DPAD_LEFT,
                    AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                        // Trap horizontal D-Pad presses so diagonal bumps never steal focus out of the list
                        true
                    }

                    else -> false
                }
            }
            .testTag("live_channels_overlay")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Live Channels",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                    maxLines = 1
                )
                Text(
                    text = if (channels.isNotEmpty()) {
                        "${focusedIndex + 1} / ${channels.size} • ▲▼ Move • OK Watch"
                    } else {
                        "No channels available"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    maxLines = 1
                )
            }
            Spacer(Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(ElevatedSlate)
                    .border(1.dp, DividerSlate.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                    .pointerInput(onClose) {
                        detectTapGestures(onTap = { onClose() })
                    }
                    .padding(horizontal = 12.dp, vertical = 7.dp)
                    .testTag("player_overlay_close_button")
            ) {
                Text(
                    text = "Back • Close",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        LazyColumn(
            state = listState,
            verticalArrangement = Arrangement.spacedBy(5.dp),
            contentPadding = PaddingValues(vertical = 2.dp),
            modifier = Modifier
                .fillMaxSize()
                .testTag("live_channels_overlay_list")
        ) {
            itemsIndexed(
                items = channels,
                key = { _, ch -> ch.id }
            ) { index, ch ->
                val isCurrent = ch.id == currentChannelId
                val isFocused = index == focusedIndex
                val programTitle = remember(ch.id, epgByChannelId, openedAtMs) {
                    val chEpgKey = ch.epgChannelId.ifBlank { ch.id }
                    val programs = epgByChannelId[chEpgKey]
                    val current = programs?.firstOrNull { it.isCurrentAt(openedAtMs) }
                        ?: programs?.firstOrNull()
                    current?.title ?: "Live Stream"
                }

                OverlayChannelRow(
                    channel = ch,
                    index = index,
                    isCurrent = isCurrent,
                    isFocused = isFocused,
                    programTitle = programTitle,
                    onSelect = {
                        focusedIndex = index
                        onSelectChannel(ch)
                    }
                )
            }
        }
    }
}

@Composable
private fun OverlayChannelRow(
    channel: MediaItem,
    index: Int,
    isCurrent: Boolean,
    isFocused: Boolean,
    programTitle: String,
    onSelect: () -> Unit
) {
    val bgColor = when {
        isFocused -> HighlightSlate
        isCurrent -> BroadcastCyanDeep.copy(alpha = 0.36f)
        else -> ObsidianBase.copy(alpha = 0.78f)
    }
    val borderColor = when {
        isFocused -> BroadcastCyan
        isCurrent -> BroadcastCyan.copy(alpha = 0.35f)
        else -> Color.Transparent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(58.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .border(
                width = if (isFocused) 1.5.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(8.dp)
            )
            .pointerInput(channel.id, onSelect) {
                detectTapGestures(onTap = { onSelect() })
            }
            .padding(horizontal = 10.dp)
            .testTag("overlay_channel_${channel.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isFocused) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(30.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(BroadcastCyan)
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = (index + 1).toString().padStart(3, '0'),
            style = MaterialTheme.typography.labelMedium,
            color = if (isFocused || isCurrent) BroadcastCyan else TextMuted,
            modifier = Modifier.width(34.dp)
        )
        ChannelLogoThumbnail(
            title = channel.title,
            logoUrl = channel.posterUrl,
            modifier = Modifier.size(36.dp)
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = channel.title,
                style = MaterialTheme.typography.titleSmall,
                color = if (isFocused || isCurrent) TextPrimary else TextSecondary,
                fontWeight = if (isFocused || isCurrent) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = programTitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (isFocused) TextSecondary else TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (isCurrent) {
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(BroadcastCyan)
            )
        }
    }
}

private suspend fun scrollFocusedChannelIntoView(
    listState: LazyListState,
    targetIndex: Int,
    totalCount: Int
) {
    if (totalCount <= 0) return
    val layoutInfo = listState.layoutInfo
    val visibleItems = layoutInfo.visibleItemsInfo
    if (visibleItems.isEmpty()) {
        listState.scrollToItem((targetIndex - 3).coerceAtLeast(0))
        return
    }

    val viewportStart = layoutInfo.viewportStartOffset
    val viewportEnd = layoutInfo.viewportEndOffset
    val fullyVisible = visibleItems.filter { info ->
        info.offset >= viewportStart && (info.offset + info.size) <= viewportEnd
    }
    val firstFullIndex = fullyVisible.firstOrNull()?.index ?: visibleItems.first().index
    val lastFullIndex = fullyVisible.lastOrNull()?.index ?: visibleItems.last().index
    val fullCount = (lastFullIndex - firstFullIndex + 1).coerceAtLeast(1)
    val margin = when {
        fullCount >= 6 -> 2
        fullCount >= 4 -> 1
        else -> 0
    }

    when {
        targetIndex < firstFullIndex - 2 || targetIndex > lastFullIndex + 2 -> {
            val desiredFirst = (targetIndex - (fullCount / 2)).coerceIn(0, (totalCount - 1).coerceAtLeast(0))
            listState.scrollToItem(desiredFirst)
        }

        targetIndex < firstFullIndex + margin -> {
            val desiredFirst = (targetIndex - margin).coerceAtLeast(0)
            if (desiredFirst != listState.firstVisibleItemIndex || listState.firstVisibleItemScrollOffset != 0) {
                listState.scrollToItem(desiredFirst)
            }
        }

        targetIndex > lastFullIndex - margin -> {
            val maxFirst = (totalCount - fullCount).coerceAtLeast(0)
            val desiredFirst = (targetIndex - (fullCount - 1 - margin)).coerceIn(0, maxFirst)
            if (desiredFirst != listState.firstVisibleItemIndex || listState.firstVisibleItemScrollOffset != 0) {
                listState.scrollToItem(desiredFirst)
            }
        }
    }
}

@OptIn(UnstableApi::class)
private fun mapAspectMode(mode: AspectRatioMode): Int = when (mode) {
    AspectRatioMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
    AspectRatioMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
    AspectRatioMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
    AspectRatioMode.RATIO_16_9 -> AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH
}

private fun simplifyCodec(raw: String): String {
    val lower = raw.lowercase()
    return when {
        lower.contains("hevc") || lower.contains("h265") || lower.contains("hev1") -> "HEVC/H.265"
        lower.contains("avc") || lower.contains("h264") -> "H.264"
        lower.contains("av01") || lower.contains("av1") -> "AV1"
        lower.contains("vp9") -> "VP9"
        lower.contains("eac3") -> "Dolby Digital+"
        lower.contains("ac3") -> "AC3"
        lower.contains("mp4a") || lower.contains("aac") -> "AAC"
        lower.contains("opus") -> "OPUS"
        lower.contains("mpeg") -> "MPEG"
        else -> raw.substringAfter('/').uppercase().take(10)
    }
}
