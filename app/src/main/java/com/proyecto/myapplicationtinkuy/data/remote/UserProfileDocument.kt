package com.proyecto.myapplicationtinkuy.data.remote

import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldValue
import com.proyecto.myapplicationtinkuy.data.local.entity.BuyerProfileEntity

internal object UserProfileDocument {
    fun decode(uid: String, fields: Map<String, Any>): BuyerProfileEntity {
        check(fields["uid"] == uid)
        val names = fields.getValue("names") as String
        val surnames = fields.getValue("surnames") as String
        return BuyerProfileEntity(
            ownerId = uid,
            name = listOf(names, surnames).filter(String::isNotBlank).joinToString(" "),
            phone = fields.getValue("phone") as String,
            department = "", province = "", district = "",
            names = names, surnames = surnames,
            email = fields.getValue("email") as String,
            photoPath = fields["photoPath"] as String?,
            createdAt = fields["createdAt"]?.let(::toMicros),
            updatedAt = toMicros(fields.getValue("updatedAt"))
        )
    }

    fun writeFields(
        profile: BuyerProfileEntity, email: String, previous: Map<String, Any>?, nowMillis: Long
    ): Map<String, Any> = buildMap {
        check(previous == null || previous["uid"] == profile.ownerId)
        val previousTime = previous?.get("updatedAt")
        put("uid", profile.ownerId)
        put("names", profile.names ?: profile.name)
        put("surnames", profile.surnames.orEmpty())
        put("email", email)
        put("phone", profile.phone)
        put("updatedAt", if (previousTime is Number) {
            val now = nowMillis * 1_000 / numericScale(previousTime)
            if (previousTime is Double) maxOf(previousTime, now.toDouble())
            else maxOf(previousTime.toLong(), now)
        } else {
            FieldValue.serverTimestamp()
        })
        if (previous == null) {
            put("createdAt", FieldValue.serverTimestamp())
            profile.photoPath?.let { put("photoPath", it) }
        }
    }

    private fun toMicros(value: Any): Long = when (value) {
        is Timestamp -> value.seconds * 1_000_000 + value.nanoseconds / 1_000
        is Number -> (value.toDouble() * numericScale(value)).toLong()
        else -> error("Tipo de fecha de perfil no compatible.")
    }

    // Distinguish seconds, milliseconds and microseconds for dates from 2000 to 2100.
    private fun numericScale(value: Number): Long = when (value.toDouble()) {
        in 946_684_800.0..4_102_444_800.0 -> 1_000_000
        in 946_684_800_000.0..4_102_444_800_000.0 -> 1_000
        in 946_684_800_000_000.0..4_102_444_800_000_000.0 -> 1
        else -> error("Fecha numérica de perfil fuera del intervalo compatible.")
    }
}
