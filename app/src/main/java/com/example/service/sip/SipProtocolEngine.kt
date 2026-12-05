package com.example.service.sip

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.util.Log
import com.example.domain.model.SipAccount
import com.example.domain.model.SipRegistrationStatus
import com.example.domain.model.SipTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.SSLSocketFactory
import kotlin.math.min

interface SipProtocolCallbacks {
    fun onRegistrationChanged(accountId: Long, status: SipRegistrationStatus, detail: String)
    fun onIncomingCall(accountId: Long, callId: String, remoteUri: String, remoteSdpIp: String?, remoteRtpPort: Int)
    fun onOutgoingCallRinging(callId: String, hasEarlyMedia: Boolean)
    fun onCallConnected(callId: String, remoteSdpIp: String, remoteRtpPort: Int)
    fun onCallEnded(callId: String, reason: String)
    fun onIncomingMessage(accountId: Long, fromUri: String, body: String)
    fun onBalanceMessageDetected(accountId: Long, rawText: String)
    fun onPcmAudioCaptured(callId: String, mixedPcm16Mono8k: ShortArray)
}

/**
 * Pure-Kotlin RFC 3261 / RFC 3428 SIP & G.711 PCMU RTP Stack over UDP, TCP, and TLS.
 * Supports multi-account concurrent registration, Digest MD5 auth, INVITE/ACK/BYE,
 * SIP MESSAGE IM, SIP INFO DTMF/Balance, and bidirectional RTP audio with live PCM mix hook.
 */
