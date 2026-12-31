<img src="docs/medidicte.png" width="72" alt="">

# MédiDicte · Clavier et dictée en français

MédiDicte propose une saisie AZERTY, le glissement et une dictée locale avec UltiMed v2.1, sur Android 10 et versions ultérieures en ARM64. Le clavier ne demande aucune permission Internet.

**Sources 0.5.4** · [Versions distribuées](https://github.com/SouSouleBarbu/MediDicte/releases) · [Crédits et licences](app/src/main/assets/NOTICE.txt)

Les APK des anciennes publications correspondent à leur propre version. Les captures suivantes illustrent l’interface 0.5.4 dans des champs de test.

<img src="docs/ponctuation.png" width="390" alt="Les 18 signes accessibles en maintenant le point"> <img src="docs/suggestions.png" width="390" alt="Choisir entre à, a et au">
<img src="docs/edition.png" width="390" alt="Sélection, édition et dictionnaire"> <img src="docs/presse-papiers.png" width="390" alt="Presse-papiers avec des entrées fictives">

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

Les six instantanés suivant la version 0.3.1 ont été reconstitués à partir des archives de sources. Les repères `sources/v…` désignent le code et n’entraînent aucune publication automatique d’APK.

- [0.5.4](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.5.4) · Ajouter les suggestions de frappe, les contacts, l’édition et le presse-papiers local.
- [0.5.3](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.5.3) · Réserver la zone de navigation Android sous les touches en portrait et en paysage.
- [0.5.2](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.5.2) · Comparer les générateurs de candidats et enrichir les outils de lecture du journal.
- [0.5.1](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.5.1) · Tenir compte des mots précédents, du contexte médical et de la dernière dictée.
- [0.5.0](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.5.0) · Intégrer le moteur de glissement français, les commandes vocales et le journal facultatif.
- [0.4.0](https://github.com/SouSouleBarbu/MediDicte/tree/sources/v0.4.0) · Réunir le clavier AZERTY, le glissement et la dictée hors ligne.
- [0.1.0 à 0.3.1](https://github.com/SouSouleBarbu/MediDicte/releases) · Versions historiques de Diclair puis de MédiDicte avec dictée et relecture.
