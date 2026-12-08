package com.proyecto.myapplicationtinkuy.sync

import com.google.firebase.Timestamp

/** Accept historical epoch seconds, milliseconds or microseconds in the documented range. */
internal fun remoteMillis(value: Any?): Long? = when (value) {
    is Timestamp -> value.toDate().time
    is Number -> {
        val integer = value.toLong()
        if (integer.toDouble() != value.toDouble()) null else when (integer) {
            in 946684800L..4102444800L -> integer * 1000
            in 946684800000L..4102444800000L -> integer
            in 946684800000000L..4102444800000000L -> integer / 1000
            else -> null
        }
    }
    else -> null
}
