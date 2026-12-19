package fr.brice.horlogedpad

/** Villes proposées pour l'horloge mondiale : nom français -> fuseau IANA. */
object Cities {
    val ALL: List<Pair<String, String>> = listOf(
        "Paris" to "Europe/Paris",
        "Londres" to "Europe/London",
        "Bruxelles" to "Europe/Brussels",
        "Genève" to "Europe/Zurich",
        "Madrid" to "Europe/Madrid",
        "Rome" to "Europe/Rome",
        "Berlin" to "Europe/Berlin",
        "Amsterdam" to "Europe/Amsterdam",
        "Lisbonne" to "Europe/Lisbon",
        "Dublin" to "Europe/Dublin",
        "Stockholm" to "Europe/Stockholm",
        "Athènes" to "Europe/Athens",
        "Istanbul" to "Europe/Istanbul",
        "Moscou" to "Europe/Moscow",
        "Casablanca" to "Africa/Casablanca",
        "Alger" to "Africa/Algiers",
        "Tunis" to "Africa/Tunis",
        "Dakar" to "Africa/Dakar",
        "Abidjan" to "Africa/Abidjan",
        "Le Caire" to "Africa/Cairo",
        "Johannesburg" to "Africa/Johannesburg",
        "Montréal" to "America/Toronto",
        "New York" to "America/New_York",
        "Chicago" to "America/Chicago",
        "Denver" to "America/Denver",
        "Los Angeles" to "America/Los_Angeles",
        "Anchorage" to "America/Anchorage",
        "Honolulu" to "Pacific/Honolulu",
        "Mexico" to "America/Mexico_City",
        "São Paulo" to "America/Sao_Paulo",
        "Buenos Aires" to "America/Argentina/Buenos_Aires",
        "Santiago" to "America/Santiago",
        "Pointe-à-Pitre" to "America/Guadeloupe",
        "Fort-de-France" to "America/Martinique",
        "Cayenne" to "America/Cayenne",
        "Saint-Pierre" to "America/Miquelon",
        "Dubaï" to "Asia/Dubai",
        "Mumbai" to "Asia/Kolkata",
        "Bangkok" to "Asia/Bangkok",
        "Singapour" to "Asia/Singapore",
        "Hong Kong" to "Asia/Hong_Kong",
        "Shanghai" to "Asia/Shanghai",
        "Taipei" to "Asia/Taipei",
        "Séoul" to "Asia/Seoul",
        "Tokyo" to "Asia/Tokyo",
        "Perth" to "Australia/Perth",
        "Sydney" to "Australia/Sydney",
        "Nouméa" to "Pacific/Noumea",
        "Papeete" to "Pacific/Tahiti",
        "Auckland" to "Pacific/Auckland",
        "Reykjavik" to "Atlantic/Reykjavik",
        "Ponta Delgada" to "Atlantic/Azores"
    )

    private val byZone: Map<String, String> by lazy {
        ALL.associate { it.second to it.first }
    }

    fun nameOf(zoneId: String): String =
        byZone[zoneId]
            ?: zoneId.substringAfterLast('/').replace('_', ' ')
}
