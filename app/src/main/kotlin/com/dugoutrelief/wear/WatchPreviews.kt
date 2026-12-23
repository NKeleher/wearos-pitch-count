package com.dugoutrelief.wear

import androidx.compose.ui.tooling.preview.Preview
import androidx.wear.tooling.preview.devices.WearDevices

/** Every screen is checked on these: `just shots` saves one image of each. */
@Preview(name = "small", device = WearDevices.SMALL_ROUND, showBackground = true, backgroundColor = 0xFF000000)
@Preview(name = "large", device = WearDevices.LARGE_ROUND, showBackground = true, backgroundColor = 0xFF000000)
@Preview(
    name = "small-big-text",
    device = WearDevices.SMALL_ROUND,
    fontScale = 1.24f,
    showBackground = true,
    backgroundColor = 0xFF000000,
)
annotation class WatchPreviews
