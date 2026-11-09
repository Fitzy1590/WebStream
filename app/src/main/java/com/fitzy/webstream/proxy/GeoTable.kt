package com.fitzy.webstream.proxy

data class GeoPoint(
    val code: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val timezone: String,
    val language: String,
) {
    /** Flag emoji built from regional indicator symbols. */
    val flag: String get() = code.uppercase().map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")
}

/** Capital-city coordinates per country (1c). JS-level spoof only. */
object GeoTable {
    private val ALL = listOf(
        GeoPoint("US", "United States", 38.9072, -77.0369, "America/New_York", "en-US"),
        GeoPoint("GB", "United Kingdom", 51.5074, -0.1278, "Europe/London", "en-GB"),
        GeoPoint("DE", "Germany", 52.5200, 13.4050, "Europe/Berlin", "de-DE"),
        GeoPoint("FR", "France", 48.8566, 2.3522, "Europe/Paris", "fr-FR"),
        GeoPoint("NL", "Netherlands", 52.3676, 4.9041, "Europe/Amsterdam", "nl-NL"),
        GeoPoint("CA", "Canada", 45.4215, -75.6972, "America/Toronto", "en-CA"),
        GeoPoint("AU", "Australia", -35.2809, 149.1300, "Australia/Sydney", "en-AU"),
        GeoPoint("JP", "Japan", 35.6762, 139.6503, "Asia/Tokyo", "ja-JP"),
        GeoPoint("KR", "South Korea", 37.5665, 126.9780, "Asia/Seoul", "ko-KR"),
        GeoPoint("SG", "Singapore", 1.3521, 103.8198, "Asia/Singapore", "en-SG"),
        GeoPoint("IN", "India", 28.6139, 77.2090, "Asia/Kolkata", "en-IN"),
        GeoPoint("BR", "Brazil", -15.7939, -47.8828, "America/Sao_Paulo", "pt-BR"),
        GeoPoint("MX", "Mexico", 19.4326, -99.1332, "America/Mexico_City", "es-MX"),
        GeoPoint("ES", "Spain", 40.4168, -3.7038, "Europe/Madrid", "es-ES"),
        GeoPoint("IT", "Italy", 41.9028, 12.4964, "Europe/Rome", "it-IT"),
        GeoPoint("SE", "Sweden", 59.3293, 18.0686, "Europe/Stockholm", "sv-SE"),
        GeoPoint("CH", "Switzerland", 46.9480, 7.4474, "Europe/Zurich", "de-CH"),
        GeoPoint("PL", "Poland", 52.2297, 21.0122, "Europe/Warsaw", "pl-PL"),
        GeoPoint("TR", "Turkey", 39.9334, 32.8597, "Europe/Istanbul", "tr-TR"),
        GeoPoint("ZA", "South Africa", -25.7479, 28.2293, "Africa/Johannesburg", "en-ZA"),
        GeoPoint("AE", "United Arab Emirates", 24.4539, 54.3773, "Asia/Dubai", "ar-AE"),
        GeoPoint("HK", "Hong Kong", 22.3193, 114.1694, "Asia/Hong_Kong", "zh-HK"),
        GeoPoint("AR", "Argentina", -34.6037, -58.3816, "America/Argentina/Buenos_Aires", "es-AR"),
        GeoPoint("ID", "Indonesia", -6.2088, 106.8456, "Asia/Jakarta", "id-ID"),
        GeoPoint("TH", "Thailand", 13.7563, 100.5018, "Asia/Bangkok", "th-TH"),
    ).associateBy { it.code }

    val all: List<GeoPoint> get() = ALL.values.sortedBy { it.name }
    operator fun get(code: String): GeoPoint? = ALL[code.uppercase()]
}
