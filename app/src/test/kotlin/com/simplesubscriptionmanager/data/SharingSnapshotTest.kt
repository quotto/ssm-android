package com.simplesubscriptionmanager.data

import com.simplesubscriptionmanager.domain.BillingCycle
import com.simplesubscriptionmanager.domain.CATEGORY_COLORS
import com.simplesubscriptionmanager.domain.Currency
import com.simplesubscriptionmanager.domain.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SharingSnapshotTest {
    private val category = SharingCategorySnapshot(
        id = "11111111-1111-4111-8111-111111111111",
        name = "動画",
        color = "#EF5350",
        createdAt = 1_000,
        updatedAt = 2_000,
    )

    @Test
    fun `valid snapshot passes validation and canonical checksum is stable`() {
        val snapshot = SharingWorkspaceSnapshot(
            id = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",
            revision = 3,
            role = SharingRole.OWNER,
            members = listOf(
                SharingMemberSnapshot(
                    membershipId = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb",
                    role = SharingRole.OWNER,
                    label = "オーナー",
                ),
            ),
            categories = listOf(category),
            subscriptions = listOf(
                SharingSubscriptionSnapshot(
                    id = "22222222-2222-4222-8222-222222222222",
                    serviceName = "Example",
                    billingCycle = BillingCycle.MONTHLY,
                    amount = 980,
                    currency = Currency.JPY,
                    categoryId = category.id,
                    status = Status.ACTIVE,
                    createdAt = 1_000,
                    updatedAt = 2_000,
                ),
            ),
        )

        val validation = SharingSnapshotValidator.validate(snapshot)
        assertTrue(validation.exceptionOrNull()?.toString() ?: "valid snapshot was rejected", validation.isSuccess)
        assertEquals(
            "sha256:361e159640380c76ac07300d10178303e0197ca2a7fb19e90c3777c67ebe69a3",
            snapshot.canonicalChecksum(),
        )
    }

    @Test
    fun `USD amounts are validated and serialized as cents`() {
        val subscription = SharingSubscriptionSnapshot(
            id = "22222222-2222-4222-8222-222222222222",
            serviceName = "Example",
            billingCycle = BillingCycle.MONTHLY,
            amount = 1234,
            currency = Currency.USD,
            categoryId = category.id,
            status = Status.ACTIVE,
            createdAt = 1_000,
            updatedAt = 1_000,
        )
        val snapshot = SharingWorkspaceSnapshot(
            id = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",
            revision = 1,
            role = SharingRole.OWNER,
            members = listOf(SharingMemberSnapshot("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb", SharingRole.OWNER)),
            categories = listOf(category),
            subscriptions = listOf(subscription),
        )

        assertTrue(SharingSnapshotValidator.validate(snapshot).isSuccess)
        assertTrue(snapshot.canonicalJson().contains("\"amount\":1234,\"currency\":\"USD\""))
        assertTrue(SharingSnapshotValidator.validate(snapshot.copy(subscriptions = listOf(subscription.copy(amount = 100_000_000)))).isSuccess)
        assertTrue(SharingSnapshotValidator.validate(snapshot.copy(subscriptions = listOf(subscription.copy(amount = 100_000_001)))).isFailure)
    }

    @Test
    fun `invalid snapshot is rejected as a whole`() {
        val snapshot = SharingWorkspaceSnapshot(
            id = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",
            revision = 1,
            role = SharingRole.OWNER,
            members = listOf(
                SharingMemberSnapshot("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb", SharingRole.OWNER, "オーナー"),
            ),
            categories = listOf(category, category.copy(name = "重複")),
            subscriptions = emptyList(),
        )

        assertTrue(SharingSnapshotValidator.validate(snapshot).isFailure)
    }

    @Test
    fun `snapshot accepts every color in the extended category palette`() {
        CATEGORY_COLORS.forEach { color ->
            val snapshot = SharingWorkspaceSnapshot(
                id = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",
                revision = 1,
                role = SharingRole.OWNER,
                members = listOf(SharingMemberSnapshot("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb", SharingRole.OWNER, "オーナー")),
                categories = listOf(category.copy(color = color)),
                subscriptions = emptyList(),
            )

            assertTrue("$color was rejected", SharingSnapshotValidator.validate(snapshot).isSuccess)
        }
    }

    @Test
    fun `shared category and subscription names reject leading whitespace`() {
        val base = SharingWorkspaceSnapshot(
            id = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",
            revision = 1,
            role = SharingRole.OWNER,
            members = listOf(SharingMemberSnapshot("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb", SharingRole.OWNER)),
            categories = listOf(category),
            subscriptions = listOf(
                SharingSubscriptionSnapshot(
                    id = "22222222-2222-4222-8222-222222222222",
                    serviceName = "Example",
                    billingCycle = BillingCycle.MONTHLY,
                    amount = 1,
                    currency = Currency.JPY,
                    categoryId = category.id,
                    status = Status.ACTIVE,
                    createdAt = 1,
                    updatedAt = 1,
                ),
            ),
        )

        assertTrue(SharingSnapshotValidator.validate(base.copy(categories = listOf(category.copy(name = " 動画")))).isFailure)
        assertTrue(SharingSnapshotValidator.validate(base.copy(subscriptions = listOf(base.subscriptions.single().copy(serviceName = " Example")))).isFailure)
        assertTrue(SharingSnapshotValidator.validateUploadItems(listOf(category.copy(name = " 動画")), emptyList()).isFailure)
        assertTrue(SharingSnapshotValidator.validateUploadItems(emptyList(), listOf(base.subscriptions.single().copy(categoryId = null, serviceName = " Example"))).isFailure)
        assertTrue(SharingSnapshotValidator.validateUploadItems(listOf(category.copy(name = "\u00A0動画")), emptyList()).isFailure)
    }

    @Test
    fun `snapshot limits are inclusive and reject the next item`() {
        assertTrue(SharingLimits.validateCounts(1_000, 100).isSuccess)
        assertTrue(SharingLimits.validateCounts(1_001, 100).isFailure)
        assertTrue(SharingLimits.validateCounts(1_000, 101).isFailure)
    }

    @Test
    fun `canonical JSON escapes an unpaired surrogate like JSON stringify`() {
        val snapshot = SharingWorkspaceSnapshot(
            id = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",
            revision = 1,
            role = SharingRole.OWNER,
            members = listOf(SharingMemberSnapshot("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb", SharingRole.OWNER)),
            categories = emptyList(),
            subscriptions = listOf(
                SharingSubscriptionSnapshot(
                    id = "22222222-2222-4222-8222-222222222222",
                    serviceName = "broken\uD800name",
                    billingCycle = BillingCycle.MONTHLY,
                    amount = 1,
                    currency = Currency.JPY,
                    createdAt = 1,
                    updatedAt = 1,
                ),
            ),
        )

        assertTrue(snapshot.canonicalJson().contains("broken\\ud800name"))
    }

    @Test
    fun `server identifiers revisions and epochs use OpenAPI boundaries`() {
        assertTrue(runCatching { SharingSnapshotValidator.requireUuid("AAAAAAAA-AAAA-4AAA-8AAA-AAAAAAAAAAAA", "id") }.isFailure)
        assertTrue(runCatching { SharingSnapshotValidator.requireUuid("aaaaaaaa-aaaa-9aaa-8aaa-aaaaaaaaaaaa", "id") }.isFailure)
        assertTrue(runCatching { SharingSnapshotValidator.requireRevision(MAX_SAFE_INTEGER + 1, "revision") }.isFailure)
        assertTrue(runCatching { SharingSnapshotValidator.requireEpochMillis(0, "createdAt") }.isFailure)
    }
}
