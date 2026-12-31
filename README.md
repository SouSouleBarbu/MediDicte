# MédiDicte 0.5.0

Intégrer le moteur de glissement français, les commandes vocales et le journal facultatif.

Cet instantané du code Android ARM64 prolonge le dépôt MédiDicte 0.3.1. Les profils individuels, clés, tracés, échantillons audio et modèles personnels restent en dehors de Git. Les crédits et licences des composants figurent dans [NOTICE.txt](app/src/main/assets/NOTICE.txt).

Le glissement utilise le réseau de référence français et conserve les deux emplacements du décodeur natif pour la compatibilité. Les résultats d’un modèle calibré individuellement ne sont pas transposables à cette édition.

Le modèle vocal est séparé des sources. Déposer [MediDicte-UltiMed-v2.1.zip](https://github.com/SouSouleBarbu/MediDicte/releases/download/v0.2.0/MediDicte-UltiMed-v2.1.zip) dans `app/src/main/assets/` avant de construire l’APK complet avec Java 17 et le SDK Android 35. Son empreinte SHA-256 est `eb67f6f5b132cb10ed9c351a272cacf5d44040fab233f53070b2db3e05ebc0ad`.

Le journal est facultatif. Ne pas activer la collecte avec des informations confidentielles. Relire le texte avant de le valider.
