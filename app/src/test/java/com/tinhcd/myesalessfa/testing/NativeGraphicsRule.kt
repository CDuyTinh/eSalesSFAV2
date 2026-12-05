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
 * policy refuses to load it. The test is then reported as skipped, with the
 * reason, rather than failed: nothing in the app is wrong. CI runs on Linux,
 * where the library loads and the test runs; any other failure, there or
 * here, still fails it.
 *
 * Use it as the outermost rule, so it sees the error the compose rule raises
 * while starting the activity:
 *
 *     @get:Rule(order = 0) val nativeGraphics = NativeGraphicsRule()
 */
class NativeGraphicsRule : TestRule {
    override fun apply(base: Statement, description: Description): Statement = object : Statement() {
        override fun evaluate() {
            try {
                base.evaluate()
            } catch (e: UnsatisfiedLinkError) {
                if (e.message?.contains(BLOCKED_BY_POLICY) == true) {
                    throw AssumptionViolatedException("Robolectric's native graphics cannot load here", e)
                }
                throw e
            }
        }
    }

    private companion object {
        const val BLOCKED_BY_POLICY = "Application Control policy"
    }
}
