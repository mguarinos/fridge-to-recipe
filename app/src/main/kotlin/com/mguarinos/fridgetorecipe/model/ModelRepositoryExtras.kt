package com.mguarinos.fridgetorecipe.model

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What the setup screen needs beyond the shared [ModelRepository] contract. */
interface ModelRepositoryExtras {
    /** True while a file is being imported, including before it has been matched to a model. */
    val importRunning: StateFlow<Boolean>

    fun cancelImport()

    /** True when an interrupted or cancelled download left data that [ModelRepository.delete] would free. */
    fun hasPartialDownload(modelId: String): Boolean

    /** Hides the current error of [modelId], or the unmatched import error when null. */
    fun dismissError(modelId: String?)

    /** Debug builds only: whether [scanDevImportFolder] does anything. */
    val devImportAvailable: Boolean

    /** Debug builds only: imports model files pushed with adb into the app's external `models` folder. */
    fun scanDevImportFolder()

    object None : ModelRepositoryExtras {
        override val importRunning: StateFlow<Boolean> = MutableStateFlow(false)
        override fun cancelImport() = Unit
        override fun hasPartialDownload(modelId: String) = false
        override fun dismissError(modelId: String?) = Unit
        override val devImportAvailable = false
        override fun scanDevImportFolder() = Unit
    }
}