class SipProtocolEngine(
    private val callbacks: SipProtocolCallbacks
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cseqCounter = AtomicInteger(1)
    private val sessions = ConcurrentHashMap<Long, SipAccountSession>()
    private val activeCalls = ConcurrentHashMap<String, SipCallDialog>()

    private data class SipCallDialog(
        val callId: String,
        val accountId: Long,
        val remoteUri: String,
        val localTag: String,
        var remoteTag: String = "",
        var remoteContactUri: String = "",
        var branch: String = "z9hG4bK-${UUID.randomUUID().toString().take(8)}",
        var inboundCseq: String = "",
        var inboundViaHeaders: List<String> = emptyList(),
        var inboundRecordRoutes: List<String> = emptyList(),
        var inboundFromHeader: String = "",
        var inboundToHeader: String = "",
        var rtpSocket: DatagramSocket? = null,
        var localRtpPort: Int = 0,
        var remoteIp: String = "",
        var remotePort: Int = 0,
        var payloadType: Int = 0,
        var audioJob: Job? = null,
        var inviteWatchdogJob: Job? = null,
        val isMuted: AtomicBoolean = AtomicBoolean(false),
        val isOnHold: AtomicBoolean = AtomicBoolean(false),
        val isConnected: AtomicBoolean = AtomicBoolean(false),
        @Volatile var inviteReplyReceived: Boolean = false,
        @Volatile var inviteAuthAttempted: Boolean = false,
        var lastInvitePacket: String = ""
    )

    private inner class SipAccountSession(
        var account: SipAccount,
        var password: String,
        var effectiveHost: String = sanitizeHost(account.domain),
        var effectivePort: Int = account.port
    ) {
        var udpSocket: DatagramSocket? = null
        var tcpSocket: Socket? = null
        var tcpOut: OutputStream? = null
        var listenerJob: Job? = null
        var keepAliveJob: Job? = null
        var registerWatchdogJob: Job? = null
        var localIp: String = "0.0.0.0"
        var localPort: Int = 5060
        var publicIp: String? = null
        var publicPort: Int? = null
        var registerCallId: String = UUID.randomUUID().toString()
        var registerTag: String = UUID.randomUUID().toString().take(8)
        var lastAuthHeader: String? = null
        @Volatile var registerReplyReceived: Boolean = false
        @Volatile var authAttempted: Boolean = false
        @Volatile var fallbackTried: Boolean = false
    }

    fun startAccount(account: SipAccount, password: String, preserveActiveCalls: Boolean = false) {
        val cleanHost = sanitizeHost(account.domain)
        val effectivePort = extractPortIfEmbedded(account.domain) ?: account.port
        val hasOngoingCallForAccount = activeCalls.values.any { it.accountId == account.id }
        val existingSession = sessions[account.id]
        if (preserveActiveCalls && hasOngoingCallForAccount && existingSession != null &&
            (existingSession.udpSocket?.isClosed == false || existingSession.tcpOut != null)
        ) {
            existingSession.account = account.copy(domain = cleanHost, port = effectivePort)
            existingSession.password = password
            scope.launch {
                runCatching { sendRegister(existingSession, existingSession.lastAuthHeader) }
            }
            return
        }

        stopAccount(account.id)
        if (!account.enabled) {
            callbacks.onRegistrationChanged(account.id, SipRegistrationStatus.DISABLED, "Disabled")
            return
        }
        if (cleanHost.isEmpty()) {
            callbacks.onRegistrationChanged(account.id, SipRegistrationStatus.FAILED, "Invalid SIP server domain")
            return
        }
        val sanitizedAccount = account.copy(domain = cleanHost, port = effectivePort)
        callbacks.onRegistrationChanged(account.id, SipRegistrationStatus.CONNECTING, "Connecting to $cleanHost:$effectivePort...")

        val session = SipAccountSession(sanitizedAccount, password, cleanHost, effectivePort)
        sessions[account.id] = session

        session.listenerJob = scope.launch {
            try {
                val remoteAddr = resolvePreferIpv4(session.effectiveHost)
                when (sanitizedAccount.transport) {
                    SipTransport.UDP -> {
                        val sock = DatagramSocket()
                        sock.soTimeout = 0
                        session.udpSocket = sock
                        session.localPort = sock.localPort
                        session.localIp = resolveLocalIp(remoteAddr)
                        sendRegister(session, authHeader = null)
                        startRegisterWatchdog(session)
                        startKeepAlive(session)
                        listenUdp(session)
                    }
                    SipTransport.TCP -> {
                        val sock = Socket()
                        sock.connect(InetSocketAddress(remoteAddr, session.effectivePort), 6000)
                        session.tcpSocket = sock
                        session.tcpOut = sock.getOutputStream()
                        session.localPort = sock.localPort
                        session.localIp = sock.localAddress.hostAddress ?: "0.0.0.0"
                        sendRegister(session, authHeader = null)
                        startRegisterWatchdog(session)
                        startKeepAlive(session)
                        listenStream(session, sock)
                    }
                    SipTransport.TLS -> {
                        val factory = SSLSocketFactory.getDefault()
                        val sock = factory.createSocket(remoteAddr, session.effectivePort)
                        session.tcpSocket = sock
                        session.tcpOut = sock.getOutputStream()
                        session.localPort = sock.localPort
                        session.localIp = sock.localAddress.hostAddress ?: "0.0.0.0"
                        sendRegister(session, authHeader = null)
                        startRegisterWatchdog(session)
                        startKeepAlive(session)
                        listenStream(session, sock)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "SIP transport error for ${session.effectiveHost}: ${e.message}")
                callbacks.onRegistrationChanged(
                    account.id,
                    SipRegistrationStatus.FAILED,
                    e.localizedMessage ?: "Cannot reach ${session.effectiveHost}:${session.effectivePort}"
                )
            }
        }
    }

    fun stopAccount(accountId: Long) {
        val existing = sessions.remove(accountId) ?: return
        existing.registerWatchdogJob?.cancel()
        existing.keepAliveJob?.cancel()
        existing.listenerJob?.cancel()
        runCatching { existing.udpSocket?.close() }
        runCatching { existing.tcpSocket?.close() }
    }

    fun stopAll() {
        sessions.keys.toList().forEach { stopAccount(it) }
        activeCalls.keys.toList().forEach { hangupCall(it) }
    }

    fun hasActiveSession(accountId: Long): Boolean = sessions.containsKey(accountId)

    fun placeCall(accountId: Long, destinationNumber: String): String? {
        val session = sessions[accountId] ?: return null
        val trimmed = destinationNumber.trim()
        val cleanDest = if (trimmed.contains("@") || trimmed.startsWith("sip:", ignoreCase = true)) {
            trimmed.replace(" ", "")
        } else {
            trimmed.replace(Regex("""[\s\-()]"""), "")
        }
        if (cleanDest.isEmpty()) return null

        val remoteUri = if (cleanDest.startsWith("sip:", ignoreCase = true)) {
            cleanDest
        } else {
            "sip:$cleanDest@${session.account.domain}"
        }
        val callId = UUID.randomUUID().toString()
        val localTag = UUID.randomUUID().toString().take(8)
        val dialog = SipCallDialog(
            callId = callId,
            accountId = accountId,
            remoteUri = remoteUri,
            localTag = localTag
        )
        activeCalls[callId] = dialog

        scope.launch {
            runCatching {
                // Wait briefly if transport socket is still opening
                var waitMs = 0
                while (waitMs < 3000 &&
                    session.udpSocket == null &&
                    session.tcpOut == null &&
                    sessions[accountId] === session
                ) {
                    delay(100L)
                    waitMs += 100
                }
                if (session.udpSocket == null && session.tcpOut == null) {
                    throw IllegalStateException("SIP transport not connected (${session.effectiveHost}:${session.effectivePort})")
                }

                val rtpSock = DatagramSocket()
                dialog.rtpSocket = rtpSock
                dialog.localRtpPort = rtpSock.localPort
                val sdpIp = session.publicIp ?: session.localIp
                val sdp = buildSdp(sdpIp, dialog.localRtpPort, sendOnly = false)
                val invite = buildRequest(
                    method = "INVITE",
                    requestUri = remoteUri,
                    session = session,
                    callId = callId,
                    fromTag = localTag,
                    toUri = remoteUri,
                    toTag = null,
                    cseq = cseqCounter.getAndIncrement(),
                    branch = dialog.branch,
                    authHeader = null,
                    contentType = "application/sdp",
                    body = sdp
                )
                dialog.lastInvitePacket = invite
                sendRaw(session, invite)

                dialog.inviteWatchdogJob = scope.launch {
                    for (d in listOf(900L, 1600L, 2500L)) {
                        delay(d)
                        if (!isActive || dialog.inviteReplyReceived || activeCalls[callId] !== dialog) return@launch
                        if (session.account.transport == SipTransport.UDP) {
                            runCatching { sendRaw(session, dialog.lastInvitePacket) }
                        }
                    }
                    delay(7000L)
                    if (isActive && !dialog.inviteReplyReceived && activeCalls[callId] === dialog) {
                        activeCalls.remove(callId)
                        runCatching { dialog.rtpSocket?.close() }
                        callbacks.onCallEnded(callId, "No call response from ${session.effectiveHost}:${session.effectivePort}")
                    }
                }
            }.onFailure { err ->
                activeCalls.remove(callId)
                runCatching { dialog.rtpSocket?.close() }
                callbacks.onCallEnded(callId, err.localizedMessage ?: "Failed to start SIP call")
            }
        }
        return callId
    }

    fun answerIncomingCall(callId: String) {
        val dialog = activeCalls[callId] ?: return
        val session = sessions[dialog.accountId] ?: return
        scope.launch {
            if (dialog.rtpSocket == null) {
                val rtp = DatagramSocket()
                dialog.rtpSocket = rtp
                dialog.localRtpPort = rtp.localPort
            }
            val sdp = buildSdp(session.publicIp ?: session.localIp, dialog.localRtpPort, sendOnly = false)
            val ok = buildResponse(
                code = 200,
                reason = "OK",
                session = session,
                callId = callId,
                fromUri = dialog.remoteUri,
                fromTag = dialog.remoteTag,
                toUri = session.account.sipUri,
                toTag = dialog.localTag,
                cseqHeader = dialog.inboundCseq.ifEmpty { "1 INVITE" },
                viaBranch = dialog.branch,
                viaHeaders = dialog.inboundViaHeaders,
                recordRoutes = dialog.inboundRecordRoutes,
                rawFromHeader = dialog.inboundFromHeader.ifBlank { null },
                rawToHeader = dialog.inboundToHeader.ifBlank { null },
                contentType = "application/sdp",
                body = sdp
            )
            sendRaw(session, ok)
            if (dialog.remoteIp.isNotEmpty() && dialog.remotePort > 0) {
                dialog.isConnected.set(true)
                startRtpMedia(dialog)
                callbacks.onCallConnected(callId, dialog.remoteIp, dialog.remotePort)
            }
        }
    }

    fun hangupCall(callId: String) {
        val dialog = activeCalls.remove(callId) ?: return
        dialog.inviteWatchdogJob?.cancel()
        dialog.audioJob?.cancel()
        runCatching { dialog.rtpSocket?.close() }
        val session = sessions[dialog.accountId] ?: return
        scope.launch {
            val targetUri = dialog.remoteContactUri.ifEmpty { dialog.remoteUri }
            val method = if (dialog.isConnected.get()) "BYE" else "CANCEL"
            val pkt = buildRequest(
                method = method,
                requestUri = targetUri,
                session = session,
                callId = dialog.callId,
                fromTag = dialog.localTag,
                toUri = dialog.remoteUri,
                toTag = dialog.remoteTag.ifEmpty { null },
                cseq = cseqCounter.getAndIncrement(),
                branch = if (method == "CANCEL") dialog.branch else "z9hG4bK-${UUID.randomUUID().toString().take(8)}",
                authHeader = null
            )
            runCatching { sendRaw(session, pkt) }
            callbacks.onCallEnded(callId, "Call ended")
        }
    }

    fun setMuted(callId: String, muted: Boolean) {
        activeCalls[callId]?.isMuted?.set(muted)
    }

    fun setHold(callId: String, hold: Boolean) {
        val dialog = activeCalls[callId] ?: return
        dialog.isOnHold.set(hold)
        val session = sessions[dialog.accountId] ?: return
        scope.launch {
            val sdp = buildSdp(session.localIp, dialog.localRtpPort, sendOnly = hold)
            val reInvite = buildRequest(
                method = "INVITE",
                requestUri = dialog.remoteUri,
                session = session,
                callId = dialog.callId,
                fromTag = dialog.localTag,
                toUri = dialog.remoteUri,
                toTag = dialog.remoteTag.ifEmpty { null },
                cseq = cseqCounter.getAndIncrement(),
                branch = "z9hG4bK-${UUID.randomUUID().toString().take(8)}",
                authHeader = null,
                contentType = "application/sdp",
                body = sdp
            )
            sendRaw(session, reInvite)
        }
    }

    fun sendDtmf(callId: String, digit: Char) {
        val dialog = activeCalls[callId] ?: return
        val session = sessions[dialog.accountId] ?: return
        scope.launch {
            val body = "Signal=$digit\r\nDuration=160\r\n"
            val info = buildRequest(
                method = "INFO",
                requestUri = dialog.remoteUri,
                session = session,
                callId = dialog.callId,
                fromTag = dialog.localTag,
                toUri = dialog.remoteUri,
                toTag = dialog.remoteTag.ifEmpty { null },
                cseq = cseqCounter.getAndIncrement(),
                branch = "z9hG4bK-${UUID.randomUUID().toString().take(8)}",
                authHeader = null,
                contentType = "application/dtmf-relay",
                body = body
            )
            sendRaw(session, info)
        }
    }

    fun sendSipMessage(accountId: Long, destination: String, text: String): Boolean {
        val session = sessions[accountId] ?: return false
        val targetUri = if (destination.startsWith("sip:")) destination else "sip:$destination@${session.account.domain}"
        scope.launch {
            val msg = buildRequest(
                method = "MESSAGE",
                requestUri = targetUri,
                session = session,
                callId = UUID.randomUUID().toString(),
                fromTag = UUID.randomUUID().toString().take(8),
                toUri = targetUri,
                toTag = null,
                cseq = cseqCounter.getAndIncrement(),
                branch = "z9hG4bK-${UUID.randomUUID().toString().take(8)}",
                authHeader = session.lastAuthHeader,
                contentType = "text/plain; charset=UTF-8",
                body = text
            )
            sendRaw(session, msg)
        }
        return true
    }

    fun queryBalanceViaSipMessage(accountId: Long, serviceCode: String = "*100#") {
        val session = sessions[accountId] ?: return
        sendSipMessage(accountId, "balance@${session.account.domain}", serviceCode)
    }

    private fun startRegisterWatchdog(session: SipAccountSession) {
        session.registerWatchdogJob?.cancel()
        session.registerWatchdogJob = scope.launch {
            val delays = listOf(1000L, 1800L, 2500L)
            for (d in delays) {
                delay(d)
                if (!isActive || session.registerReplyReceived || sessions[session.account.id] !== session) return@launch
                runCatching { sendRegister(session, session.lastAuthHeader) }
            }
            if (!session.registerReplyReceived && !session.fallbackTried &&
                !session.effectiveHost.startsWith("sip.", ignoreCase = true) &&
                !isIpAddress(session.effectiveHost)
            ) {
                val altHost = "sip.${session.effectiveHost}"
                val altResolved = runCatching { resolvePreferIpv4(altHost) }.getOrNull()
                if (altResolved != null) {
                    session.fallbackTried = true
                    session.effectiveHost = altHost
                    callbacks.onRegistrationChanged(
                        session.account.id,
                        SipRegistrationStatus.CONNECTING,
                        "Trying $altHost:${session.effectivePort}..."
                    )
                    repeat(2) {
                        if (!isActive || session.registerReplyReceived || sessions[session.account.id] !== session) return@launch
                        runCatching { sendRegister(session, null) }
                        delay(2000L)
                    }
                }
            }
            if (isActive && !session.registerReplyReceived && sessions[session.account.id] === session) {
                callbacks.onRegistrationChanged(
                    session.account.id,
                    SipRegistrationStatus.FAILED,
                    "No SIP reply from ${session.account.domain}:${session.effectivePort}. Check SIP Server IP/Domain or try TCP."
                )
            }
        }
    }

    private fun startKeepAlive(session: SipAccountSession) {
        session.keepAliveJob?.cancel()
        session.keepAliveJob = scope.launch {
            var tick = 0
            while (isActive) {
                delay(45_000L)
                tick++
                runCatching {
                    val options = buildRequest(
                        method = "OPTIONS",
                        requestUri = "sip:${session.account.domain}",
                        session = session,
                        callId = UUID.randomUUID().toString(),
                        fromTag = UUID.randomUUID().toString().take(8),
                        toUri = "sip:${session.account.domain}",
                        toTag = null,
                        cseq = cseqCounter.getAndIncrement(),
                        branch = "z9hG4bK-${UUID.randomUUID().toString().take(8)}",
                        authHeader = null
                    )
                    sendRaw(session, options)
                    if (tick % 3 == 0) {
                        sendRegister(session, session.lastAuthHeader)
                    }
                }
            }
        }
    }

    private suspend fun listenUdp(session: SipAccountSession) {
        val sock = session.udpSocket ?: return
        val buffer = ByteArray(8192)
        while (scope.isActive && !sock.isClosed) {
            val packet = DatagramPacket(buffer, buffer.size)
            sock.receive(packet)
            val raw = String(packet.data, 0, packet.length, Charsets.UTF_8)
            handleSipPacket(session, raw)
        }
    }

    private suspend fun listenStream(session: SipAccountSession, sock: Socket) {
        val input = BufferedInputStream(sock.getInputStream())
        while (scope.isActive && !sock.isClosed) {
            val headers = readSipHeaders(input) ?: break
            if (headers.isBlank()) continue
            val contentLength = (extractHeader(headers, "Content-Length")
                ?: extractHeader(headers, "l"))
                ?.toIntOrNull()?.coerceIn(0, 1_048_576) ?: 0
            val body = if (contentLength > 0) {
                val bytes = ByteArray(contentLength)
                var offset = 0
                while (offset < contentLength) {
                    val n = input.read(bytes, offset, contentLength - offset)
                    if (n <= 0) break
                    offset += n
                }
                String(bytes, 0, offset, Charsets.UTF_8)
            } else ""
            handleSipPacket(session, headers + body)
        }
    }

    private fun readSipHeaders(input: InputStream): String? {
        val baos = ByteArrayOutputStream()
        var matched = 0
        while (true) {
            val b = input.read()
            if (b == -1) {
                return if (baos.size() == 0) null else baos.toString(Charsets.UTF_8.name())
            }
            if (b == '\r'.code || b == '\n'.code) {
                baos.write(b)
                matched = when {
                    matched == 0 && b == '\r'.code -> 1
                    matched == 1 && b == '\n'.code -> 2
                    matched == 2 && b == '\r'.code -> 3
                    matched == 3 && b == '\n'.code -> 4
                    b == '\n'.code -> 4.takeIf { matched == 2 } ?: 0
                    else -> 0
                }
                if (matched == 4) {
                    val headerText = baos.toString(Charsets.UTF_8.name())
                    if (headerText.trim().isEmpty()) {
                        // Ignore keep-alive CRLF CRLF pings on TCP/TLS streams
                        baos.reset()
                        matched = 0
                        continue
                    }
                    return headerText
                }
            } else {
                matched = 0
                baos.write(b)
                if (baos.size() > 65_536) return null
            }
        }
    }

    private fun handleSipPacket(session: SipAccountSession, raw: String) {
        val firstLine = raw.lineSequence().firstOrNull()?.trim() ?: return
        val callId = extractHeader(raw, "Call-ID") ?: extractHeader(raw, "i") ?: ""
        val cseq = extractHeader(raw, "CSeq") ?: ""
        val body = raw.substringAfter("\r\n\r\n", "")

        extractHeader(raw, "Via")?.let { via ->
            val rec = extractParam(via, "received")
            val rport = extractParam(via, "rport").toIntOrNull()
            if (rec.isNotBlank()) session.publicIp = rec
            if (rport != null && rport > 0) session.publicPort = rport
        }

        if (firstLine.startsWith("SIP/2.0")) {
            val statusCode = firstLine.split(" ").getOrNull(1)?.toIntOrNull() ?: return
            when {
                cseq.contains("REGISTER", ignoreCase = true) -> handleRegisterResponse(session, statusCode, firstLine, raw)
                cseq.contains("INVITE", ignoreCase = true) -> handleInviteResponse(session, callId, statusCode, firstLine, raw, body)
                cseq.contains("MESSAGE", ignoreCase = true) && statusCode == 200 && body.isNotBlank() -> {
                    callbacks.onBalanceMessageDetected(session.account.id, body)
                }
            }
        } else {
            val method = firstLine.substringBefore(" ")
            val viaHeaders = extractHeaders(raw, "Via")
            val recordRoutes = extractHeaders(raw, "Record-Route")
            val rawFromHeader = extractHeader(raw, "From") ?: ""
            val rawToHeader = extractHeader(raw, "To") ?: ""
            when (method) {
                "INVITE" -> {
                    val fromUri = extractUri(rawFromHeader)
                    val fromTag = extractParam(rawFromHeader, "tag")
                    val viaBranch = extractParam(viaHeaders.firstOrNull() ?: "", "branch")
                    val contactUri = extractHeader(raw, "Contact")?.let(::extractUri)
                        ?.takeIf { it.startsWith("sip:", ignoreCase = true) } ?: ""
                    val (sdpIp, sdpPort, sdpPt) = parseSdpMedia(body)
                    val existing = activeCalls[callId]
                    if (existing != null) {
                        // Re-INVITE on active dialog (hold/media update)
                        if (!sdpIp.isNullOrBlank() && sdpPort > 0) {
                            existing.remoteIp = sdpIp
                            existing.remotePort = sdpPort
                            existing.payloadType = sdpPt
                        }
                        scope.launch {
                            val sdp = buildSdp(session.publicIp ?: session.localIp, existing.localRtpPort, sendOnly = false)
                            val ok = buildResponse(
                                code = 200,
                                reason = "OK",
                                session = session,
                                callId = callId,
                                fromUri = existing.remoteUri,
                                fromTag = existing.remoteTag,
                                toUri = session.account.sipUri,
                                toTag = existing.localTag,
                                cseqHeader = cseq,
                                viaBranch = viaBranch,
                                viaHeaders = viaHeaders,
                                recordRoutes = recordRoutes,
                                rawFromHeader = rawFromHeader.ifBlank { null },
                                rawToHeader = rawToHeader.ifBlank { null },
                                contentType = "application/sdp",
                                body = sdp
                            )
                            sendRaw(session, ok)
                        }
                        return
                    }
                    val rtpSock = DatagramSocket()
                    val dialog = SipCallDialog(
                        callId = callId,
                        accountId = session.account.id,
                        remoteUri = fromUri,
                        localTag = UUID.randomUUID().toString().take(8),
                        remoteTag = fromTag,
                        remoteContactUri = contactUri,
                        branch = viaBranch.ifEmpty { "z9hG4bK-${UUID.randomUUID().toString().take(8)}" },
                        inboundCseq = cseq,
                        inboundViaHeaders = viaHeaders,
                        inboundRecordRoutes = recordRoutes,
                        inboundFromHeader = rawFromHeader,
                        inboundToHeader = rawToHeader,
                        rtpSocket = rtpSock,
                        localRtpPort = rtpSock.localPort,
                        remoteIp = sdpIp ?: "",
                        remotePort = sdpPort,
                        payloadType = sdpPt
                    )
                    activeCalls[callId] = dialog
                    scope.launch {
                        val ringing = buildResponse(
                            code = 180,
                            reason = "Ringing",
                            session = session,
                            callId = callId,
                            fromUri = fromUri,
                            fromTag = fromTag,
                            toUri = session.account.sipUri,
                            toTag = dialog.localTag,
                            cseqHeader = cseq,
                            viaBranch = dialog.branch,
                            viaHeaders = viaHeaders,
                            recordRoutes = recordRoutes,
                            rawFromHeader = rawFromHeader.ifBlank { null },
                            rawToHeader = rawToHeader.ifBlank { null }
                        )
                        sendRaw(session, ringing)
                    }
                    callbacks.onIncomingCall(session.account.id, callId, fromUri, sdpIp, sdpPort)
                }
                "BYE", "CANCEL" -> {
                    val dialog = activeCalls.remove(callId)
                    dialog?.inviteWatchdogJob?.cancel()
                    dialog?.audioJob?.cancel()
                    runCatching { dialog?.rtpSocket?.close() }
                    scope.launch {
                        val ok = buildResponse(
                            code = 200,
                            reason = "OK",
                            session = session,
                            callId = callId,
                            fromUri = extractUri(rawFromHeader),
                            fromTag = extractParam(rawFromHeader, "tag"),
                            toUri = session.account.sipUri,
                            toTag = dialog?.localTag ?: "",
                            cseqHeader = cseq,
                            viaBranch = extractParam(viaHeaders.firstOrNull() ?: "", "branch"),
                            viaHeaders = viaHeaders,
                            recordRoutes = recordRoutes,
                            rawFromHeader = rawFromHeader.ifBlank { null },
                            rawToHeader = rawToHeader.ifBlank { null }
                        )
                        sendRaw(session, ok)
                    }
                    callbacks.onCallEnded(callId, "Remote hangup")
                }
                "MESSAGE" -> {
                    val fromUri = extractUri(rawFromHeader)
                    scope.launch {
                        val ok = buildResponse(
                            code = 200,
                            reason = "OK",
                            session = session,
                            callId = callId,
                            fromUri = fromUri,
                            fromTag = extractParam(rawFromHeader, "tag"),
                            toUri = session.account.sipUri,
                            toTag = UUID.randomUUID().toString().take(8),
                            cseqHeader = cseq,
                            viaBranch = extractParam(viaHeaders.firstOrNull() ?: "", "branch"),
                            viaHeaders = viaHeaders
                        )
                        sendRaw(session, ok)
                    }
                    if (body.isNotBlank()) {
                        callbacks.onIncomingMessage(session.account.id, fromUri, body.trim())
                        if (body.contains("balance", ignoreCase = true) ||
                            body.contains("credit", ignoreCase = true) ||
                            Regex("[$€£৳]\\s?\\d+").containsMatchIn(body)
                        ) {
                            callbacks.onBalanceMessageDetected(session.account.id, body.trim())
                        }
                    }
                }
                "OPTIONS" -> {
                    scope.launch {
                        val ok = buildResponse(
                            code = 200,
                            reason = "OK",
                            session = session,
                            callId = callId,
                            fromUri = extractUri(rawFromHeader),
                            fromTag = extractParam(rawFromHeader, "tag"),
                            toUri = session.account.sipUri,
                            toTag = UUID.randomUUID().toString().take(8),
                            cseqHeader = cseq,
                            viaBranch = extractParam(viaHeaders.firstOrNull() ?: "", "branch"),
                            viaHeaders = viaHeaders
                        )
                        sendRaw(session, ok)
                    }
                }
                "INFO" -> {
                    scope.launch {
                        val ok = buildResponse(
                            code = 200,
                            reason = "OK",
                            session = session,
                            callId = callId,
                            fromUri = extractUri(rawFromHeader),
                            fromTag = extractParam(rawFromHeader, "tag"),
                            toUri = session.account.sipUri,
                            toTag = UUID.randomUUID().toString().take(8),
                            cseqHeader = cseq,
                            viaBranch = extractParam(viaHeaders.firstOrNull() ?: "", "branch"),
                            viaHeaders = viaHeaders
                        )
                        sendRaw(session, ok)
                    }
                    if (body.isNotBlank()) {
                        callbacks.onBalanceMessageDetected(session.account.id, body.trim())
                    }
                }
            }
        }
    }

    private fun handleRegisterResponse(
        session: SipAccountSession,
        statusCode: Int,
        firstLine: String,
        raw: String
    ) {
        if (statusCode >= 200) {
            session.registerReplyReceived = true
        }
        when (statusCode) {
            200 -> {
                session.authAttempted = false
                callbacks.onRegistrationChanged(
                    session.account.id,
                    SipRegistrationStatus.REGISTERED,
                    "Registered (${session.effectiveHost}:${session.effectivePort})"
                )
            }
            401, 407 -> {
                val challenge = extractHeader(raw, "WWW-Authenticate")
                    ?: extractHeader(raw, "Proxy-Authenticate")
                    ?: run {
                        callbacks.onRegistrationChanged(
                            session.account.id,
                            SipRegistrationStatus.FAILED,
                            "Missing SIP auth challenge ($statusCode)"
                        )
                        return
                    }
                val isStale = extractParam(challenge, "stale").equals("true", ignoreCase = true)
                if (session.authAttempted && !isStale) {
                    callbacks.onRegistrationChanged(
                        session.account.id,
                        SipRegistrationStatus.FAILED,
                        "Login rejected ($statusCode): check SIP Username & Password"
                    )
                    return
                }
                val headerName = if (statusCode == 407) "Proxy-Authorization" else "Authorization"
                val auth = buildDigestAuth(
                    headerName = headerName,
                    challenge = challenge,
                    username = session.account.username,
                    password = session.password,
                    method = "REGISTER",
                    uri = "sip:${session.account.domain}"
                )
                session.lastAuthHeader = auth
                session.authAttempted = true
                scope.launch { sendRegister(session, auth) }
            }
            423 -> {
                val minExpires = extractHeader(raw, "Min-Expires")?.toIntOrNull()?.coerceAtLeast(300) ?: 3600
                scope.launch { sendRegister(session, session.lastAuthHeader, expires = minExpires) }
            }
            else -> {
                if (statusCode >= 400) {
                    callbacks.onRegistrationChanged(
                        session.account.id,
                        SipRegistrationStatus.FAILED,
                        firstLine.removePrefix("SIP/2.0 ").trim()
                    )
                }
            }
        }
    }

    private fun handleInviteResponse(
        session: SipAccountSession,
        callId: String,
        statusCode: Int,
        firstLine: String,
        raw: String,
        body: String
    ) {
        val dialog = activeCalls[callId] ?: return
        dialog.inviteReplyReceived = true
        dialog.inviteWatchdogJob?.cancel()
        when (statusCode) {
            100 -> Unit
            180, 183 -> {
                val (ip, port, pt) = parseSdpMedia(body)
                val hasEarlyMedia = (ip != null && port > 0)
                if (hasEarlyMedia && ip != null) {
                    dialog.remoteIp = ip
                    dialog.remotePort = port
                    dialog.payloadType = pt
                    if (dialog.audioJob == null) {
                        startRtpMedia(dialog)
                    }
                }
                callbacks.onOutgoingCallRinging(callId, hasEarlyMedia)
            }
            200 -> {
                dialog.remoteTag = extractParam(extractHeader(raw, "To") ?: "", "tag")
                extractHeader(raw, "Contact")?.let { c ->
                    val uri = extractUri(c)
                    if (uri.startsWith("sip:", ignoreCase = true)) {
                        dialog.remoteContactUri = uri
                    }
                }
                val (ip, port, pt) = parseSdpMedia(body)
                if (ip != null && port > 0) {
                    dialog.remoteIp = ip
                    dialog.remotePort = port
                    dialog.payloadType = pt
                }
                val ackTarget = dialog.remoteContactUri.ifEmpty { dialog.remoteUri }
                scope.launch {
                    val ack = buildRequest(
                        method = "ACK",
                        requestUri = ackTarget,
                        session = session,
                        callId = callId,
                        fromTag = dialog.localTag,
                        toUri = dialog.remoteUri,
                        toTag = dialog.remoteTag.ifEmpty { null },
                        cseq = extractHeader(raw, "CSeq")?.substringBefore(" ")?.toIntOrNull()
                            ?: cseqCounter.get(),
                        branch = "z9hG4bK-${UUID.randomUUID().toString().take(8)}",
                        authHeader = null
                    )
                    runCatching { sendRaw(session, ack) }
                }
                if (dialog.isConnected.compareAndSet(false, true)) {
                    startRtpMedia(dialog)
                    callbacks.onCallConnected(callId, dialog.remoteIp, dialog.remotePort)
                }
            }
            401, 407 -> {
                val challenge = extractHeader(raw, "WWW-Authenticate")
                    ?: extractHeader(raw, "Proxy-Authenticate")
                    ?: run {
                        activeCalls.remove(callId)
                        runCatching { dialog.rtpSocket?.close() }
                        callbacks.onCallEnded(callId, "Missing auth challenge ($statusCode)")
                        return
                    }
                val isStale = extractParam(challenge, "stale").equals("true", ignoreCase = true)
                if (dialog.inviteAuthAttempted && !isStale) {
                    activeCalls.remove(callId)
                    runCatching { dialog.rtpSocket?.close() }
                    callbacks.onCallEnded(callId, "Call auth rejected ($statusCode)")
                    return
                }
                val headerName = if (statusCode == 407) "Proxy-Authorization" else "Authorization"
                val auth = buildDigestAuth(
                    headerName = headerName,
                    challenge = challenge,
                    username = session.account.username,
                    password = session.password,
                    method = "INVITE",
                    uri = dialog.remoteUri
                )
                dialog.inviteAuthAttempted = true
                val challengeCseq = extractHeader(raw, "CSeq")?.substringBefore(" ")?.toIntOrNull()
                    ?: cseqCounter.get()
                val challengeToTag = extractParam(extractHeader(raw, "To") ?: "", "tag").ifEmpty { null }
                scope.launch {
                    val ack = buildRequest(
                        method = "ACK",
                        requestUri = dialog.remoteUri,
                        session = session,
                        callId = callId,
                        fromTag = dialog.localTag,
                        toUri = dialog.remoteUri,
                        toTag = challengeToTag,
                        cseq = challengeCseq,
                        branch = dialog.branch,
                        authHeader = null
                    )
                    runCatching { sendRaw(session, ack) }

                    val newBranch = "z9hG4bK-${UUID.randomUUID().toString().take(8)}"
                    dialog.branch = newBranch
                    dialog.inviteReplyReceived = false
                    val sdp = buildSdp(session.publicIp ?: session.localIp, dialog.localRtpPort, sendOnly = false)
                    val retryInvite = buildRequest(
                        method = "INVITE",
                        requestUri = dialog.remoteUri,
                        session = session,
                        callId = callId,
                        fromTag = dialog.localTag,
                        toUri = dialog.remoteUri,
                        toTag = null,
                        cseq = cseqCounter.getAndIncrement(),
                        branch = newBranch,
                        authHeader = auth,
                        contentType = "application/sdp",
                        body = sdp
                    )
                    dialog.lastInvitePacket = retryInvite
                    runCatching { sendRaw(session, retryInvite) }
                }
            }
            else -> {
                if (statusCode >= 400) {
                    activeCalls.remove(callId)
                    runCatching { dialog.rtpSocket?.close() }
                    callbacks.onCallEnded(callId, firstLine.removePrefix("SIP/2.0 ").trim())
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startRtpMedia(dialog: SipCallDialog) {
        val rtpSocket = dialog.rtpSocket ?: return
        val remoteIp = dialog.remoteIp
        val remotePort = dialog.remotePort
        if (remoteIp.isEmpty() || remotePort <= 0) return

        dialog.audioJob?.cancel()
        dialog.audioJob = scope.launch {
            val sampleRate = 8000
            val frameSamples = 160 // 20ms @ 8kHz G.711 PCMU
            val minRecBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(frameSamples * 4)

            val minPlayBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(frameSamples * 4)

            val recorder = runCatching {
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minRecBuf
                )
            }.getOrNull()?.takeIf { it.state == AudioRecord.STATE_INITIALIZED }
                ?: runCatching {
                    AudioRecord(
                        MediaRecorder.AudioSource.MIC,
                        sampleRate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        minRecBuf
                    )
                }.getOrNull()?.takeIf { it.state == AudioRecord.STATE_INITIALIZED }

            val aec = recorder?.let { rec ->
                runCatching {
                    if (AcousticEchoCanceler.isAvailable()) {
                        AcousticEchoCanceler.create(rec.audioSessionId)?.apply { enabled = true }
                    } else null
                }.getOrNull()
            }
            val ns = recorder?.let { rec ->
                runCatching {
                    if (NoiseSuppressor.isAvailable()) {
                        NoiseSuppressor.create(rec.audioSessionId)?.apply { enabled = true }
                    } else null
                }.getOrNull()
            }

            val player = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minPlayBuf)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            val activeRemoteAddr = AtomicReference(InetAddress.getByName(remoteIp))
            val activeRemotePort = AtomicInteger(remotePort)
            val latestRemotePcm = ShortArray(frameSamples)

            // Send initial NAT pinhole RTP packets so upstream carrier NAT maps return UDP port immediately
            val initPt = if (dialog.payloadType == 8) 8 else 0
            val pinholePkt = ByteArray(12 + frameSamples) { i ->
                when (i) {
                    0 -> 0x80.toByte()
                    1 -> initPt.toByte()
                    else -> if (i >= 12) (if (initPt == 8) 0x55 else 0xFF).toByte() else 0
                }
            }
            repeat(3) { idx ->
                pinholePkt[3] = idx.toByte()
                runCatching {
                    rtpSocket.send(
                        DatagramPacket(
                            pinholePkt,
                            pinholePkt.size,
                            activeRemoteAddr.get(),
                            activeRemotePort.get()
                        )
                    )
                }
            }

            val rxJob = launch {
                val rxBuf = ByteArray(512)
                player.play()
                while (isActive && !rtpSocket.isClosed) {
                    runCatching {
                        val pkt = DatagramPacket(rxBuf, rxBuf.size)
                        rtpSocket.receive(pkt)
                        if (pkt.length > 12) {
                            // Symmetric RTP: adapt remote endpoint if NAT rewritten
                            val srcAddr = pkt.address
                            if (srcAddr != null && !srcAddr.isAnyLocalAddress &&
                                (srcAddr != activeRemoteAddr.get() || pkt.port != activeRemotePort.get())
                            ) {
                                activeRemoteAddr.set(srcAddr)
                                activeRemotePort.set(pkt.port)
                            }
                            if (!dialog.isOnHold.get()) {
                                val pt = rxBuf[1].toInt() and 0x7F
                                val payloadLen = pkt.length - 12
                                val pcm = ShortArray(payloadLen)
                                for (i in 0 until payloadLen) {
                                    pcm[i] = if (pt == 8) alawToLinear(rxBuf[12 + i]) else ulawToLinear(rxBuf[12 + i])
                                }
                                player.write(pcm, 0, pcm.size)
                                val copyLen = min(pcm.size, latestRemotePcm.size)
                                System.arraycopy(pcm, 0, latestRemotePcm, 0, copyLen)
                            }
                        }
                    }
                }
            }

            try {
                recorder?.startRecording()
                var seq = 3
                var ts = frameSamples * 3
                val ssrc = (System.currentTimeMillis() and 0x7FFFFFFF).toInt()
                val localPcm = ShortArray(frameSamples)
                while (isActive && !rtpSocket.isClosed) {
                    val readCount = if (recorder != null && !dialog.isMuted.get() && !dialog.isOnHold.get()) {
                        recorder.read(localPcm, 0, frameSamples)
                    } else {
                        localPcm.fill(0)
                        delay(20L)
                        frameSamples
                    }

                    if (readCount > 0) {
                        val pt = if (dialog.payloadType == 8) 8 else 0
                        val rtpPacket = ByteArray(12 + readCount)
                        rtpPacket[0] = 0x80.toByte()
                        rtpPacket[1] = pt.toByte()
                        rtpPacket[2] = ((seq shr 8) and 0xFF).toByte()
                        rtpPacket[3] = (seq and 0xFF).toByte()
                        val bb = ByteBuffer.wrap(rtpPacket)
                        bb.putInt(4, ts)
                        bb.putInt(8, ssrc)
                        for (i in 0 until readCount) {
                            rtpPacket[12 + i] = if (pt == 8) linearToAlaw(localPcm[i]) else linearToUlaw(localPcm[i])
                        }
                        runCatching {
                            rtpSocket.send(
                                DatagramPacket(
                                    rtpPacket,
                                    rtpPacket.size,
                                    activeRemoteAddr.get(),
                                    activeRemotePort.get()
                                )
                            )
                        }

                        // Mix local + remote PCM for two-way VoIP recording
                        val mixed = ShortArray(readCount)
                        for (i in 0 until readCount) {
                            val rSample = if (i < latestRemotePcm.size) latestRemotePcm[i].toInt() else 0
                            val sum = (localPcm[i].toInt() + rSample) / 2
                            mixed[i] = sum.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                        }
                        callbacks.onPcmAudioCaptured(dialog.callId, mixed)

                        seq++
                        ts += readCount
                    }
                }
            } finally {
                rxJob.cancel()
                runCatching { aec?.release() }
                runCatching { ns?.release() }
                runCatching { recorder?.stop(); recorder?.release() }
                runCatching { player.stop(); player.release() }
            }
        }
    }

    private suspend fun sendRegister(session: SipAccountSession, authHeader: String?, expires: Int = 300) {
        val req = buildRequest(
            method = "REGISTER",
            requestUri = "sip:${session.account.domain}",
            session = session,
            callId = session.registerCallId,
            fromTag = session.registerTag,
            toUri = session.account.sipUri,
            toTag = null,
            cseq = cseqCounter.getAndIncrement(),
            branch = "z9hG4bK-${UUID.randomUUID().toString().take(8)}",
            authHeader = authHeader,
            expires = expires
        )
        sendRaw(session, req)
    }

    private suspend fun sendRaw(session: SipAccountSession, packet: String) {
        val bytes = packet.toByteArray(Charsets.UTF_8)
        when (session.account.transport) {
            SipTransport.UDP -> {
                val sock = session.udpSocket ?: return
                val addr = resolvePreferIpv4(session.effectiveHost)
                sock.send(DatagramPacket(bytes, bytes.size, addr, session.effectivePort))
            }
            SipTransport.TCP, SipTransport.TLS -> {
                val out = session.tcpOut ?: return
                synchronized(out) {
                    out.write(bytes)
                    out.flush()
                }
            }
        }
    }

    private fun buildRequest(
        method: String,
        requestUri: String,
        session: SipAccountSession,
        callId: String,
        fromTag: String,
        toUri: String,
        toTag: String?,
        cseq: Int,
        branch: String,
        authHeader: String?,
        expires: Int? = null,
        contentType: String? = null,
        body: String = ""
    ): String {
        val transportStr = session.account.transport.name
        val contactHost = session.publicIp ?: session.localIp
        val contactPort = session.publicPort ?: session.localPort
        val bodyBytes = body.toByteArray(Charsets.UTF_8)
        return buildString {
            append("$method $requestUri SIP/2.0\r\n")
            append("Via: SIP/2.0/$transportStr ${session.localIp}:${session.localPort};branch=$branch;rport\r\n")
            append("Max-Forwards: 70\r\n")
            append("From: \"${session.account.displayName}\" <${session.account.sipUri}>;tag=$fromTag\r\n")
            append("To: <$toUri>${if (toTag != null) ";tag=$toTag" else ""}\r\n")
            append("Call-ID: $callId\r\n")
            append("CSeq: $cseq $method\r\n")
            append("Contact: <sip:${session.account.username}@$contactHost:$contactPort;transport=${transportStr.lowercase()}>\r\n")
            append("User-Agent: NihadCaller/1.0\r\n")
            if (expires != null) append("Expires: $expires\r\n")
            if (!authHeader.isNullOrBlank()) append("$authHeader\r\n")
            if (!contentType.isNullOrBlank()) append("Content-Type: $contentType\r\n")
            append("Content-Length: ${bodyBytes.size}\r\n\r\n")
            if (body.isNotEmpty()) append(body)
        }
    }

    private fun buildResponse(
        code: Int,
        reason: String,
        session: SipAccountSession,
        callId: String,
        fromUri: String,
        fromTag: String,
        toUri: String,
        toTag: String,
        cseqHeader: String,
        viaBranch: String,
        viaHeaders: List<String> = emptyList(),
        recordRoutes: List<String> = emptyList(),
        rawFromHeader: String? = null,
        rawToHeader: String? = null,
        contentType: String? = null,
        body: String = ""
    ): String {
        val transportStr = session.account.transport.name
        val contactHost = session.publicIp ?: session.localIp
        val contactPort = session.publicPort ?: session.localPort
        val bodyBytes = body.toByteArray(Charsets.UTF_8)
        return buildString {
            append("SIP/2.0 $code $reason\r\n")
            if (viaHeaders.isNotEmpty()) {
                viaHeaders.forEach { append("Via: $it\r\n") }
            } else {
                append("Via: SIP/2.0/$transportStr ${session.localIp}:${session.localPort};branch=$viaBranch\r\n")
            }
            recordRoutes.forEach { append("Record-Route: $it\r\n") }
            if (!rawFromHeader.isNullOrBlank()) {
                append("From: $rawFromHeader\r\n")
            } else {
                append("From: <$fromUri>${if (fromTag.isNotEmpty()) ";tag=$fromTag" else ""}\r\n")
            }
            if (!rawToHeader.isNullOrBlank()) {
                val finalTo = if (toTag.isNotEmpty() && !rawToHeader.contains(";tag=", ignoreCase = true)) {
                    "$rawToHeader;tag=$toTag"
                } else rawToHeader
                append("To: $finalTo\r\n")
            } else {
                append("To: <$toUri>${if (toTag.isNotEmpty()) ";tag=$toTag" else ""}\r\n")
            }
            append("Call-ID: $callId\r\n")
            append("CSeq: $cseqHeader\r\n")
            append("Contact: <sip:${session.account.username}@$contactHost:$contactPort;transport=${transportStr.lowercase()}>\r\n")
            if (!contentType.isNullOrBlank()) append("Content-Type: $contentType\r\n")
            append("Content-Length: ${bodyBytes.size}\r\n\r\n")
            if (body.isNotEmpty()) append(body)
        }
    }

    private fun buildSdp(localIp: String, rtpPort: Int, sendOnly: Boolean): String {
        val dir = if (sendOnly) "a=sendonly" else "a=sendrecv"
        return buildString {
            append("v=0\r\n")
            append("o=nihad ${System.currentTimeMillis()} 1 IN IP4 $localIp\r\n")
            append("s=NihadCaller\r\n")
            append("c=IN IP4 $localIp\r\n")
            append("t=0 0\r\n")
            append("m=audio $rtpPort RTP/AVP 0 8 101\r\n")
            append("a=rtpmap:0 PCMU/8000\r\n")
            append("a=rtpmap:8 PCMA/8000\r\n")
            append("a=rtpmap:101 telephone-event/8000\r\n")
            append("$dir\r\n")
        }
    }

    private fun buildDigestAuth(
        headerName: String,
        challenge: String,
        username: String,
        password: String,
        method: String,
        uri: String
    ): String {
        val realm = extractQuotedParam(challenge, "realm")
        val nonce = extractQuotedParam(challenge, "nonce")
        val qop = extractQuotedParam(challenge, "qop")
        val opaque = extractQuotedParam(challenge, "opaque")

        val ha1 = md5("$username:$realm:$password")
        val ha2 = md5("$method:$uri")
        val cnonce = UUID.randomUUID().toString().replace("-", "").take(12)
        val nc = "00000001"
        val hasQopAuth = qop.split(',').any { it.trim().equals("auth", ignoreCase = true) }
        val response = if (hasQopAuth) {
            md5("$ha1:$nonce:$nc:$cnonce:auth:$ha2")
        } else {
            md5("$ha1:$nonce:$ha2")
        }

        return buildString {
            append("$headerName: Digest username=\"$username\", realm=\"$realm\", nonce=\"$nonce\", uri=\"$uri\", response=\"$response\", algorithm=MD5")
            if (hasQopAuth) append(", qop=auth, nc=$nc, cnonce=\"$cnonce\"")
            if (opaque.isNotEmpty()) append(", opaque=\"$opaque\"")
        }
    }

    private fun resolvePreferIpv4(host: String): InetAddress {
        val all = InetAddress.getAllByName(host)
        return all.firstOrNull { it is java.net.Inet4Address } ?: all.first()
    }

    private fun sanitizeHost(raw: String): String {
        return raw.trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("sip:")
            .substringBefore("/")
            .substringBefore(":")
            .trim()
    }

    private fun extractPortIfEmbedded(raw: String): Int? {
        val cleaned = raw.trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("sip:")
            .substringBefore("/")
        return if (cleaned.contains(":")) {
            cleaned.substringAfter(":").toIntOrNull()?.takeIf { it in 1..65535 }
        } else null
    }

    private fun isIpAddress(host: String): Boolean {
        return host.matches(Regex("""\d{1,3}(\.\d{1,3}){3}""")) || host.contains(":")
    }

    private fun parseSdpRemoteEndpoint(sdp: String): Pair<String?, Int> {
        val (ip, port, _) = parseSdpMedia(sdp)
        return ip to port
    }

    private fun parseSdpMedia(sdp: String): Triple<String?, Int, Int> {
        var ip: String? = null
        var port = 0
        var payloadType = 0
        sdp.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.startsWith("c=IN IP4 ")) {
                ip = line.removePrefix("c=IN IP4 ").trim()
            } else if (line.startsWith("m=audio ")) {
                val parts = line.removePrefix("m=audio ").split(Regex("\\s+"))
                port = parts.getOrNull(0)?.toIntOrNull() ?: 0
                val codecs = parts.drop(2).mapNotNull { it.toIntOrNull() }
                payloadType = when {
                    codecs.contains(0) -> 0
                    codecs.contains(8) -> 8
                    else -> codecs.firstOrNull() ?: 0
                }
            }
        }
        return Triple(ip, port, payloadType)
    }

    private fun resolveLocalIp(remoteAddr: InetAddress): String {
        val viaSocket = runCatching {
            DatagramSocket().use { s ->
                s.connect(remoteAddr, 5060)
                val addr = s.localAddress
                if (addr is java.net.Inet4Address && !addr.isLoopbackAddress) {
                    addr.hostAddress
                } else null
            }
        }.getOrNull()
        if (!viaSocket.isNullOrBlank()) return viaSocket

        val viaInterfaces = runCatching {
            java.net.NetworkInterface.getNetworkInterfaces()?.toList()
                ?.asSequence()
                ?.filter { it.isUp && !it.isLoopback }
                ?.flatMap { it.inetAddresses.toList().asSequence() }
                ?.filterIsInstance<java.net.Inet4Address>()
                ?.firstOrNull { !it.isLoopbackAddress }
                ?.hostAddress
        }.getOrNull()
        return viaInterfaces ?: "127.0.0.1"
    }

    private fun extractHeader(raw: String, name: String): String? {
        return raw.lineSequence()
            .firstOrNull { it.startsWith("$name:", ignoreCase = true) }
            ?.substringAfter(":")?.trim()
    }

    private fun extractHeaders(raw: String, name: String): List<String> {
        return raw.lineSequence()
            .filter { it.startsWith("$name:", ignoreCase = true) }
            .map { it.substringAfter(":").trim() }
            .filter { it.isNotEmpty() }
            .toList()
    }

    private fun extractUri(headerVal: String): String {
        val start = headerVal.indexOf('<')
        val end = headerVal.indexOf('>')
        return if (start in 0 until end) headerVal.substring(start + 1, end) else headerVal.substringBefore(";").trim()
    }

    private fun extractParam(headerVal: String, key: String): String {
        val regex = Regex("$key=([^;\\s]+)", RegexOption.IGNORE_CASE)
        return regex.find(headerVal)?.groupValues?.getOrNull(1)?.trim('"') ?: ""
    }

    private fun extractQuotedParam(headerVal: String, key: String): String {
        val regex = Regex("""$key="([^"]*)"""", RegexOption.IGNORE_CASE)
        return regex.find(headerVal)?.groupValues?.getOrNull(1)
            ?: extractParam(headerVal, key)
    }

    private fun md5(input: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun linearToUlaw(pcm: Short): Byte {
        var sample = pcm.toInt()
        val sign = if (sample < 0) {
            sample = -sample
            0x80
        } else 0
        if (sample > 32635) sample = 32635
        sample += 0x84
        var exponent = 7
        var expMask = 0x4000
        while (exponent > 0 && (sample and expMask) == 0) {
            exponent--
            expMask = expMask shr 1
        }
        val mantissa = (sample shr (exponent + 3)) and 0x0F
        return (sign or (exponent shl 4) or mantissa).inv().toByte()
    }

    private fun ulawToLinear(ulawByte: Byte): Short {
        val u = ulawByte.toInt().inv() and 0xFF
        val sign = u and 0x80
        val exponent = (u shr 4) and 0x07
        val mantissa = u and 0x0F
        var sample = ((mantissa shl 3) + 0x84) shl exponent
        sample -= 0x84
        return (if (sign != 0) -sample else sample).toShort()
    }

    private fun linearToAlaw(pcm: Short): Byte {
        var sample = pcm.toInt()
        val sign = if (sample >= 0) 0x80 else {
            sample = -sample - 1
            0x00
        }
        if (sample > 32635) sample = 32635
        val exp: Int
        val mant: Int
        if (sample >= 256) {
            var temp = sample shr 8
            var e = 0
            while (temp > 0 && e < 7) {
                temp = temp shr 1
                e++
            }
            exp = e
            mant = (sample shr (exp + 3)) and 0x0F
        } else {
            exp = 0
            mant = sample shr 4
        }
        return ((sign or (exp shl 4) or mant) xor 0x55).toByte()
    }

    private fun alawToLinear(alawByte: Byte): Short {
        var a = alawByte.toInt() xor 0x55
        val sign = a and 0x80
        a = a and 0x7F
        val exp = (a shr 4) and 0x07
        val mant = a and 0x0F
        var sample = (mant shl 4) + 8
        if (exp > 0) {
            sample += 0x100
            sample = sample shl (exp - 1)
        }
        return (if (sign != 0) sample else -sample).toShort()
    }

    companion object {
        private const val TAG = "SipProtocolEngine"
    }
}
