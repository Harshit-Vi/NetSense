package com.netsense.rci

/**
 * Demo flavor configuration: visibly watermarked synthetic fixtures only.
 * Never compiled into prod builds (AND-03).
 */
object FlavorConfig {
    const val IS_DEMO: Boolean = true
    const val WATERMARK_LABEL: String = "DEMO DATA"
}
