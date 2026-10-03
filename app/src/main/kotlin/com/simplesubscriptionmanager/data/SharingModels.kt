package com.simplesubscriptionmanager.data

import com.simplesubscriptionmanager.domain.BillingCycle
import com.simplesubscriptionmanager.domain.Currency
import com.simplesubscriptionmanager.domain.Status
import com.simplesubscriptionmanager.domain.hasNameBoundaryWhitespace
import com.simplesubscriptionmanager.domain.validateCategory
import com.simplesubscriptionmanager.domain.validateSubscription
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

const val MAX_SHARED_SUBSCRIPTIONS = 1_000
const val MAX_SHARED_CATEGORIES = 100
const val MAX_SAFE_INTEGER = 9_007_199_254_740_991L

enum class SharingRole { OWNER, MEMBER }
data class SelfMembership(val membershipId: String, val role: SharingRole)
data class WorkspaceStateResponse(val snapshot: SharingWorkspaceSnapshot, val selfMembership: SelfMembership)
enum class SharingLifecycleState { SHARED_OWNER, SHARED_MEMBER, REVOCATION_PENDING }
enum class SharingOperationType {
    START_UPLOAD,
    JOIN,
    CRUD_CATEGORY_CREATE,
    CRUD_CATEGORY_UPDATE,
    CRUD_CATEGORY_DELETE,
    CRUD_SUBSCRIPTION_CREATE,
    CRUD_SUBSCRIPTION_UPDATE,
    CRUD_SUBSCRIPTION_DELETE,
    UPDATE_MEMBER,
    REMOVE_MEMBER,
    LEAVE,
    CLOUD_DELETE,
}
enum class SharingUploadKind { CATEGORY, SUBSCRIPTION }
enum class SharingUploadChunkState { PENDING, SENDING, ACCEPTED }

data class SharingMemberSnapshot(
    val membershipId: String,
    val role: SharingRole,
    val label: String? = null,
)

data class SharingCategorySnapshot(
    val id: String,
    val name: String,
    val color: String,
    val revision: Long = 1,
    val createdAt: Long,
    val updatedAt: Long,
)

data class SharingSubscriptionSnapshot(
    val id: String,
    val serviceName: String,
    val billingCycle: BillingCycle,
    val amount: Long,
    val currency: Currency,
    val categoryId: String? = null,
    val status: Status = Status.ACTIVE,
    val revision: Long = 1,
    val createdAt: Long,
    val updatedAt: Long,
)

data class SharingWorkspaceSnapshot(
    val id: String,
    val revision: Long,
    val role: SharingRole,
    val members: List<SharingMemberSnapshot>,
    val categories: List<SharingCategorySnapshot>,
    val subscriptions: List<SharingSubscriptionSnapshot>,
    val selfMembershipId: String? = null,
)

typealias SharingSnapshot = SharingWorkspaceSnapshot

object SharingLimits {
    fun validateCounts(subscriptionCount: Int, categoryCount: Int): Result<Unit> {
        if (subscriptionCount !in 0..MAX_SHARED_SUBSCRIPTIONS) {
            return Result.failure(
                SharingLimitExceededException("サブスクリプション", MAX_SHARED_SUBSCRIPTIONS, subscriptionCount),
            )
        }
        if (categoryCount !in 0..MAX_SHARED_CATEGORIES) {
            return Result.failure(SharingLimitExceededException("カテゴリ", MAX_SHARED_CATEGORIES, categoryCount))
        }
        return Result.success(Unit)
    }
}

class SharingLimitExceededException(
    val itemName: String,
    val limit: Int,
    val actual: Int? = null,
) : IllegalStateException(if (actual == null) "$itemName は${limit}件まで登録できます" else "$itemName は${actual}件です。共有は${limit}件までです")

object SharingSnapshotValidator {
    private val uuidPattern = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")

    fun requireUuid(value: String, fieldName: String) {
        require(value.matches(uuidPattern)) { "$fieldName がUUID形式ではありません" }
    }

    fun requireRevision(value: Long, fieldName: String) {
        require(value in 1..MAX_SAFE_INTEGER) { "$fieldName が不正です" }
    }

    fun requireEpochMillis(value: Long, fieldName: String) {
        require(value in 1..MAX_SAFE_INTEGER) { "$fieldName が不正です" }
    }

