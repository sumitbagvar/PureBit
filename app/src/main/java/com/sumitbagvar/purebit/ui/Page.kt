package com.sumitbagvar.purebit.ui

sealed interface Page {
    data object Sound : Page
    data object Library : Page
    data object Radio : Page
    data object Player : Page
    data object Eq : Page
    data object EarTest : Page
    data object Reach : Page
    data object Path : Page
    data object Everywhere : Page
    data class Group(val title: String, val ids: List<String>, val playlist: String? = null) : Page
}
