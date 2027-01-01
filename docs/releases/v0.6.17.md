# MédiDicte 0.6.17

Adapter le classement aux messageries et aux sites médicaux.

Cet instantané correspond à la variante générique Android ARM64. Les profils individuels, clés, tracés, échantillons audio et modèles personnels restent en dehors de Git. Les crédits et licences des composants figurent dans [NOTICE.txt](app/src/main/assets/NOTICE.txt).

Le glissement utilise le réseau de référence français et conserve les deux emplacements du décodeur natif pour la compatibilité. Les résultats d’un modèle calibré individuellement ne sont pas transposables à cette édition.

Le modèle vocal est séparé des sources. Déposer [MediDicte-UltiMed-v2.1.zip](https://github.com/SouSouleBarbu/MediDicte/releases/download/v0.2.0/MediDicte-UltiMed-v2.1.zip) dans `app/src/main/assets/` avant de construire l’APK complet avec Java 17 et le SDK Android 35. Son empreinte SHA-256 est `eb67f6f5b132cb10ed9c351a272cacf5d44040fab233f53070b2db3e05ebc0ad`.

Le journal est facultatif. Ne pas activer la collecte avec des informations confidentielles. Relire le texte avant de le valider.

La version 0.6.17 a été reconstituée à partir des sources adjacentes et des résultats de compilation. Les neuf classes issues des cinq fichiers Java reconstitués ont été vérifiées octet par octet sur la variante de test, avant la suppression des éléments privés. Les commentaires et les fichiers de configuration peuvent différer des originaux.
