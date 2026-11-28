package com.skindows.freeform.window

interface WindowController {
    val windowId: String
    fun currentState(): WindowState
    fun bringToFront()
    fun minimizeToBubble()
    fun restoreFromBubble()
    fun setTemporarilyHidden(hidden: Boolean)
    fun onScreenConfigurationChanged()
    fun detachBarAndUntrack()
}
