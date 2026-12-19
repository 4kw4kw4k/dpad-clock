# Horloge D-pad

Horloge, réveils, minuteur et chronomètre entièrement au clavier physique,
pour Keitai Android 10 à petit écran (SHARP A207SH, 1 Go de RAM).
Rendu sombre assorti à Midori D-pad et Mail D-pad, boutons en bas,
sélection D-pad en cadre vert.

- Réveils multiples : heure, jours de répétition, libellé, activation.
- Sonnerie MP3 choisie depuis Datafolder (explorateur en alternative),
  copiée en interne, ou sonnerie par défaut.
- Écran de sonnerie plein écran même verrouillé : OK ou 2 arrête,
  1 reporte de 5 minutes, Retour sans effet, volume progressif,
  vibration. Même logique en fin de minuteur (sans report).
- Alarmes exactes (setAlarmClock), reprogrammées au redémarrage.
- Horloge mondiale : villes ajoutées/retirées au D-pad, décalage
  par rapport à l'heure du téléphone.
- Minuteur et chronomètre au D-pad.

Compilation : `./build-apk.sh` (aapt2 + kotlinc + d8 + apksigner,
JDK 17, SDK Android 34). Aucune bibliothèque tierce.

Version 1.0.2 : optimisations RAM/CPU/batterie sans changement
d'interface (boutons en bas, cadre vert, touches de sonnerie
1 reporte / OK ou 2 arrête / Retour sans effet, icône legacy).
Ticker d'affichage seulement au premier plan, calé sur la seconde,
arrêté sur les écrans sans contenu dynamique ; minuteur porté par une
alarme exacte système (sonne même application fermée) ; formateurs et
fuseaux mis en cache ; écran de sonnerie réveillé à la minute une fois
le volume au maximum.

## Licence

MIT, voir `LICENSE`. Icônes PNG fournies en `.b64` (le connecteur de publication ne pousse que du texte) : décoder avec `base64 -d fichier.png.b64 > fichier.png`.
