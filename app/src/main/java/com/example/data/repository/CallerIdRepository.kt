package com.example.data.repository

import com.example.data.local.dao.BlockedNumberDao
import com.example.data.local.dao.CallerIdDao
import com.example.data.local.entity.BlockedNumberEntity
import com.example.data.local.entity.CallerIdEntity
import com.example.domain.model.CallerIdCategory
import com.example.domain.model.CallerIdProfile
import com.example.domain.model.ContactItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CallerIdRepository @Inject constructor(
    private val callerIdDao: CallerIdDao,
    private val blockedNumberDao: BlockedNumberDao
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val directoryFlow: Flow<List<CallerIdProfile>> = callerIdDao.observeAllCallerIds().map { list ->
        list.map { it.toDomain() }
    }

    init {
        scope.launch {
            seedBuiltInDirectoryIfEmpty()
        }
    }

    suspend fun lookupNumber(
        rawNumber: String,
        contacts: List<ContactItem> = emptyList(),
        fallbackContactName: String? = null
    ): CallerIdProfile? {
        val clean = rawNumber.trim()
        if (clean.isEmpty()) return null
        val norm = normalizeNumber(clean)
        if (norm.length < 3 && !clean.contains("@")) return null

        val operatorLabel = detectOperatorAndRegion(clean, norm)

        // 1. Check user's device contacts first
        val matchedContact = contacts.firstOrNull { c ->
            c.phoneNumbers.any { normalizeNumber(it) == norm || normalizeNumber(it).endsWith(norm.takeLast(10)) }
        }
        val contactName = matchedContact?.name ?: fallbackContactName?.takeIf { it.isNotBlank() }

        // 2. Check Caller ID Directory DB
        val dbEntry = callerIdDao.findByNumber(norm)
            ?: if (norm.length >= 10) callerIdDao.findByNumber(norm.takeLast(11)) else null

        if (dbEntry != null) {
            return dbEntry.toDomain().copy(
                name = contactName ?: dbEntry.name,
                operatorOrRegion = dbEntry.operatorOrRegion.ifBlank { operatorLabel },
                isFromContacts = contactName != null
            )
        }

        // 3. Check if blocked as spam
        val isBlocked = blockedNumberDao.isBlockedAny(MessagingRepository.addressVariants(clean))
        if (isBlocked) {
            return CallerIdProfile(
                normalizedNumber = norm,
                displayNumber = clean,
                name = contactName ?: "Blocked Spam Caller",
                category = CallerIdCategory.SPAM,
                operatorOrRegion = operatorLabel,
                spamScore = 95,
                spamReportsCount = 12,
                isSpam = true,
                isVerified = false,
                isFromContacts = contactName != null
            )
        }

        // 4. Heuristic spam / service detection for unknown numbers
        val heuristic = evaluateSmartHeuristics(clean, norm, operatorLabel, contactName)
        return heuristic
    }

    suspend fun tagOrReportCaller(
        rawNumber: String,
        name: String,
        category: CallerIdCategory,
        isSpam: Boolean,
        alsoBlock: Boolean = false
    ): CallerIdProfile {
        val clean = rawNumber.trim()
        val norm = normalizeNumber(clean)
        val existing = callerIdDao.findByNumber(norm)
        val operatorLabel = detectOperatorAndRegion(clean, norm)
        val newReports = if (isSpam) (existing?.spamReportsCount ?: 0) + 1 else 0
        val newScore = when {
            category == CallerIdCategory.SCAM_FRAUD -> 96
            isSpam -> ((existing?.spamScore ?: 65) + 15).coerceAtMost(99)
            else -> 0
        }

        val entity = CallerIdEntity(
            normalizedNumber = norm,
            displayNumber = clean,
            name = name.trim().ifEmpty { if (isSpam) "Reported ${category.label}" else "Verified Caller" },
            category = category.name,
            operatorOrRegion = operatorLabel,
            spamScore = newScore,
            spamReportsCount = newReports.coerceAtLeast(if (isSpam) 1 else 0),
            isSpam = isSpam || category == CallerIdCategory.SPAM || category == CallerIdCategory.SCAM_FRAUD || category == CallerIdCategory.TELEMARKETING,
            isVerified = !isSpam && (category == CallerIdCategory.VERIFIED || category == CallerIdCategory.BUSINESS || category == CallerIdCategory.BANK_FINANCE || category == CallerIdCategory.DELIVERY),
            updatedAtMillis = System.currentTimeMillis()
        )
        callerIdDao.upsertCallerId(entity)

        if (alsoBlock) {
            blockedNumberDao.blockNumber(
                BlockedNumberEntity(
                    number = norm,
                    reason = "${category.label}: ${entity.name}",
                    isSpamReported = true
                )
            )
        }
        return entity.toDomain()
    }

    suspend fun removeCallerTag(rawNumber: String) {
        callerIdDao.deleteCallerId(normalizeNumber(rawNumber))
    }

    private fun evaluateSmartHeuristics(
        raw: String,
        norm: String,
        operatorLabel: String,
        contactName: String?
    ): CallerIdProfile {
        if (contactName != null) {
            return CallerIdProfile(
                normalizedNumber = norm,
                displayNumber = raw,
                name = contactName,
                category = CallerIdCategory.VERIFIED,
                operatorOrRegion = operatorLabel,
                spamScore = 0,
                spamReportsCount = 0,
                isSpam = false,
                isVerified = true,
                isFromContacts = true
            )
        }

        // Common telemarketing / promotional / robocall prefix patterns
        val isPromoShortcode = norm.startsWith("096") && (norm.endsWith("000") || norm.endsWith("999") || norm.endsWith("888"))
        if (isPromoShortcode) {
            return CallerIdProfile(
                normalizedNumber = norm,
                displayNumber = raw,
                name = "IP Telemarketing / Call Center",
                category = CallerIdCategory.TELEMARKETING,
                operatorOrRegion = operatorLabel,
                spamScore = 74,
                spamReportsCount = 38,
                isSpam = true,
                isVerified = false
            )
        }

        return CallerIdProfile(
            normalizedNumber = norm,
            displayNumber = raw,
            name = operatorLabel.ifBlank { "Unknown Caller" },
            category = CallerIdCategory.PERSONAL,
            operatorOrRegion = operatorLabel,
            spamScore = 0,
            spamReportsCount = 0,
            isSpam = false,
            isVerified = false,
            isFromContacts = false
        )
    }

    fun detectOperatorAndRegion(raw: String, norm: String = normalizeNumber(raw)): String {
        if (raw.contains("@")) {
            val domain = raw.substringAfter("@")
            return if (domain.contains("amarip", ignoreCase = true)) "AmarIP VoIP Network" else "SIP VoIP · $domain"
        }

        val bdLocal = when {
            norm.startsWith("880") && norm.length >= 13 -> "0" + norm.removePrefix("880")
            norm.startsWith("01") || norm.startsWith("096") -> norm
            else -> ""
        }

        if (bdLocal.isNotEmpty()) {
            return when {
                bdLocal.startsWith("017") || bdLocal.startsWith("013") -> "Grameenphone · Bangladesh"
                bdLocal.startsWith("018") -> "Robi Axiata · Bangladesh"
                bdLocal.startsWith("019") || bdLocal.startsWith("014") -> "Banglalink · Bangladesh"
                bdLocal.startsWith("016") -> "Airtel · Bangladesh"
                bdLocal.startsWith("015") -> "Teletalk · Bangladesh"
                bdLocal.startsWith("096") -> "BD IP Phone / AmarIP Gateway"
                else -> "Bangladesh"
            }
        }

        return when {
            norm.startsWith("1") && norm.length == 11 -> "USA / Canada"
            norm.startsWith("44") -> "United Kingdom"
            norm.startsWith("91") -> "India"
            norm.startsWith("971") -> "UAE"
            norm.startsWith("966") -> "Saudi Arabia"
            norm.startsWith("60") -> "Malaysia"
            norm.startsWith("65") -> "Singapore"
            else -> "Mobile / VoIP Line"
        }
    }

    private suspend fun seedBuiltInDirectoryIfEmpty() {
        val existing = callerIdDao.getAllCallerIdsOnce()
        if (existing.isNotEmpty()) return
        val seeds = listOf(
            CallerIdEntity("999", "999", "National Emergency Service BD", CallerIdCategory.VERIFIED.name, "Bangladesh Gov", 0, 0, isSpam = false, isVerified = true),
            CallerIdEntity("333", "333", "National Info & Gov Helpline", CallerIdCategory.VERIFIED.name, "Bangladesh Gov", 0, 0, isSpam = false, isVerified = true),
            CallerIdEntity("16247", "16247", "bKash Customer Care", CallerIdCategory.BANK_FINANCE.name, "Verified MFS Helpline", 0, 0, isSpam = false, isVerified = true),
            CallerIdEntity("16167", "16167", "Nagad Helpline", CallerIdCategory.BANK_FINANCE.name, "Verified MFS Helpline", 0, 0, isSpam = false, isVerified = true),
            CallerIdEntity("16216", "16216", "Dutch-Bangla Bank / Rocket", CallerIdCategory.BANK_FINANCE.name, "Verified Bank Helpline", 0, 0, isSpam = false, isVerified = true),
            CallerIdEntity("121", "121", "Mobile Operator Customer Care", CallerIdCategory.VERIFIED.name, "Carrier Helpline", 0, 0, isSpam = false, isVerified = true),
            CallerIdEntity("158", "158", "BTRC Customer Complaint", CallerIdCategory.VERIFIED.name, "BTRC Bangladesh", 0, 0, isSpam = false, isVerified = true),
            CallerIdEntity("09612345678", "09612345678", "AmarIP Official Support", CallerIdCategory.VERIFIED.name, "AmarIP VoIP · Bangladesh", 0, 0, isSpam = false, isVerified = true),
            CallerIdEntity("09610999888", "09610999888", "Loan & Promo Telemarketer", CallerIdCategory.TELEMARKETING.name, "BD IP Call Center", 82, 145, isSpam = true, isVerified = false),
            CallerIdEntity("01700000999", "01700000999", "Fake Prize / OTP Scam Alert", CallerIdCategory.SCAM_FRAUD.name, "Grameenphone · Bangladesh", 97, 312, isSpam = true, isVerified = false),
            CallerIdEntity("09638000111", "09638000111", "Steadfast / Pathao Courier Rider", CallerIdCategory.DELIVERY.name, "BD IP Phone · Delivery", 0, 0, isSpam = false, isVerified = true)
        )
        callerIdDao.insertSeedCallerIds(seeds)
    }

    private fun CallerIdEntity.toDomain(): CallerIdProfile {
        val cat = runCatching { CallerIdCategory.valueOf(category) }.getOrDefault(CallerIdCategory.PERSONAL)
        return CallerIdProfile(
            normalizedNumber = normalizedNumber,
            displayNumber = displayNumber,
            name = name,
            category = cat,
            operatorOrRegion = operatorOrRegion,
            spamScore = spamScore,
            spamReportsCount = spamReportsCount,
            isSpam = isSpam,
            isVerified = isVerified,
            isFromContacts = false,
            updatedAtMillis = updatedAtMillis
        )
    }

    companion object {
        fun normalizeNumber(raw: String): String {
            if (raw.contains("@")) return raw.trim().lowercase()
            val digits = raw.replace(Regex("[^0-9]"), "")
            return when {
                digits.startsWith("8801") && digits.length == 13 -> "0" + digits.removePrefix("880")
                digits.startsWith("88096") && digits.length >= 13 -> "0" + digits.removePrefix("880")
                else -> digits
            }
        }
    }
}
