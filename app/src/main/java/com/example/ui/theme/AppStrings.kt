package com.example.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import com.example.domain.model.AppLanguage

val LocalAppLanguage = compositionLocalOf { AppLanguage.EN }

data class AppStrings(
    val navDialer: String,
    val navContacts: String,
    val navMessages: String,
    val navVault: String,
    val navSettings: String,
    val searchMessagesHint: String,
    val noMessagesYet: String,
    val noMessagesSub: String,
    val cleanOldOtps: String,
    val tapToOpenCall: String
)

private val EnglishStrings = AppStrings(
    navDialer = "Dialer",
    navContacts = "Contacts",
    navMessages = "Messages",
    navVault = "Vault",
    navSettings = "SIP & Set",
    searchMessagesHint = "Search SMS & SIP messages...",
    noMessagesYet = "No messages yet",
    noMessagesSub = "Send SMS via SIM 1/SIM 2 or SIP instant messages",
    cleanOldOtps = "Clean Old OTPs",
    tapToOpenCall = "Tap to open"
)

private val BengaliStrings = AppStrings(
    navDialer = "ডায়ালার",
    navContacts = "কনট্যাক্টস",
    navMessages = "মেসেজ",
    navVault = "ভল্ট",
    navSettings = "সেটিংস",
    searchMessagesHint = "SMS ও SIP মেসেজ খুঁজুন...",
    noMessagesYet = "কোনো মেসেজ নেই",
    noMessagesSub = "SIM 1/SIM 2 অথবা SIP দিয়ে মেসেজ পাঠান",
    cleanOldOtps = "পুরোনো OTP মুছুন",
    tapToOpenCall = "খুলতে ট্যাপ করুন"
)

@Composable
fun appStrings(): AppStrings = when (LocalAppLanguage.current) {
    AppLanguage.BN -> BengaliStrings
    AppLanguage.EN -> EnglishStrings
}
