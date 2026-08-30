package com.simplesubscriptionmanager.ui

import com.simplesubscriptionmanager.domain.Status
import com.simplesubscriptionmanager.domain.Subscription

fun filterSubscriptions(
    subscriptions: Iterable<Subscription>,
    query: String,
    showInactive: Boolean,
): List<Subscription> = subscriptions.filter { subscription ->
    (showInactive || subscription.status == Status.ACTIVE) &&
        subscription.serviceName.contains(query, ignoreCase = true)
}.toList()
