package com.nikolasguillen.questlog.shared

import androidx.navigation3.runtime.NavKey

/** Pushes [route] unless it is already the top entry, so a double tap cannot stack the same screen twice. */
internal fun MutableList<NavKey>.pushIfNotOnTop(route: NavKey) {
    if (lastOrNull() != route) add(route)
}
