package io.github.aeroloc.xposed.hook

import kotlin.math.hypot

internal object GnssNmea {
    data class Fix(val latitude: Double, val longitude: Double, val altitude: Double?, val utcSecond: String?)

    data class HorizontalAccuracy(val utcSecond: String, val meters: Float)

    fun parseFix(message: String): Fix? {
        val fields = fields(message) ?: return null
        return when (fields.first().takeLast(3)) {
            "GGA" -> {
                if ((fields.getOrNull(6)?.toIntOrNull() ?: 0) !in 1..5) return null
                val altitude = if (fields.getOrNull(10) == "M" && fields.getOrNull(12) == "M") {
                    ellipsoidAltitude(fields)
                } else {
                    null
                }
                position(fields, 2, altitude)
            }
            "GNS" -> {
                val mode = fields.getOrNull(6).orEmpty()
                if (mode.none { it in "ADPFR" } || mode.any { it in "MS" }) return null
                position(fields, 2, ellipsoidAltitude(fields, separationIndex = 10))
            }
            "RMC" -> {
                val mode = fields.getOrNull(12).orEmpty()
                if (fields.getOrNull(2) != "A" || (mode.isNotEmpty() && !(mode.length == 1 && mode[0] in "ADPFR"))) {
                    return null
                }
                position(fields, 3)
            }
            else -> null
        }
    }

    fun parseHorizontalAccuracy(message: String): HorizontalAccuracy? {
        val sentence = message.trim()
        if (!sentence.regionMatches(3, "GST,", 0, 4)) return null
        val fields = fields(sentence) ?: return null
        val utcSecond = utcSecond(fields) ?: return null
        val latitudeError = fields.getOrNull(6)?.toDoubleOrNull() ?: return null
        val longitudeError = fields.getOrNull(7)?.toDoubleOrNull() ?: return null
        if (latitudeError <= 0 || longitudeError <= 0) return null
        val meters = hypot(latitudeError, longitudeError).toFloat()
        return HorizontalAccuracy(utcSecond, meters).takeIf { meters.isFinite() && meters > 0f }
    }

    private fun fields(message: String): List<String>? {
        val sentence = message.trim()
        if (!sentence.startsWith('$') || sentence.indexOf(',') != 6) return null
        val body = sentence.substring(1).substringBefore('*')
        if ('*' in sentence) {
            val checksum = sentence.substringAfter('*').takeIf { it.length == 2 }?.toIntOrNull(16)
            if (checksum != body.fold(0) { value, character -> value xor character.code }) return null
        }
        return body.split(',')
    }

    private fun utcSecond(fields: List<String>): String? = fields.getOrNull(1)?.substringBefore('.')
        ?.takeIf { it.length == 6 && it.all { digit -> digit in '0'..'9' } }

    private fun position(fields: List<String>, latitudeIndex: Int, altitude: Double? = null): Fix? {
        val latitude = degrees(fields.getOrNull(latitudeIndex), fields.getOrNull(latitudeIndex + 1), "N", "S", 90.0)
            ?: return null
        val longitude = degrees(fields.getOrNull(latitudeIndex + 2), fields.getOrNull(latitudeIndex + 3), "E", "W", 180.0)
            ?: return null
        return Fix(latitude, longitude, altitude, utcSecond(fields))
    }

    private fun degrees(value: String?, direction: String?, positive: String, negative: String, limit: Double): Double? {
        val packed = value?.toDoubleOrNull() ?: return null
        if (packed !in 0.0..(limit * 100)) return null
        val wholeDegrees = (packed / 100).toInt()
        val minutes = packed - wholeDegrees * 100
        if (minutes >= 60) return null
        val decimal = wholeDegrees + minutes / 60
        return when (direction) {
            positive -> decimal
            negative -> -decimal
            else -> null
        }
    }

    private fun ellipsoidAltitude(fields: List<String>, separationIndex: Int = 11): Double? {
        val meanSeaLevel = fields.getOrNull(9)?.toDoubleOrNull() ?: return null
        val separation = fields.getOrNull(separationIndex)?.toDoubleOrNull() ?: return null
        return (meanSeaLevel + separation).takeIf { it.isFinite() }
    }
}
