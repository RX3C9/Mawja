/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.orbit

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit

/**
 * Leaves the last handoff for the other devices when the app goes to the back, once a network is
 * there. Only the newest one matters, so each new one replaces a waiting one; after the handoff
 * window it is not worth sending at all.
 */
class OrbitSendWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun orbit(): OrbitRepository
    }

    override suspend fun doWork(): Result {
        val createdAt = inputData.getLong(KEY_CREATED_AT, 0L)
        if (System.currentTimeMillis() - createdAt > OrbitHandoffPolicy.WINDOW_MS) return Result.success()
        val bytes = inputData.getString(KEY_HANDOFF)?.toByteArray(Charsets.UTF_8)
        val payload = OrbitCodec.decode(HandoffPayload.serializer(), bytes) ?: return Result.success()
        val orbit = EntryPointAccessors.fromApplication(applicationContext, Dependencies::class.java).orbit()
        if (!orbit.awaitAccount()) return Result.success()
        return runCatching { orbit.publishHandoff(payload) }.fold(
            onSuccess = { Result.success() },
            onFailure = { if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.success() },
        )
    }

    companion object {
        private const val WORK_NAME = "mawja_orbit_handoff"
        private const val KEY_HANDOFF = "handoff"
        private const val KEY_CREATED_AT = "created_at"
        private const val MAX_RETRIES = 2

        fun enqueueHandoff(
            context: Context,
            payload: HandoffPayload,
        ) {
            val json = String(OrbitCodec.encode(HandoffPayload.serializer(), payload), Charsets.UTF_8)
            val request =
                OneTimeWorkRequestBuilder<OrbitSendWorker>()
                    .setInputData(workDataOf(KEY_HANDOFF to json, KEY_CREATED_AT to System.currentTimeMillis()))
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .setBackoffCriteria(BackoffPolicy.LINEAR, 30, TimeUnit.SECONDS)
                    .build()
            WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, request)
        }
    }
}
