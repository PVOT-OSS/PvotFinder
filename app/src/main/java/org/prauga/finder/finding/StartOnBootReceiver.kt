// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.finder.finding

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.prauga.finder.FinderApplication
import org.prauga.finder.bluetooth.DiagnosticEvent

/** Turns the findable service back on after a reboot when the user had left it on. */
class StartOnBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED || !Findable.isEnabled(context)) return
        try {
            FindableService.start(context)
        } catch (e: RuntimeException) {
            (context.applicationContext as? FinderApplication)
                ?.container
                ?.diagnostics
                ?.add(
                    DiagnosticEvent.Kind.ERROR,
                    "Findable service not started after boot: ${e.message}",
                )
        }
    }
}
