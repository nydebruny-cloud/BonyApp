# TALATIO FILM — Playlists IPTV, Déduplication, Santé & Casting DLNA/UPnP

## 1. Playlists intégrées (11 sources idempotentes)
Le démarrage et la migration Room (`MIGRATION_3_4`) préservent les 5 playlists existantes (`iptv_movies`, `plutotv_fr`, `free_tv_movies`, `streams_fr`, `free_tv`) et ajoutent les 6 playlists `iptv-org` suivantes avec identifiant déterministe dérivé de l'URL normalisée (`pl_<sha256_16>`) :

- **Actualités** (`Information`) : `https://iptv-org.github.io/iptv/categories/news.m3u`
- **Musique** (`Musique`) : `https://iptv-org.github.io/iptv/categories/music.m3u`
- **Enfants** (`Jeunesse`) : `https://iptv-org.github.io/iptv/categories/kids.m3u`
- **Documentaires** (`Documentaire`) : `https://iptv-org.github.io/iptv/categories/documentary.m3u`
- **Divertissement** (`Divertissement`) : `https://iptv-org.github.io/iptv/categories/entertainment.m3u`
- **Général** (`Généraliste`) : `https://iptv-org.github.io/iptv/categories/general.m3u`

## 2. Déduplication à 3 niveaux & Diagnostics réversibles
1. **Niveau Playlist (`UrlNormalizer` + `contentHash`)** : normalisation schéma/domaine, suppression `www.`, slash final et paramètres de tracking (`utm_*`, `fbclid`, `gclid`), suivi des redirections HTTP, et comparaison du hash SHA-256 du corps. La playlist la plus riche / récente reste `active` ; la redondante passe en `mergedInto:<id>`.
2. **Niveau Inter-playlists (O(n) par index HashMap)** : fusion uniquement par `tvg-id`, `streamUrlNormalized` ou `(nom normalisé + catégorie)`, jamais par le seul nom affiché.
3. **Niveau Intra-playlist** : purge en streaming lors de la lecture ligne à ligne.
- **Consultation & Restauration** : accessibles depuis **Mon Espace** ou **Admin Playlists → Diagnostics**. Un bouton **Restaurer** réactive immédiatement toute playlist marquée `mergedInto:<id>`.

## 3. Exécution saine & Santé applicative
- **Téléchargement streaming borné** : lecture ligne à ligne sans charger le M3U entier en RAM, plafond 20 Mo, timeouts 10s/30s, 2 retries backoff exponentiel, validation `ETag` / `If-Modified-Since` (HTTP 304).
- **Cadence & Plafonds** : rafraîchissement automatique configurable (**6 heures** par défaut), plafond de chaînes configurable (**10 000** par défaut), max 2 synchronisations simultanées, coupe-circuit après 3 échecs consécutifs (pause 6h, réinitialisable manuellement), budget cache logos Coil 48 Mo.
- **Écran Santé** : accessible depuis **Mon Espace** et **Admin Playlists** (RAM JVM, cache disques/logos, bouton vider le cache, chaînes injoignables, réglages 6h/10k, statut coupe-circuit par playlist).

## 4. Guide de test manuel 2 appareils — Casting DLNA / UPnP sur Wi-Fi
1. **Prérequis réseau** : connectez le téléphone/tablette Android exécutant **TALATIO** et votre récepteur cible (**TV connectée DLNA/UPnP, Android TV avec récepteur DLNA/Kodi/BubbleUPnP, ou box TV**) sur le **même réseau Wi-Fi domestique**.
2. **Activation & permissions** : dans **Mon Espace → Diagnostics & Santé**, vérifiez que le toggle **Casting DLNA / UPnP (Wi-Fi local)** est activé. Sur Android 13+, accordez la permission `NEARBY_WIFI_DEVICES` (« Appareils à proximité », sans géolocalisation).
3. **Découverte SSDP** : lancez une chaîne TV en direct (`Direct TV`) ou un film VOD sans DRM, ouvrez les contrôles du lecteur et touchez l'icône **Caster (TV/Box Wi-Fi)** (`player_cast_button`).
4. **Contrôle distant** : sélectionnez votre TV/Box dans la liste détectée ; vérifiez que la vidéo démarre sur l'écran distant, que le mini-contrôleur (`Lecture / Pause`, `Volume`, `Arrêter et reprendre ici`) pilote bien le téléviseur, puis touchez **Arrêter et reprendre ici** pour basculer sur ExoPlayer local.
5. **Vérifications de repli (Fallback)** :
   - Sur un film protégé Widevine (`DRM_WIDEVINE_FAIRPLAY`), le dialogue doit signaler clairement l'usage de la recopie d'écran système sans crash.
   - Si vous coupez le Wi-Fi (passage en 4G/5G) ou éteignez la TV en cours de diffusion, l'application doit basculer automatiquement sur le lecteur local avec un message explicite.
