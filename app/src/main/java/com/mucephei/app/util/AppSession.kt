package com.mucephei.app.util

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Small facts about this run of the app that several screens need to agree on. Not saved anywhere. */
object AppSession {
    /**
     * True when MuCephei was started by a link from another app (or a share to Oasis) while it was not running.
     * The person is then in the middle of something else, so Back with nothing left to go back to in Oasis leaves
     * the app instead of moving to Haven or Capsule. It clears as soon as they move to another page themselves.
     */
    var exitOnOasisBack by mutableStateOf(false)

    /** The page on screen: 0 Capsule, 1 Haven, 2 Oasis. */
    var page by mutableIntStateOf(0)
}