    fun validate(snapshot: SharingWorkspaceSnapshot): Result<Unit> = runCatching {
        requireUuid(snapshot.id, "workspace ID")
        requireRevision(snapshot.revision, "workspace revision")
        require(snapshot.members.size in 1..3) { "メンバー数が不正です" }
        require(snapshot.members.count { it.role == SharingRole.OWNER } == 1) { "OWNERは1人必要です" }
        require(snapshot.members.map { it.membershipId }.distinct().size == snapshot.members.size) { "メンバーIDが重複しています" }
        snapshot.members.forEach { member ->
            requireUuid(member.membershipId, "membership ID")
            member.label?.let { label ->
                require(label == label.trim()) { "参加者ラベルの前後空白は許可されません" }
                require(label.codePointCount(0, label.length) in 1..30) { "参加者ラベルは1〜30文字で入力してください" }
                require(label.codePoints().noneMatch { Character.isISOControl(it) }) { "参加者ラベルに制御文字は使用できません" }
            }
        }
        snapshot.selfMembershipId?.let { selfMembershipId ->
            require(snapshot.members.count { it.membershipId == selfMembershipId && it.role == snapshot.role } == 1) {
                "要求者のmembership情報がメンバー一覧と一致しません"
            }
        }
        SharingLimits.validateCounts(snapshot.subscriptions.size, snapshot.categories.size).getOrThrow()

        val categoryIds = snapshot.categories.map { it.id }
        require(categoryIds.distinct().size == categoryIds.size) { "カテゴリIDが重複しています" }
        snapshot.categories.forEach { category ->
            requireUuid(category.id, "カテゴリID")
            requireRevision(category.revision, "カテゴリ revision")
            require(!category.name.hasNameBoundaryWhitespace()) { "カテゴリ名の先頭・末尾空白は許可されません" }
            validateCategory(
                com.simplesubscriptionmanager.domain.Category(
                    id = category.id,
                    name = category.name,
                    color = category.color,
                ),
            ).getOrThrow()
            validateEpochDates(category.createdAt, category.updatedAt)
        }

        val subscriptionIds = snapshot.subscriptions.map { it.id }
        require(subscriptionIds.distinct().size == subscriptionIds.size) { "サブスクリプションIDが重複しています" }
        snapshot.subscriptions.forEach { subscription ->
            requireUuid(subscription.id, "サブスクリプションID")
            requireRevision(subscription.revision, "サブスクリプション revision")
            require(!subscription.serviceName.hasNameBoundaryWhitespace()) { "サービス名の先頭・末尾空白は許可されません" }
            validateSubscription(
                com.simplesubscriptionmanager.domain.Subscription(
                    id = subscription.id,
                    serviceName = subscription.serviceName,
                    billingCycle = subscription.billingCycle,
                    amount = subscription.amount,
                    currency = subscription.currency,
                    categoryId = subscription.categoryId,
                    status = subscription.status,
                ),
            ).getOrThrow()
            require(subscription.categoryId == null || subscription.categoryId in categoryIds) { "カテゴリ参照が不正です" }
            validateEpochDates(subscription.createdAt, subscription.updatedAt)
        }
    }

    /** 初回uploadのCategoryInput/SubscriptionInputに含まれる項目だけを検証する。 */
    fun validateUploadItems(
        categories: List<SharingCategorySnapshot>,
        subscriptions: List<SharingSubscriptionSnapshot>,
    ): Result<Unit> = runCatching {
        SharingLimits.validateCounts(subscriptions.size, categories.size).getOrThrow()
        val categoryIds = categories.map { it.id }
        require(categoryIds.distinct().size == categoryIds.size) { "カテゴリIDが重複しています" }
        categories.forEach { category ->
            requireUuid(category.id, "カテゴリID")
            require(!category.name.hasNameBoundaryWhitespace()) { "カテゴリ名の先頭・末尾空白は許可されません" }
            validateCategory(
                com.simplesubscriptionmanager.domain.Category(
                    id = category.id,
                    name = category.name,
                    color = category.color,
                ),
            ).getOrThrow()
        }
        val subscriptionIds = subscriptions.map { it.id }
        require(subscriptionIds.distinct().size == subscriptionIds.size) { "サブスクリプションIDが重複しています" }
        subscriptions.forEach { subscription ->
            requireUuid(subscription.id, "サブスクリプションID")
            require(!subscription.serviceName.hasNameBoundaryWhitespace()) { "サービス名の先頭・末尾空白は許可されません" }
            validateSubscription(
                com.simplesubscriptionmanager.domain.Subscription(
                    id = subscription.id,
                    serviceName = subscription.serviceName,
                    billingCycle = subscription.billingCycle,
                    amount = subscription.amount,
                    currency = subscription.currency,
                    categoryId = subscription.categoryId,
                    status = subscription.status,
                ),
            ).getOrThrow()
            require(subscription.categoryId == null || subscription.categoryId in categoryIds) { "カテゴリ参照が不正です" }
        }
    }

    private fun validateEpochDates(createdAt: Long, updatedAt: Long) {
        requireEpochMillis(createdAt, "createdAt")
        requireEpochMillis(updatedAt, "updatedAt")
        require(createdAt <= updatedAt) { "createdAtがupdatedAtより後です" }
    }
}

fun SharingWorkspaceSnapshot.canonicalJson(): String {
    val categories = categories.sortedBy { it.id }.joinToString(",") { category ->
        "{\"id\":${sharingJsonString(category.id)},\"name\":${sharingJsonString(category.name)},\"color\":${sharingJsonString(category.color)}}"
    }
    val subscriptions = subscriptions.sortedBy { it.id }.joinToString(",") { subscription ->
        "{\"id\":${sharingJsonString(subscription.id)},\"serviceName\":${sharingJsonString(subscription.serviceName)}," +
            "\"billingCycle\":${sharingJsonString(subscription.billingCycle.name)},\"amount\":${subscription.amount}," +
            "\"currency\":${sharingJsonString(subscription.currency.name)},\"categoryId\":" +
            (subscription.categoryId?.let(::sharingJsonString) ?: "null") +
            ",\"status\":${sharingJsonString(subscription.status.name)}}"
    }
    return "{\"categories\":[$categories],\"subscriptions\":[$subscriptions]}"
}

fun SharingWorkspaceSnapshot.canonicalChecksum(): String {
    val digest = MessageDigest.getInstance("SHA-256")
        .digest(canonicalJson().toByteArray(StandardCharsets.UTF_8))
        .joinToString("") { byte -> "%02x".format(byte) }
    return "sha256:$digest"
}

internal fun sharingJsonString(value: String): String = buildString {
    append('"')
    var index = 0
    while (index < value.length) {
        val char = value[index]
        when (char) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\b' -> append("\\b")
            '\u000C' -> append("\\f")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            in '\u0000'..'\u001F' -> append("\\u%04x".format(char.code))
            else -> when {
                Character.isHighSurrogate(char) && index + 1 < value.length && Character.isLowSurrogate(value[index + 1]) -> {
                    append(char)
                    append(value[++index])
                }
                Character.isSurrogate(char) -> append("\\u%04x".format(char.code))
                else -> append(char)
            }
        }
        index++
    }
    append('"')
}
