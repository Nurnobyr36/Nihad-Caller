package com.example.service.sip

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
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
import java.io.BufferedReader
import java.io.InputStreamReader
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
import javax.net.ssl.SSLSocketFactory
import kotlin.math.min

interface SipProtocolCallbacks {
    fun onRegistrationChanged(accountId: Long, status: SipRegistrationStatus, detail: String)
    fun onIncomingCall(accountId: Long, callId: String, remoteUri: String, remoteSdpIp: String?, remoteRtpPort: Int)
    fun onOutgoingCallRinging(callId: String)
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
        var branch: String = "z9hG4bK-${UUID.randomUUID().toString().take(8)}",
        var rtpSocket: DatagramSocket? = null,
        var localRtpPort: Int = 0,
        var remoteIp: String = "",
        var remotePort: Int = 0,
        var audioJob: Job? = null,
        val isMuted: AtomicBoolean = AtomicBoolean(false),
        val isOnHold: AtomicBoolean = AtomicBoolean(false),
        val isConnected: AtomicBoolean = AtomicBoolean(false),
        var lastInvitePacket: String = ""
    )

    private inner class SipAccountSession(
        var account: SipAccount,
        var password: String
    ) {
        var udpSocket: DatagramSocket? = null
        var tcpSocket: Socket? = null
        var tcpOut: OutputStream? = null
        var listenerJob: Job? = null
        var keepAliveJob: Job? = null
        var localIp: String = "0.0.0.0"
        var localPort: Int = 5060
        var registerCallId: String = UUID.randomUUID().toString()
        var registerTag: String = UUID.randomUUID().toString().take(8)
        var lastAuthHeader: String? = null
    }

    fun startAccount(account: SipAccount, password: String) {
        stopAccount(account.id)
        if (!account.enabled) {
            callbacks.onRegistrationChanged(account.id, SipRegistrationStatus.DISABLED, "Disabled")
            return
        }
        callbacks.onRegistrationChanged(account.id, SipRegistrationStatus.CONNECTING, "Connecting to ${account.domain}...")

        val session = SipAccountSession(account, password)
        sessions[account.id] = session

        session.listenerJob = scope.launch {
            try {
                val remoteAddr = InetAddress.getByName(account.domain)
                when (account.transport) {
                    SipTransport.UDP -> {
                        val sock = DatagramSocket()
                        sock.soTimeout = 0
                        session.udpSocket = sock
                        session.localPort = sock.localPort
                        session.localIp = resolveLocalIp(remoteAddr)
                        sendRegister(session, authHeader = null)
                        startKeepAlive(session)
                        listenUdp(session)
                    }
                    SipTransport.TCP -> {
                        val sock = Socket()
                        sock.connect(InetSocketAddress(remoteAddr, account.port), 6000)
                        session.tcpSocket = sock
                        session.tcpOut = sock.getOutputStream()
                        session.localPort = sock.localPort
                        session.localIp = sock.localAddress.hostAddress ?: "0.0.0.0"
                        sendRegister(session, authHeader = null)
                        startKeepAlive(session)
                        listenStream(session, sock)
                    }
                    SipTransport.TLS -> {
                        val factory = SSLSocketFactory.getDefault()
                        val sock = factory.createSocket(remoteAddr, account.port)
                        session.tcpSocket = sock
                        session.tcpOut = sock.getOutputStream()
                        session.localPort = sock.localPort
                        session.localIp = sock.localAddress.hostAddress ?: "0.0.0.0"
                        sendRegister(session, authHeader = null)
                        startKeepAlive(session)
                        listenStream(session, sock)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "SIP transport error for ${account.domain}: ${e.message}")
                callbacks.onRegistrationChanged(
                    account.id,
                    SipRegistrationStatus.FAILED,
                    e.localizedMessage ?: "Connection failed"
                )
            }
        }
    }

    fun stopAccount(accountId: Long) {
        val existing = sessions.remove(accountId) ?: return
        existing.keepAliveJob?.cancel()
        existing.listenerJob?.cancel()
        runCatching { existing.udpSocket?.close() }
        runCatching { existing.tcpSocket?.close() }
    }

    fun stopAll() {
        sessions.keys.toList().forEach { stopAccount(it) }
        activeCalls.keys.toList().forEach { hangupCall(it) }
    }

    fun placeCall(accountId: Long, destinationNumber: String): String? {
        val session = sessions[accountId] ?: return null
        val cleanDest = destinationNumber.trim().replace(" ", "")
        val remoteUri = if (cleanDest.startsWith("sip:")) cleanDest else "sip:$cleanDest@${session.account.domain}"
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
                val rtpSock = DatagramSocket()
                dialog.rtpSocket = rtpSock
                dialog.localRtpPort = rtpSock.localPort
                val sdp = buildSdp(session.localIp, dialog.localRtpPort, sendOnly = false)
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
                    authHeader = session.lastAuthHeader,
                    contentType = "application/sdp",
                    body = sdp
                )
                dialog.lastInvitePacket = invite
                sendRaw(session, invite)
            }.onFailure { err ->
                activeCalls.remove(callId)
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
            val sdp = buildSdp(session.localIp, dialog.localRtpPort, sendOnly = false)
            val ok = buildResponse(
                code = 200,
                reason = "OK",
                session = session,
                callId = callId,
                fromUri = dialog.remoteUri,
                fromTag = dialog.remoteTag,
                toUri = session.account.sipUri,
                toTag = dialog.localTag,
                cseqHeader = "1 INVITE",
                viaBranch = dialog.branch,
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
        dialog.audioJob?.cancel()
        runCatching { dialog.rtpSocket?.close() }
        val session = sessions[dialog.accountId] ?: return
        scope.launch {
            val method = if (dialog.isConnected.get()) "BYE" else "CANCEL"
            val pkt = buildRequest(
                method = method,
                requestUri = dialog.remoteUri,
                session = session,
                callId = dialog.callId,
                fromTag = dialog.localTag,
                toUri = dialog.remoteUri,
                toTag = dialog.remoteTag.ifEmpty { null },
                cseq = cseqCounter.getAndIncrement(),
                branch = "z9hG4bK-${UUID.randomUUID().toString().take(8)}",
                authHeader = null
            )
            sendRaw(session, pkt)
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
        val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
        val sb = StringBuilder()
        while (scope.isActive && !sock.isClosed) {
            val line = reader.readLine() ?: break
            sb.append(line).append("\r\n")
            if (line.isEmpty()) {
                val headers = sb.toString()
                val contentLength = extractHeader(headers, "Content-Length")?.toIntOrNull() ?: 0
                val body = if (contentLength > 0) {
                    val chars = CharArray(contentLength)
                    var read = 0
                    while (read < contentLength) {
                        val n = reader.read(chars, read, contentLength - read)
                        if (n <= 0) break
                        read += n
                    }
                    String(chars, 0, read)
                } else ""
                handleSipPacket(session, headers + body)
                sb.clear()
            }
        }
    }

    private fun handleSipPacket(session: SipAccountSession, raw: String) {
        val firstLine = raw.lineSequence().firstOrNull()?.trim() ?: return
        val callId = extractHeader(raw, "Call-ID") ?: ""
        val cseq = extractHeader(raw, "CSeq") ?: ""
        val body = raw.substringAfter("\r\n\r\n", "")

        if (firstLine.startsWith("SIP/2.0")) {
            val statusCode = firstLine.split(" ").getOrNull(1)?.toIntOrNull() ?: return
            when {
                cseq.contains("REGISTER") -> handleRegisterResponse(session, statusCode, firstLine, raw)
                cseq.contains("INVITE") -> handleInviteResponse(session, callId, statusCode, firstLine, raw, body)
                cseq.contains("MESSAGE") && statusCode == 200 && body.isNotBlank() -> {
                    callbacks.onBalanceMessageDetected(session.account.id, body)
                }
            }
        } else {
            val method = firstLine.substringBefore(" ")
            when (method) {
                "INVITE" -> {
                    val fromUri = extractUri(extractHeader(raw, "From") ?: "")
                    val fromTag = extractParam(extractHeader(raw, "From") ?: "", "tag")
                    val viaBranch = extractParam(extractHeader(raw, "Via") ?: "", "branch")
                    val (sdpIp, sdpPort) = parseSdpRemoteEndpoint(body)
                    val rtpSock = DatagramSocket()
                    val dialog = SipCallDialog(
                        callId = callId,
                        accountId = session.account.id,
                        remoteUri = fromUri,
                        localTag = UUID.randomUUID().toString().take(8),
                        remoteTag = fromTag,
                        branch = viaBranch.ifEmpty { "z9hG4bK-${UUID.randomUUID().toString().take(8)}" },
                        rtpSocket = rtpSock,
                        localRtpPort = rtpSock.localPort,
                        remoteIp = sdpIp ?: "",
                        remotePort = sdpPort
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
                            viaBranch = dialog.branch
                        )
                        sendRaw(session, ringing)
                    }
                    callbacks.onIncomingCall(session.account.id, callId, fromUri, sdpIp, sdpPort)
                }
                "BYE", "CANCEL" -> {
                    val dialog = activeCalls.remove(callId)
                    dialog?.audioJob?.cancel()
                    runCatching { dialog?.rtpSocket?.close() }
                    scope.launch {
                        val ok = buildResponse(
                            code = 200,
                            reason = "OK",
                            session = session,
                            callId = callId,
                            fromUri = extractUri(extractHeader(raw, "From") ?: ""),
                            fromTag = extractParam(extractHeader(raw, "From") ?: "", "tag"),
                            toUri = session.account.sipUri,
                            toTag = dialog?.localTag ?: "",
                            cseqHeader = cseq,
                            viaBranch = extractParam(extractHeader(raw, "Via") ?: "", "branch")
                        )
                        sendRaw(session, ok)
                    }
                    callbacks.onCallEnded(callId, "Remote hangup")
                }
                "MESSAGE" -> {
                    val fromUri = extractUri(extractHeader(raw, "From") ?: "")
                    scope.launch {
                        val ok = buildResponse(
                            code = 200,
                            reason = "OK",
                            session = session,
                            callId = callId,
                            fromUri = fromUri,
                            fromTag = extractParam(extractHeader(raw, "From") ?: "", "tag"),
                            toUri = session.account.sipUri,
                            toTag = UUID.randomUUID().toString().take(8),
                            cseqHeader = cseq,
                            viaBranch = extractParam(extractHeader(raw, "Via") ?: "", "branch")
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
                "INFO" -> {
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
        when (statusCode) {
            200 -> {
                callbacks.onRegistrationChanged(
                    session.account.id,
                    SipRegistrationStatus.REGISTERED,
                    "Registered (${session.account.transport.name})"
                )
            }
            401, 407 -> {
                val challenge = extractHeader(raw, "WWW-Authenticate")
                    ?: extractHeader(raw, "Proxy-Authenticate")
                    ?: return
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
                scope.launch { sendRegister(session, auth) }
            }
            else -> {
                if (statusCode >= 400) {
                    callbacks.onRegistrationChanged(
                        session.account.id,
                        SipRegistrationStatus.FAILED,
                        firstLine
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
        when (statusCode) {
            180, 183 -> callbacks.onOutgoingCallRinging(callId)
            200 -> {
                dialog.remoteTag = extractParam(extractHeader(raw, "To") ?: "", "tag")
                val (ip, port) = parseSdpRemoteEndpoint(body)
                if (ip != null && port > 0) {
                    dialog.remoteIp = ip
                    dialog.remotePort = port
                }
                scope.launch {
                    val ack = buildRequest(
                        method = "ACK",
                        requestUri = dialog.remoteUri,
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
                    sendRaw(session, ack)
                }
                if (dialog.isConnected.compareAndSet(false, true)) {
                    startRtpMedia(dialog)
                    callbacks.onCallConnected(callId, dialog.remoteIp, dialog.remotePort)
                }
            }
            401, 407 -> {
                val challenge = extractHeader(raw, "WWW-Authenticate")
                    ?: extractHeader(raw, "Proxy-Authenticate")
                    ?: return
                val headerName = if (statusCode == 407) "Proxy-Authorization" else "Authorization"
                val auth = buildDigestAuth(
                    headerName = headerName,
                    challenge = challenge,
                    username = session.account.username,
                    password = session.password,
                    method = "INVITE",
                    uri = dialog.remoteUri
                )
                session.lastAuthHeader = auth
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
                    sendRaw(session, ack)

                    val newBranch = "z9hG4bK-${UUID.randomUUID().toString().take(8)}"
                    dialog.branch = newBranch
                    val sdp = buildSdp(session.localIp, dialog.localRtpPort, sendOnly = false)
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
                    sendRaw(session, retryInvite)
                }
            }
            else -> {
                if (statusCode >= 400) {
                    activeCalls.remove(callId)
                    runCatching { dialog.rtpSocket?.close() }
                    callbacks.onCallEnded(callId, firstLine)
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

            val remoteAddr = InetAddress.getByName(remoteIp)
            val latestRemotePcm = ShortArray(frameSamples)

            val rxJob = launch {
                val rxBuf = ByteArray(512)
                player.play()
                while (isActive && !rtpSocket.isClosed) {
                    runCatching {
                        val pkt = DatagramPacket(rxBuf, rxBuf.size)
                        rtpSocket.receive(pkt)
                        if (pkt.length > 12 && !dialog.isOnHold.get()) {
                            val payloadLen = pkt.length - 12
                            val pcm = ShortArray(payloadLen)
                            for (i in 0 until payloadLen) {
                                pcm[i] = ulawToLinear(rxBuf[12 + i])
                            }
                            player.write(pcm, 0, pcm.size)
                            val copyLen = min(pcm.size, latestRemotePcm.size)
                            System.arraycopy(pcm, 0, latestRemotePcm, 0, copyLen)
                        }
                    }
                }
            }

            try {
                recorder?.startRecording()
                var seq = 0
                var ts = 0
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
                        val rtpPacket = ByteArray(12 + readCount)
                        rtpPacket[0] = 0x80.toByte()
                        rtpPacket[1] = 0x00 // PCMU payload type 0
                        rtpPacket[2] = ((seq shr 8) and 0xFF).toByte()
                        rtpPacket[3] = (seq and 0xFF).toByte()
                        val bb = ByteBuffer.wrap(rtpPacket)
                        bb.putInt(4, ts)
                        bb.putInt(8, ssrc)
                        for (i in 0 until readCount) {
                            rtpPacket[12 + i] = linearToUlaw(localPcm[i])
                        }
                        runCatching {
                            rtpSocket.send(DatagramPacket(rtpPacket, rtpPacket.size, remoteAddr, remotePort))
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
                runCatching { recorder?.stop(); recorder?.release() }
                runCatching { player.stop(); player.release() }
            }
        }
    }

    private suspend fun sendRegister(session: SipAccountSession, authHeader: String?) {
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
            expires = 300
        )
        sendRaw(session, req)
    }

    private suspend fun sendRaw(session: SipAccountSession, packet: String) {
        val bytes = packet.toByteArray(Charsets.UTF_8)
        when (session.account.transport) {
            SipTransport.UDP -> {
                val sock = session.udpSocket ?: return
                val addr = InetAddress.getByName(session.account.domain)
                sock.send(DatagramPacket(bytes, bytes.size, addr, session.account.port))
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
        val bodyBytes = body.toByteArray(Charsets.UTF_8)
        return buildString {
            append("$method $requestUri SIP/2.0\r\n")
            append("Via: SIP/2.0/$transportStr ${session.localIp}:${session.localPort};branch=$branch;rport\r\n")
            append("Max-Forwards: 70\r\n")
            append("From: \"${session.account.displayName}\" <${session.account.sipUri}>;tag=$fromTag\r\n")
            append("To: <$toUri>${if (toTag != null) ";tag=$toTag" else ""}\r\n")
            append("Call-ID: $callId\r\n")
            append("CSeq: $cseq $method\r\n")
            append("Contact: <sip:${session.account.username}@${session.localIp}:${session.localPort};transport=${transportStr.lowercase()}>\r\n")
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
        contentType: String? = null,
        body: String = ""
    ): String {
        val transportStr = session.account.transport.name
        val bodyBytes = body.toByteArray(Charsets.UTF_8)
        return buildString {
            append("SIP/2.0 $code $reason\r\n")
            append("Via: SIP/2.0/$transportStr ${session.localIp}:${session.localPort};branch=$viaBranch\r\n")
            append("From: <$fromUri>${if (fromTag.isNotEmpty()) ";tag=$fromTag" else ""}\r\n")
            append("To: <$toUri>${if (toTag.isNotEmpty()) ";tag=$toTag" else ""}\r\n")
            append("Call-ID: $callId\r\n")
            append("CSeq: $cseqHeader\r\n")
            append("Contact: <sip:${session.account.username}@${session.localIp}:${session.localPort}>\r\n")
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
        val response = if (qop.contains("auth")) {
            md5("$ha1:$nonce:$nc:$cnonce:auth:$ha2")
        } else {
            md5("$ha1:$nonce:$ha2")
        }

        return buildString {
            append("$headerName: Digest username=\"$username\", realm=\"$realm\", nonce=\"$nonce\", uri=\"$uri\", response=\"$response\", algorithm=MD5")
            if (qop.contains("auth")) append(", qop=auth, nc=$nc, cnonce=\"$cnonce\"")
            if (opaque.isNotEmpty()) append(", opaque=\"$opaque\"")
        }
    }

    private fun parseSdpRemoteEndpoint(sdp: String): Pair<String?, Int> {
        var ip: String? = null
        var port = 0
        sdp.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.startsWith("c=IN IP4 ")) {
                ip = line.removePrefix("c=IN IP4 ").trim()
            } else if (line.startsWith("m=audio ")) {
                port = line.removePrefix("m=audio ").split(" ").firstOrNull()?.toIntOrNull() ?: 0
            }
        }
        return ip to port
    }

    private fun resolveLocalIp(remoteAddr: InetAddress): String {
        return runCatching {
            DatagramSocket().use { s ->
                s.connect(remoteAddr, 5060)
                s.localAddress.hostAddress ?: "127.0.0.1"
            }
        }.getOrDefault("127.0.0.1")
    }

    private fun extractHeader(raw: String, name: String): String? {
        return raw.lineSequence()
            .firstOrNull { it.startsWith("$name:", ignoreCase = true) }
            ?.substringAfter(":")?.trim()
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

    companion object {
        private const val TAG = "SipProtocolEngine"
    }
}
