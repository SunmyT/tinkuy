package com.proyecto.myapplicationtinkuy.data.remote

import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldValue
import com.proyecto.myapplicationtinkuy.data.local.entity.BuyerProfileEntity

internal object UserProfileDocument {
    // Convierte un documento privado en un perfil local y comprueba que el UID sea el esperado.
    fun decode(uid: String, fields: Map<String, Any>): BuyerProfileEntity {
        check(fields["uid"] == uid)
        val names = fields.getValue("names") as String
        val surnames = fields.getValue("surnames") as String
        return BuyerProfileEntity(
            ownerId = uid,
            name = listOf(names, surnames).filter(String::isNotBlank).joinToString(" "),
            phone = fields.getValue("phone") as String,
            department = (fields["department"] as? String).orEmpty().take(80),
            province = (fields["province"] as? String).orEmpty().take(80),
            district = (fields["district"] as? String).orEmpty().take(80),
            names = names, surnames = surnames,
            email = fields.getValue("email") as String,
            photoPath = fields["photoPath"] as String?,
            createdAt = fields["createdAt"]?.let(::toMicros),
            updatedAt = toMicros(fields.getValue("updatedAt"))
        )
    }

    // Prepara los campos privados que se guardan en el documento de perfil.
    fun writeFields(
        profile: BuyerProfileEntity, email: String, previous: Map<String, Any>?, nowMillis: Long
    ): Map<String, Any> = buildMap {
        check(previous == null || previous["uid"] == profile.ownerId)
        put("uid", profile.ownerId)
        put("names", profile.names ?: profile.name)
        put("surnames", profile.surnames.orEmpty())
        put("email", email)
        put("phone", profile.phone)
        put("updatedAt", updatedAt(previous, nowMillis))
        if (previous == null) {
            put("createdAt", FieldValue.serverTimestamp())
        }
        profile.photoPath?.let { put("photoPath", it) }
        putAll(locationFields(profile))
    }

    // Obtiene el departamento, la provincia y el distrito registrados.
    fun locationFields(profile: BuyerProfileEntity): Map<String, String> = mapOf(
        "department" to profile.department.trim(),
        "province" to profile.province.trim(),
        "district" to profile.district.trim()
    ).filterValues { it.isNotEmpty() && it.length <= 80 }

    // Calcula la nueva fecha de actualización sin cambiar la escala que usa el perfil antiguo.
    fun updatedAt(previous: Map<String, Any>?, nowMillis: Long): Any {
        val previousTime = previous?.get("updatedAt")
        if (previousTime !is Number) return FieldValue.serverTimestamp()
        val now = nowMillis * 1_000 / numericScale(previousTime)
        return if (previousTime is Double) maxOf(previousTime, now.toDouble())
        else maxOf(previousTime.toLong(), now)
    }

    // Convierte una fecha a microsegundos para comparar datos locales y remotos.
    private fun toMicros(value: Any): Long = when (value) {
        is Timestamp -> value.seconds * 1_000_000 + value.nanoseconds / 1_000
        is Number -> (value.toDouble() * numericScale(value)).toLong()
        else -> error("Tipo de fecha de perfil no compatible.")
    }

    // Distingue las escalas de las fechas guardadas para comparar registros antiguos y nuevos.
    // Identifica la escala de una fecha numérica para poder compararla.
    private fun numericScale(value: Number): Long = when (value.toDouble()) {
        in 946_684_800.0..4_102_444_800.0 -> 1_000_000
        in 946_684_800_000.0..4_102_444_800_000.0 -> 1_000
        in 946_684_800_000_000.0..4_102_444_800_000_000.0 -> 1
        else -> error("Fecha numérica de perfil fuera del intervalo compatible.")
    }
}
