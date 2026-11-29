package com.example.sixtern.util

import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.example.sixtern.R

/**
 * Gaya standar pull-to-refresh semua screen: spinner navy + listener reload.
 * Panggil sekali di onCreate tiap Activity yang layout-nya punya
 * `SwipeRefreshLayout` dengan id `swipeRefresh`.
 */
fun SwipeRefreshLayout.setupPullToRefresh(onRefresh: () -> Unit) {
    setColorSchemeResources(R.color.sixtern_navy)
    setOnRefreshListener { onRefresh() }
}
