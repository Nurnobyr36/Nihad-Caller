package com.example.presentation.sip

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.domain.model.SipAccount
import com.example.domain.model.SipTransport
import com.example.ui.theme.EmeraldRegistered
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.TealPulse

const val AMARIP_PORTAL_URL = "https://amarip.net/"
const val AMARIP_DEFAULT_HOST = "amarip.net"

@Composable
fun AmarIpSipLoginDialog(
    existingAccount: SipAccount? = null,
    initialPassword: String = "",
    onDismiss: () -> Unit,
    onOpenWebPortal: () -> Unit,
    onLoginAndConnect: (
        displayName: String,
        username: String,
        password: String,
        domain: String,
        port: Int,
        transport: SipTransport,
        balanceUrl: String,
        setAsDefaultRoute: Boolean
    ) -> Unit
) {
    var displayName by remember { mutableStateOf(existingAccount?.displayName ?: "AmarIP") }
    var username by remember { mutableStateOf(existingAccount?.username ?: "") }
    var password by remember { mutableStateOf(initialPassword) }
    var passwordVisible by remember { mutableStateOf(false) }
    var domain by remember { mutableStateOf(existingAccount?.domain ?: AMARIP_DEFAULT_HOST) }
    var port by remember { mutableStateOf((existingAccount?.port ?: 5060).toString()) }
    var transport by remember { mutableStateOf(existingAccount?.transport ?: SipTransport.UDP) }
    var balanceUrl by remember { mutableStateOf(existingAccount?.balanceApiUrl ?: "") }
    var showAdvanced by remember { mutableStateOf(false) }
    var setAsDefault by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(TealPulse, EmeraldRegistered)))
                ) {
                    Icon(
                        Icons.Default.PhoneInTalk,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("AmarIP SIP Login", style = MaterialTheme.typography.titleLarge)
                    Text(
                        AMARIP_PORTAL_URL,
                        fontFamily = JetBrainsMonoFamily,
                        style = MaterialTheme.typography.labelMedium,
                        color = TealPulse
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = TealPulse.copy(alpha = 0.1f),
                    border = BorderStroke(1.dp, TealPulse.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                "Web Portal login & SIP Account can have separate IDs. Check your SIP Server IP, Username & Password in the portal:",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = onOpenWebPortal,
                                modifier = Modifier.testTag("amarip_open_portal_btn")
                            ) {
                                Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Portal")
                            }
                        }
                    }
                }

                if (existingAccount != null && existingAccount.statusDetail.isNotBlank()) {
                    val isFailed = existingAccount.registrationStatus == com.example.domain.model.SipRegistrationStatus.FAILED
                    val isReg = existingAccount.registrationStatus == com.example.domain.model.SipRegistrationStatus.REGISTERED
                    val statusTint = when {
                        isReg -> EmeraldRegistered
                        isFailed -> MaterialTheme.colorScheme.error
                        else -> TealPulse
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = statusTint.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, statusTint.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "${existingAccount.registrationStatus.name}: ${existingAccount.statusDetail}",
                            color = statusTint,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = username,
                    onValueChange = {
                        username = it
                        errorMsg = null
                    },
                    label = { Text("SIP Username / User ID") },
                    leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("amarip_username_input")
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        errorMsg = null
                    },
                    label = { Text("SIP Password") },
                    leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = "Toggle password"
                            )
                        }
                    },
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("amarip_password_input")
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = domain,
                        onValueChange = {
                            domain = it
                            errorMsg = null
                        },
                        label = { Text("SIP Server / IP") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1.7f)
                    )
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it },
                        label = { Text("Port") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = domain.equals("amarip.net", ignoreCase = true),
                        onClick = { domain = "amarip.net" },
                        label = { Text("amarip.net") }
                    )
                    FilterChip(
                        selected = domain.equals("sip.amarip.net", ignoreCase = true),
                        onClick = { domain = "sip.amarip.net" },
                        label = { Text("sip.amarip.net") }
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SipTransport.entries.forEach { t ->
                        FilterChip(
                            selected = transport == t,
                            onClick = {
                                transport = t
                                if (t == SipTransport.TLS && port == "5060") port = "5061"
                                else if (t != SipTransport.TLS && port == "5061") port = "5060"
                            },
                            label = { Text(t.name) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Use AmarIP for Dialer calls", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = setAsDefault, onCheckedChange = { setAsDefault = it })
                }

                TextButton(
                    onClick = { showAdvanced = !showAdvanced },
                    modifier = Modifier.align(Alignment.Start)
                ) {
                    Text(if (showAdvanced) "Hide Label & Balance URL" else "Account Label & Balance API URL")
                }

                if (showAdvanced) {
                    OutlinedTextField(
                        value = displayName,
                        onValueChange = { displayName = it },
                        label = { Text("Account Label") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = balanceUrl,
                        onValueChange = { balanceUrl = it },
                        label = { Text("Balance JSON API URL (optional)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                errorMsg?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val user = username.trim()
                    val cleanHost = domain.trim()
                        .removePrefix("https://")
                        .removePrefix("http://")
                        .removePrefix("sip:")
                        .substringBefore("/")
                        .substringBefore(":")
                        .ifEmpty { AMARIP_DEFAULT_HOST }
                    if (user.isEmpty() || password.isEmpty()) {
                        errorMsg = "Enter both SIP Username and Password"
                    } else {
                        onLoginAndConnect(
                            displayName.trim().ifEmpty { "AmarIP" },
                            user,
                            password,
                            cleanHost,
                            port.toIntOrNull() ?: 5060,
                            transport,
                            balanceUrl.trim(),
                            setAsDefault
                        )
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = TealPulse),
                modifier = Modifier.testTag("amarip_connect_btn")
            ) {
                Text("Login & Connect SIP", color = Color.Black, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun AmarIpWebPortalDialog(
    onDismiss: () -> Unit,
    onProceedToSipSetup: () -> Unit
) {
    var pageLoading by remember { mutableStateOf(true) }
    var currentTitle by remember { mutableStateOf("amarip.net Portal") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.88f),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Language, contentDescription = null, tint = TealPulse)
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(currentTitle, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                            Text(
                                AMARIP_PORTAL_URL,
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = TealPulse
                            )
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("amarip_portal_close_btn")) {
                        Icon(Icons.Default.Close, contentDescription = "Close portal")
                    }
                }

                if (pageLoading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = TealPulse)
                }

                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            val cm = CookieManager.getInstance()
                            cm.setAcceptCookie(true)
                            cm.setAcceptThirdPartyCookies(this, true)
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val url = request?.url ?: return true
                                    return !isAllowedAmarIpUri(url)
                                }

                                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                    pageLoading = true
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    pageLoading = false
                                    view?.title?.takeIf { it.isNotBlank() }?.let { currentTitle = it }
                                }
                            }
                            loadUrl(AMARIP_PORTAL_URL)
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )

                Text(
                    text = "Tip: Find your SIP Server IP, Username & Password inside the portal, then tap Connect SIP below.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Close")
                    }
                    Button(
                        onClick = onProceedToSipSetup,
                        colors = ButtonDefaults.buttonColors(containerColor = TealPulse),
                        modifier = Modifier
                            .weight(1.4f)
                            .testTag("amarip_portal_to_sip_btn")
                    ) {
                        Text("Connect SIP in App", color = Color.Black, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

private fun isAllowedAmarIpUri(uri: Uri): Boolean {
    if (uri.scheme != "https") return false
    val host = uri.host?.lowercase() ?: return false
    return host == "amarip.net" || host.endsWith(".amarip.net")
}
