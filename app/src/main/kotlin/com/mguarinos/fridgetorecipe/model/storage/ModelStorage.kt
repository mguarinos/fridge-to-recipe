package com.mguarinos.fridgetorecipe.model.storage

import com.mguarinos.fridgetorecipe.model.ModelSpec
import java.io.File

/** Layout of `filesDir/models`, which both backup rule files exclude. */
class ModelStorage(val root: File) {
    fun modelDir(spec: ModelSpec): File = File(root, spec.id)

    fun modelFile(spec: ModelSpec): File = File(modelDir(spec), spec.fileName)

    /** Resumable partial download. */
    fun downloadPart(spec: ModelSpec): File = File(modelDir(spec), "${spec.fileName}.part")

    /** Partial copy of an import; [key] is unique per import because the model may not be known yet. */
    fun importPart(key: String): File = File(File(root, IMPORT_DIR), "$key.part")

    fun cachedHashFile(spec: ModelSpec): File = File(File(root, HASH_DIR), "${spec.id}-${spec.revision}")

    val dismissedErrorsFile: File get() = File(root, ".dismissed")

    /** The verified model file. Only verified files are ever renamed to this path. */
    fun installedFile(spec: ModelSpec): File? = modelFile(spec).takeIf { it.isFile && it.length() == spec.sizeBytes }

    private companion object {
        const val IMPORT_DIR = ".import"
        const val HASH_DIR = ".hashes"
    }
}
