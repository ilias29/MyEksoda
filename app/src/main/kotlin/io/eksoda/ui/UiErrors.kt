package io.eksoda.ui

/** Keeps a useful local diagnostic without logging personal financial data. */
internal fun uiFailure(message: String, error: IllegalArgumentException): String =
    error.localizedMessage?.takeIf { it.isNotBlank() }?.let { "$message ($it)" } ?: message

internal fun uiFailed(error: IllegalArgumentException): Boolean =
    error.localizedMessage?.isEmpty() != true
