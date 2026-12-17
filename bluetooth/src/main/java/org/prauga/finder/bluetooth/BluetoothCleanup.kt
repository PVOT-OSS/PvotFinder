// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.finder.bluetooth

/**
 * Runs a Bluetooth call that releases something. With the permission revoked or the adapter off
 * there is nothing left to release, so the failure is only logged.
 */
internal inline fun DiagnosticsLog.release(what: String, block: () -> Unit) {
    try {
        block()
    } catch (e: SecurityException) {
        add(DiagnosticEvent.Kind.ERROR, "$what: ${e.message}")
    } catch (e: IllegalStateException) {
        add(DiagnosticEvent.Kind.ERROR, "$what: ${e.message}")
    }
}
