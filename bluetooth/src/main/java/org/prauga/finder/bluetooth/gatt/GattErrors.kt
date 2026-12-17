// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.finder.bluetooth.gatt

import java.io.IOException

internal fun gattFailure(message: String, cause: Throwable? = null): Nothing =
    throw IOException(message, cause)

internal inline fun gattCheck(ok: Boolean, message: () -> String) {
    if (!ok) gattFailure(message())
}
