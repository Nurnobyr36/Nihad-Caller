package com.example.service.backup

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.data.remote.GoogleDriveBackupService
import com.example.domain.model.BackupFrequency
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

@HiltWorker
class GoogleDriveBackupWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val backupService: GoogleDriveBackupService
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val isRestore = inputData.getBoolean(KEY_IS_RESTORE, false)
        val token = inputData.getString(KEY_ACCESS_TOKEN)
        setProgress(workDataOf(KEY_STATUS to if (isRestore) "Restoring..." else "Backing up..."))

        val outcome = if (isRestore) {
            backupService.runFullRestore(token)
        } else {
            backupService.runFullBackup(token)
        }
        return if (outcome.isSuccess) {
            Result.success(workDataOf(KEY_STATUS to (outcome.getOrNull() ?: "Done")))
        } else {
            Result.failure(workDataOf(KEY_STATUS to (outcome.exceptionOrNull()?.message ?: "Failed")))
        }
    }

    companion object {
        const val KEY_IS_RESTORE = "is_restore"
        const val KEY_ACCESS_TOKEN = "access_token"
        const val KEY_STATUS = "status"
        private const val PERIODIC_WORK_NAME = "nihad_caller_periodic_backup"
        private const val ONE_TIME_WORK_NAME = "nihad_caller_manual_backup"

        fun schedulePeriodicBackup(workManager: WorkManager, frequency: BackupFrequency) {
            if (frequency == BackupFrequency.OFF) {
                workManager.cancelUniqueWork(PERIODIC_WORK_NAME)
                return
            }
            val repeatDays = if (frequency == BackupFrequency.WEEKLY) 7L else 1L
            val networkType = if (frequency == BackupFrequency.WIFI_ONLY) {
                NetworkType.UNMETERED
            } else {
                NetworkType.CONNECTED
            }
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(networkType)
                .setRequiresBatteryNotLow(true)
                .build()

            val req = PeriodicWorkRequestBuilder<GoogleDriveBackupWorker>(repeatDays, TimeUnit.DAYS)
                .setConstraints(constraints)
                .build()

            workManager.enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                req
            )
        }

        fun enqueueManualBackup(workManager: WorkManager, isRestore: Boolean, accessToken: String?) {
            val req = OneTimeWorkRequestBuilder<GoogleDriveBackupWorker>()
                .setInputData(
                    workDataOf(
                        KEY_IS_RESTORE to isRestore,
                        KEY_ACCESS_TOKEN to accessToken
                    )
                )
                .build()
            workManager.enqueueUniqueWork(ONE_TIME_WORK_NAME, ExistingWorkPolicy.REPLACE, req)
        }
    }
}
