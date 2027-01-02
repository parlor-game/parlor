package com.parlor.transport.p2p

import android.util.Log

internal actual fun platformP2pDiagnosticWriter(): P2pDiagnosticWriter =
    P2pDiagnosticWriter { line -> Log.i("ParlorP2p", line) }

internal actual fun createDiagnosticLock(): DiagnosticLock = object : DiagnosticLock {
    private val monitor = Any()

    override fun <T> withLock(block: () -> T): T = synchronized(monitor, block)
}
