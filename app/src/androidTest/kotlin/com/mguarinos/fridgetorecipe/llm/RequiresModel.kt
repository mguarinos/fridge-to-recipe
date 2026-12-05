package com.mguarinos.fridgetorecipe.llm

import androidx.test.core.app.ApplicationProvider
import com.mguarinos.fridgetorecipe.App
import com.mguarinos.fridgetorecipe.model.ModelCatalog
import com.mguarinos.fridgetorecipe.model.ModelSpec
import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/** The test is skipped unless this model is on the device and the chip can run it. */
@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.FUNCTION)
annotation class RequiresModel(val modelId: String)

/** Resolves the model named by [RequiresModel] before the test runs. */
class ModelRule : TestRule {
    lateinit var spec: ModelSpec
        private set
    lateinit var file: File
        private set

    val app: App get() = ApplicationProvider.getApplicationContext()

    override fun apply(base: Statement, description: Description): Statement = object : Statement() {
        override fun evaluate() {
            description.getAnnotation(RequiresModel::class.java)?.let { required ->
                spec = ModelCatalog.byId(required.modelId)
                val variant = app.container.device.profile().npuVariant
                assumeTrue(
                    "${spec.id} needs ${spec.requiredNpuVariant}, this chip has $variant",
                    spec.requiredNpuVariant == null || spec.requiredNpuVariant == variant
                )
                val found = find(spec)
                assumeTrue("${spec.id} is not installed", found != null)
                file = checkNotNull(found)
            }
            base.evaluate()
        }
    }

    /** An installed model, or a file still waiting in the debug dev-import folder. */
    private fun find(spec: ModelSpec): File? = app.container.models.installedFile(spec.id)
        ?: app.getExternalFilesDir("models")
            ?.resolve(spec.fileName)
            ?.takeIf { it.isFile && it.length() == spec.sizeBytes }
}
