# Diclair

Clavier de dictée médicale en français pour Android 10 et versions ultérieures, processeurs ARM 64 bits. Diclair transcrit la voix sur le téléphone avec **UltiMed v2.1**. Le clavier fonctionne sans réseau, sans compte et sans abonnement.

[**Télécharger la préversion 0.1.0**](https://github.com/SouSouleBarbu/Diclair/releases/tag/v0.1.0) · [Modèle d’origine](https://huggingface.co/Olicorne/parakeet-tdt-0.6b-v3-ultra-UltiMed-v2.1-onnx) · [Crédits et licences](app/src/main/assets/NOTICE.txt)

<img src="docs/clavier.png" width="420" alt="Clavier Diclair prêt à dicter hors ligne">

## Première installation

1. Sur la page de la version, télécharger `Diclair-0.1.0.apk` (26 Mo) et `Diclair-UltiMed-v2.1.zip` (668 Mo). Prévoir 1,5 Go libres pendant l’installation. Vérifier les empreintes avec `SHA256SUMS.txt`.
2. Installer l’APK signé. Ouvrir Diclair, toucher **Importer**, sélectionner le ZIP sans le décompresser puis attendre la vérification des quatre fichiers. Le ZIP téléchargé peut ensuite être supprimé.
3. Autoriser le microphone et activer Diclair dans la liste des claviers. Il est possible de conserver son clavier habituel.
4. Essayer une phrase fictive dans l’écran de Diclair avant toute utilisation. Si le clavier habituel apparaît, ouvrir le sélecteur de clavier Android et choisir **Diclair**.

## Dicter dans une application

- Placer le curseur dans un champ de texte vide ou à la fin d’un paragraphe. Ouvrir le sélecteur de clavier Android, généralement au bas de l’écran. Sous Gboard, un appui long sur la barre d’espace peut aussi ouvrir la liste.
- Toucher **Dicter**, puis **Terminer**. La prise s’arrête à 30 secondes. Le premier chargement peut prendre plusieurs secondes. Une nouvelle prise peut être lancée après insertion.
- Relire le texte brut. Le surlignage attire l’attention sur certains nombres, unités et négations. Il ne valide pas les valeurs et ne change aucun mot. **Insérer** envoie le texte au champ actif. **Rejeter** efface le brouillon. Relire le résultat dans l’application de destination avant validation.
- **Clavier** revient au clavier précédent. Un appui long ouvre le sélecteur. Diclair ne remplace pas le bouton micro propre à Gboard.
- Les mots de passe et les champs non textuels sont exclus. Déplacer le curseur ou quitter le champ annule la dictée.

## Confidentialité et limites

L’APK demande uniquement la permission microphone. Il ne possède aucune permission Internet. Le lien du modèle utilise le navigateur externe. La dictée et le brouillon restent en mémoire, sans fichier audio ni historique. L’application qui reçoit le texte peut le conserver ou le synchroniser. Diclair n’assure pas la sécurité de cette application.

Cette préversion expérimentale ne bénéficie d’aucune validation clinique. Elle peut omettre, confondre ou inventer des mots, notamment dans le bruit. Contrôler particulièrement les médicaments, décimales, unités, latéralités, chiffres et négations. Ne pas s’en servir pour exécuter des prescriptions automatiquement. Respecter les règles de son établissement et éviter la captation des conversations environnantes.

## Moteur

L’application capture un signal mono PCM 16 bits à 16 kHz. ONNX Runtime 1.24.3 exécute le prétraitement NeMo 128, l’encodeur et le décodeur conjoint int8. Le décodage TDT glouton est local. Aucune règle de substitution, liste de médicaments ni réécriture générative ne s’applique au texte. Les résultats peuvent donc différer des modes corrigés d’autres interfaces.

Les poids proviennent de la [révision épinglée d’UltiMed](https://huggingface.co/Olicorne/parakeet-tdt-0.6b-v3-ultra-UltiMed-v2.1-onnx/tree/86ba5816eb64d36b58582ad75be3052f133ac6d6). Le paquet contient à sa racine `nemo128.onnx`, `vocab.txt`, les deux fichiers ONNX de `int8/`, `config.json` et `NOTICE.txt`. Les tailles et empreintes des fichiers utilisés sont vérifiées avant activation. Le code de l’application et les poids sont distribués séparément.

## Développement

Utiliser JDK 17, le SDK Android 35 et le wrapper Gradle fourni.

```sh
./gradlew testReleaseUnitTest assembleDebug
```

Sous Windows, utiliser `gradlew.bat`. La variante de développement porte le suffixe `.debug`. Pour sa propre distribution, définir `DICLAIR_KEYSTORE` et `DICLAIR_STORE_PASSWORD`, avec une clé d’alias `diclair`, puis exécuter `./gradlew assembleRelease`. Les clés de signature ne font pas partie du dépôt.

### Essai sur téléphone de développement

Le module d’instrumentation est séparé de l’application. Préparer localement une voix fictive au format PCM signé 16 bits little-endian, mono, 16 kHz, sans en-tête, dans `app/src/androidTest/assets/diclair-test.pcm`. Ce fichier de test est ignoré par Git. Employer une phrase fictive contenant « apixaban », « thrombose », « dyspnée », « créatininémie » et « cent vingt-cinq millimoles ». Ne jamais employer de données patient.

Compiler `assembleReleaseAndroidTest` avec la même signature que l’application de test. Sur un appareil de développement où le modèle a été importé, installer les deux APK puis exécuter `adb shell am instrument -w org.diclair.ime.test/org.diclair.ime.LocalCheck`. Les mesures portent sur un seul échantillon de synthèse. Elles ne constituent pas une évaluation médicale.
