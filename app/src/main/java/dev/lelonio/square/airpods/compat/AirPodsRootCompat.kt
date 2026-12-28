// SPDX-License-Identifier: GPL-3.0-or-later
package dev.lelonio.square

import android.util.Log
import kotlinx.coroutines.CoroutineExceptionHandler

internal fun loggedFailures(tag: String): CoroutineExceptionHandler =
    CoroutineExceptionHandler { _, throwable ->
        Log.e(tag, "Unhandled coroutine failure", throwable)
    }
