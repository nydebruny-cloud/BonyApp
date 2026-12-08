package com.example.domain.model

object TalatioConstants {
    val CATEGORIES: List<String> = listOf(
        "Action & Arts Martiaux",
        "Thriller & Film Noir",
        "Science-Fiction",
        "Horreur & Fantastique",
        "Comédie & Aventure",
        "Drame & Cinéma d'Auteur",
        "Animation & Open Movies",
        "Western",
        "Documentaires & Monde",
        "Chaînes TV & Direct"
    )

    val REGIONS: List<String> = listOf(
        "Monde entier",
        "France",
        "États-Unis",
        "Royaume-Uni",
        "Europe",
        "Canada",
        "Australie",
        "Afrique",
        "Corée du Sud",
        "Chine"
    )

    const val DRM_SIGNED_HLS = "signed_hls"
    const val DRM_WIDEVINE_FAIRPLAY = "widevine_fairplay"
    const val MAX_SIMULTANEOUS_SESSIONS = 5

    const val DEMO_SUBSCRIBER_EMAIL = "abonne@talatio.film"
    const val DEMO_SUBSCRIBER_PASS = "TalatioCinema#2026!"
    const val DEMO_DISCOVERY_EMAIL = "decouverte@talatio.film"
    const val DEMO_DISCOVERY_PASS = "TalatioLibre#2026!"
    const val DEMO_ADMIN_EMAIL = "admin@talatio.film"
    const val DEMO_ADMIN_PASS = "TalatioAdmin#2026!"

    // 5 playlists existantes conservées
    const val PLAYLIST_PLUTO_FR_URL = "https://raw.githubusercontent.com/BuddyChewChew/app-m3u-generator/main/playlists/plutotv_fr.m3u"
    const val PLAYLIST_IPTV_MOVIES_URL = "https://iptv-org.github.io/iptv/categories/movies.m3u"
    const val PLAYLIST_STREAMS_FR_URL = "https://iptv-org.github.io/iptv/countries/fr.m3u"
    const val PLAYLIST_FREE_TV_URL = "https://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8"
    const val PLAYLIST_FREE_TV_MOVIES_URL = "https://raw.githubusercontent.com/Free-TV/IPTV/master/playlists/playlist_zz_movies.m3u8"

    // 6 nouvelles playlists iptv-org ajoutées (Volet A)
    const val PLAYLIST_IPTV_NEWS_URL = "https://iptv-org.github.io/iptv/categories/news.m3u"
    const val PLAYLIST_IPTV_MUSIC_URL = "https://iptv-org.github.io/iptv/categories/music.m3u"
    const val PLAYLIST_IPTV_KIDS_URL = "https://iptv-org.github.io/iptv/categories/kids.m3u"
    const val PLAYLIST_IPTV_DOCS_URL = "https://iptv-org.github.io/iptv/categories/documentary.m3u"
    const val PLAYLIST_IPTV_ENTERTAINMENT_URL = "https://iptv-org.github.io/iptv/categories/entertainment.m3u"
    const val PLAYLIST_IPTV_GENERAL_URL = "https://iptv-org.github.io/iptv/categories/general.m3u"

    // Paramètres santé & exécution (Volet C)
    const val DEFAULT_REFRESH_INTERVAL_HOURS = 6
    const val DEFAULT_MAX_CHANNELS_CAP = 10_000
    const val DEFAULT_MAX_PLAYLIST_BYTES = 20L * 1024L * 1024L
    const val DEFAULT_LOGO_CACHE_BUDGET_MB = 48
    const val CIRCUIT_BREAKER_THRESHOLD = 3
    const val CIRCUIT_BREAKER_COOLDOWN_MS = 6L * 3600L * 1000L
    const val MAX_CONCURRENT_PLAYLIST_SYNCS = 2
}

enum class SourcePlaylistFilter(val label: String, val key: String) {
    ALL("Tout le catalogue", "all"),
    VOD_FILMS("Films VOD", "vod"),
    LIVE_ALL("Toutes les Chaînes Direct", "live_all"),
    PLUTO_TV_FR("Pluto TV France", "plutotv_fr"),
    FAVORITES("Favoris", "favorites"),
    IPTV_ORG_MOVIES("IPTV-Org Movies", "iptv_movies"),
    FREE_TV_MOVIES("Free-TV Cinéma", "free_tv_movies"),
    STREAMS_FR("Playlist streams/fr.m3u", "streams_fr"),
    FREE_TV_IPTV("Playlist Free-TV IPTV", "free_tv"),
    IPTV_NEWS("Actualités", "iptv_news"),
    IPTV_MUSIC("Musique", "iptv_music"),
    IPTV_KIDS("Enfants", "iptv_kids"),
    IPTV_DOCS("Documentaires", "iptv_docs"),
    IPTV_ENTERTAINMENT("Divertissement", "iptv_entertainment"),
    IPTV_GENERAL("Général", "iptv_general")
}

enum class CatalogueSortOrder(val label: String) {
    POPULAR("Populaires"),
    RECENT("Plus récents"),
    DURATION("Durée")
}
