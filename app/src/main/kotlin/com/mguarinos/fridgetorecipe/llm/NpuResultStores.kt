package com.mguarinos.fridgetorecipe.llm

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.mguarinos.fridgetorecipe.BuildConfig
import com.mguarinos.fridgetorecipe.R
import com.mguarinos.fridgetorecipe.model.ModelSpec
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.npuProbeDataStore: DataStore<Preferences> by preferencesDataStore("npu_probe")

internal class DataStoreNpuResultStore(private val context: Context) : NpuResultStore {
    private fun key(modelId: String) = stringPreferencesKey("$modelId.key")
    private fun status(modelId: String) = stringPreferencesKey("$modelId.status")
    private fun message(modelId: String) = stringPreferencesKey("$modelId.message")

    override fun observe(modelId: String): Flow<NpuRecord?> = context.npuProbeDataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { preferences ->
            val key = preferences[key(modelId)] ?: return@map null
            val status = NpuStatus.entries.firstOrNull { it.name == preferences[status(modelId)] }
                ?: return@map null
            NpuRecord(key, status, preferences[message(modelId)].orEmpty())
        }

    override suspend fun write(modelId: String, record: NpuRecord) {
        context.npuProbeDataStore.edit {
            it[key(modelId)] = record.key
            it[status(modelId)] = record.status.name
            it[message(modelId)] = record.message
        }
    }

    override suspend fun clear(modelId: String) {
        context.npuProbeDataStore.edit {
            it.remove(key(modelId))
            it.remove(status(modelId))
            it.remove(message(modelId))
        }
    }
}

/** A stored result is only valid for the same model file, app version and OS build. */
internal fun npuResultKey(
    spec: ModelSpec,
    versionCode: Int = BuildConfig.VERSION_CODE,
    fingerprint: String = Build.FINGERPRINT
): String {
    val file = spec.sha256.ifEmpty { "${spec.fileName}:${spec.sizeBytes}" }
    return "$file|$versionCode|$fingerprint"
}

internal class ResourceNpuMessages(private val context: Context) : NpuMessages {
    override fun timedOut() = context.getString(R.string.diag_npu_timed_out)
    override fun interrupted() = context.getString(R.string.diag_npu_interrupted)
    override fun noOutput() = context.getString(R.string.diag_npu_no_output)
}
