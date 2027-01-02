<img src="docs/medidicte.png" width="72" alt="">

# MédiDicte · Clavier et dictée en français

MédiDicte propose une saisie AZERTY, le glissement et une dictée locale avec UltiMed v2.1, sur Android 10 et versions ultérieures en ARM64. Le clavier ne demande aucune permission Internet.

**Sources 0.6.21** · [Versions distribuées](https://github.com/SouSouleBarbu/MediDicte/releases) · [Crédits et licences](app/src/main/assets/NOTICE.txt)

Les APK des anciennes publications correspondent à leur propre version. Les captures suivantes illustrent l’interface 0.5.4 dans des champs de test.

<img src="docs/ponctuation.png" width="390" alt="Les 18 signes accessibles en maintenant le point"> <img src="docs/suggestions.png" width="390" alt="Choisir entre à, a et au">
<img src="docs/edition.png" width="390" alt="Sélection, édition et dictionnaire"> <img src="docs/presse-papiers.png" width="390" alt="Presse-papiers avec des entrées fictives">

## Depuis la version 0.5.4

Le clavier s’adapte aux champs numériques, aux courriels et aux adresses web. Il gère la correction grammaticale, le déplacement du curseur depuis la barre d’espace et la retouche d’un mot au toucher. Un panneau défilant regroupe les émojis récents et les catégories.

En glissant sur **L A B A S**, on peut écrire « là-bas ». Avec les accents et la correction activés, « labas » suivi d’une espace est également corrigé. Les formes ambiguës peuvent rester dans le bandeau des propositions.

La dictée prend en charge les corrections vocales, la pause, l’épellation et l’annulation de corrections automatiques. Le profil de rédaction et les préférences s’apprennent localement. Les archives personnelles et les journaux peuvent contenir des données sensibles. Les exports en clair doivent rester dans un emplacement privé.

## Utilisation

- **Frappe et glissement** · Les majuscules de début de phrase s’appliquent aux deux modes. Après un mot glissé, taper une lettre insère un espace. Les suggestions de frappe permettent entre autres de choisir entre « a » et « à ».
- **Accents et ponctuation** · Maintenir une lettre 200 ms pour accéder aux accents. Maintenir le point pour ouvrir la grille de 18 signes. Relâcher pour la virgule ou glisser vers un autre signe.
- **Édition** · Les quatre carrés ouvrent les commandes de sélection, de copie, d’annulation et de rétablissement. Glisser vers la gauche sur la touche d’effacement pour supprimer des mots.
- **Dictée** · Autoriser le micro pour dicter, choisir MédiDicte comme clavier puis toucher le microphone. Relire le texte avant de le valider. Les commandes de ponctuation et d’abréviations sont facultatives.
- **Contacts** · L’option « Noms de mes contacts » demande l’autorisation Contacts. L’index en mémoire utilise les prénoms, les noms et, à défaut, le nom affiché. Les homonymes peuvent donner lieu à des erreurs.
- **Presse-papiers** · Une fois activé, l’historique chiffré conserve les nouvelles copies de texte accessibles sur le téléphone jusqu’à leur suppression manuelle. Les copies signalées comme sensibles sont ignorées. Désactiver la collecte laisse les copies existantes en place. « Vider » permet de les supprimer.

## Confidentialité

Le carnet, le presse-papiers et le journal ont des contrôles distincts. Le journal peut conserver des tracés, des mots, leurs corrections et des indices de contexte si les options correspondantes sont activées. Un transfert vers un dossier synchronisé dépend de la destination choisie. Les filtres ne garantissent pas l’anonymat. Désactiver le journal et l’historique des copies lors de la saisie de données confidentielles. Une application externe peut conserver les textes qu’elle reçoit.

La transcription et les suggestions peuvent contenir des erreurs. Ce prototype n’a pas fait l’objet d’une validation clinique.

## Construire le clavier

Le dépôt conserve le réseau générique et le lexique français. Les poids personnels, les profils de calibration, les fiches de contacts, les tracés, les enregistrements et les clés de signature sont exclus. L’édition générique utilise le réseau de référence pour les deux voies du décodeur. Ses résultats peuvent différer de ceux d’un modèle personnalisé.

1. Installer un JDK 17 et le SDK Android 35. Configurer `ANDROID_HOME`.
2. Pour la dictée, déposer [MediDicte-UltiMed-v2.1.zip](https://github.com/SouSouleBarbu/MediDicte/releases/download/v0.2.0/MediDicte-UltiMed-v2.1.zip) tel quel sous `app/src/main/assets/` avant la compilation. Vérifier son empreinte SHA-256 `eb67f6f5b132cb10ed9c351a272cacf5d44040fab233f53070b2db3e05ebc0ad`.
3. Lancer `./gradlew :app:testReleaseUnitTest :app:assembleDebug` ou, sous Windows, `.\gradlew.bat :app:testReleaseUnitTest :app:assembleDebug`. L’APK de débogage est produit dans `app/build/outputs/apk/debug/`.
4. Installer l’APK de débogage, ouvrir l’application, activer le clavier dans Android et l’essayer dans un champ sans informations personnelles.

La bibliothèque native ARM64 est fournie avec les sources C++. Pour la régénérer, utiliser `tools/Glide.ps1` avec le NDK r27d. Certains tests instrumentés nécessitent des jeux de test externes. Le code des lecteurs et outils du journal est sous `tools/`.

## Historique

Les instantanés suivant la version 0.3.1 proviennent des archives de sources génériques ou de la conversion d’archives privées en code générique. La version 0.6.17 a été reconstituée à partir des sources adjacentes et des résultats de compilation. Les neuf classes issues des cinq fichiers Java reconstitués ont été vérifiées octet par octet sur la variante de test, avant la suppression des éléments privés. Les commentaires et les fichiers de configuration peuvent différer des originaux. Les repères `sources/v…` désignent le code et n’entraînent aucune publication automatique d’APK.

- [0.6.21](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.6.21) · Proposer les mots composés en frappe, au toucher et par glissement.
- [0.6.20](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.6.20) · Parcourir les émojis par catégorie et retrouver les plus récents.
- [0.6.19](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.6.19) · Ajouter un accès rapide aux émojis.
- [0.6.18](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.6.18) · Reconnaître les applications médicales.
- [0.6.17](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.6.17) · Adapter le classement aux messageries et aux sites médicaux.
- [0.6.16](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.6.16) · Adapter les suggestions au contexte.
- [0.6.15](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.6.15) · Distinguer les priorités du profil d’écriture.
- [0.6.14](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.6.14) · Importer localement les messages envoyés pour personnaliser les suggestions.
- [0.6.13](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.6.13) · Choisir le clavier ou la dictée à l’ouverture.
- [0.6.12](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.6.12) · Corriger la dictée selon la confiance et apprendre des annulations.
- [0.6.11](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.6.11) · Ajouter les observations longues et les corrections phonétiques.
- [0.6.10](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.6.10) · Comparer des dictées avec sa propre voix.
- [0.6.9](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.6.9) · Enrichir le vocabulaire médical de la dictée.
- [0.6.8](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.6.8) · Ma voix et adaptation du clavier.
- [0.6.7](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.6.7) · Pause et épellation vocale.
- [0.6.6](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.6.6) · Aide aux commandes de dictée.
- [0.6.5](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.6.5) · Correction vocale à la volée.
- [0.6.4](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.6.4) · Corriger un mot au toucher.
- [0.6.3](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.6.3) · Sélection par glissement.
- [0.6.2](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.6.2) · Mes suggestions et remplacements personnels.
- [0.6.1](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.6.1) · Déplacement du curseur sur la barre d’espace.
- [0.6.0](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.6.0) · Correction grammaticale contextuelle.
- [0.5.9](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.5.9) · Correction automatique des fautes de frappe.
- [0.5.8](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.5.8) · Mot suivant et accents automatiques.
- [0.5.7](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.5.7) · Espacement français.
- [0.5.6](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.5.6) · Apprentissage personnalisé.
- [0.5.5](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.5.5) · Clavier adapté au champ de saisie.
- [0.5.4](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.5.4) · Ajouter les suggestions de frappe, les contacts, l’édition et le presse-papiers local.
- [0.5.3](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.5.3) · Réserver la zone de navigation Android sous les touches en portrait et en paysage.
- [0.5.2](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.5.2) · Comparer les générateurs de candidats et enrichir les outils de lecture du journal.
- [0.5.1](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.5.1) · Tenir compte des mots précédents, du contexte médical et de la dernière dictée.
- [0.5.0](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.5.0) · Intégrer le moteur de glissement français, les commandes vocales et le journal facultatif.
- [0.4.0](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.4.0) · Réunir le clavier AZERTY, le glissement et la dictée hors ligne.
- [0.1.0 à 0.3.1](https://github.com/SouSouleBarbu/MediDicte/releases) · Versions historiques de Diclair puis de MédiDicte avec dictée et relecture.
