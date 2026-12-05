package com.tinhcd.myesalessfa.testing

import org.junit.AssumptionViolatedException
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/**
 * For tests that draw with Robolectric's native graphics (GraphicsMode.NATIVE).
 *
 * Robolectric unpacks its native runtime, an unsigned DLL, into the temp folder,
 * and on a Windows machine with Smart App Control on, the Application Control
 * policy refuses to load it. Whatever then calls into it fails to link. The test
 * is reported as skipped, with the reason, rather than failed: nothing in the
 * app is wrong. CI runs on Linux, where the library loads and every such test
 * runs; any other failure, there or here, still fails it.
 *
 * Use it as the outermost rule, so it sees the error raised while the activity
 * starts:
 *
 *     @get:Rule(order = 0) val nativeGraphics = NativeGraphicsRule()
 */
class NativeGraphicsRule : TestRule {
    override fun apply(base: Statement, description: Description): Statement = object : Statement() {
        override fun evaluate() {
            try {
                base.evaluate()
            } catch (e: UnsatisfiedLinkError) {
                if (onWindows && e.fromNativeRuntime()) {
                    throw AssumptionViolatedException("Robolectric's native graphics did not load on this Windows machine", e)
                }
                throw e
            }
        }
    }

    private fun UnsatisfiedLinkError.fromNativeRuntime(): Boolean =
        message.orEmpty().contains(NATIVE_RUNTIME) || stackTrace.any { it.className.startsWith(NATIVE_RUNTIME) }

    private companion object {
        const val NATIVE_RUNTIME = "org.robolectric.nativeruntime"
        val onWindows = System.getProperty("os.name").orEmpty().startsWith("Windows")
    }
}
