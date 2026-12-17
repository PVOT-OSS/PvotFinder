// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

plugins { alias(libs.plugins.pvot.jvm.library) }

dependencies {
    api(project(":nostr"))
    api(project(":bluetooth:protocol"))
}
