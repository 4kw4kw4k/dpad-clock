# Changelog Horloge D-pad

## 1.0.3 (23 décembre 2026)
Application déclarée déplaçable sur carte SD (`android:installLocation="auto"`) :
installation interne par défaut, déplacement manuel possible via
Réglages > Applications > Stockage. Aucun autre changement.

## 1.0.2 (19 décembre 2026)
Optimisations sûres RAM/CPU/batterie, interface et touches inchangées
(1 reporte 5 min, OK ou 2 arrête, Retour sans effet).
- Ticker d'affichage : avant, réveil toutes les 250 ms en permanence,
  même application en arrière-plan ou écran éteint, avec réécriture de
  tous les textes et reconstruction de plusieurs SimpleDateFormat à
  chaque passage. Maintenant : premier plan seulement, calé sur la
  seconde affichée (250 ms uniquement pendant le chronomètre), arrêté
  sur Réveils/Édition/Villes et minuteur à l'arrêt, textes réécrits
  seulement s'ils changent, villes et date une fois par minute.
- Minuteur : alarme exacte système (setAlarmClock) en plus de
  l'affichage ; il sonne même si l'application est fermée ou le
  processus tué, sans garder le processeur éveillé. Annulée en pause,
  remise à zéro et à l'échéance ; pas de double sonnerie.
- Formateurs de dates, fuseaux et décalages des villes mis en cache.
- nextTrigger : un seul Calendar réutilisé au lieu de jusqu'à 9
  allocations par appel (vérifié identique à l'ancien calcul sur
  48 000 cas, 4 fuseaux dont changements d'heure).
- Écran de sonnerie : réveil à la minute une fois le volume progressif
  au maximum, au lieu de chaque seconde ; la sonnerie de repli
  (MediaPlayer en échec) est maintenant arrêtée proprement.
- Index des villes par fuseau ; copie MP3 par blocs de 32 Kio.

## 1.0.1
Écran de sonnerie : 1 reporte de 5 minutes, OK ou 2 arrête, Retour
sans effet.

## 1.0.0
Réveils multiples et jours de répétition, sonnerie MP3 Datafolder
copiée en interne, alarmes exactes reprogrammées au redémarrage,
horloge mondiale, minuteur et chronomètre, boutons en bas, cadre vert.
