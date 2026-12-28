# Radar Scanner (Android)

Projet Android natif Kotlin pour Android 8+ (cible Android 15 / API 35).

## Fonctions
- Scan passif des annonces Bluetooth Low Energy (BLE).
- Scan des points d'accès Wi-Fi visibles par le téléphone.
- Radar visuel animé et liste des résultats avec RSSI.
- Aucun déauthentification, connexion, capture de trafic ou accès aux appareils détectés.

## Compilation sur téléphone
Ouvre le dossier `RadarScannerAndroid` dans un IDE Android compatible avec les projets Gradle Android (par exemple AndroidIDE, si disponible et compatible), puis lance la tâche `:app:assembleDebug`.
L'APK de test sera générée dans `app/build/outputs/apk/debug/app-debug.apk`.

La compilation nécessite le téléchargement des dépendances Gradle/Android et une connexion Internet.

## Permissions et limites
- Accorde Bluetooth et localisation lorsque Android les demande.
- Active aussi le service Localisation dans les réglages rapides pour que certains téléphones autorisent les résultats Wi-Fi.
- Android limite la fréquence des scans Wi-Fi. Les résultats dépendent des réglages et du matériel.
- Le Bluetooth scanne les annonces BLE : les appareils non détectables ou qui n'émettent pas d'annonces ne seront pas affichés.
- La position des points sur le radar est une représentation visuelle basée sur la force du signal, pas une direction ni une distance réelle.
