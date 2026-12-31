<img src="docs/medidicte.png" width="80" alt="">

# MédiDicte

Clavier de dictée médicale en français pour Android 10 et versions ultérieures, processeurs ARM 64 bits. MédiDicte transcrit la voix sur le téléphone avec **UltiMed v2.1**. Le clavier fonctionne sans réseau, sans compte et sans abonnement.

**[Télécharger MédiDicte 0.3.1](https://github.com/SouSouleBarbu/MediDicte/releases/download/v0.3.1/MediDicte-0.3.1.apk)** · [Versions et empreintes](https://github.com/SouSouleBarbu/MediDicte/releases) · [Modèle d’origine](https://huggingface.co/Olicorne/parakeet-tdt-0.6b-v3-ultra-UltiMed-v2.1-onnx) · [Crédits et licences](app/src/main/assets/NOTICE.txt)

<img src="docs/clavier.png" width="390" alt="MédiDicte en écoute dès son ouverture"> <img src="docs/dictee.png" width="390" alt="Aperçu de la dictée d’une observation fictive après une minute et vingt-six secondes">

## Mise à jour

Installer [MediDicte-0.3.1.apk](https://github.com/SouSouleBarbu/MediDicte/releases/download/v0.3.1/MediDicte-0.3.1.apk) par-dessus l’application existante. Le modèle UltiMed déjà importé reste disponible. Le nouveau caducée identifie MédiDicte dans le lanceur Android et sur le clavier. **Le micro démarre à l’ouverture du clavier** dans un champ compatible. Choisir le clavier habituel pour taper sans dicter.

## Première installation

1. Télécharger [l’APK](https://github.com/SouSouleBarbu/MediDicte/releases/download/v0.3.1/MediDicte-0.3.1.apk) (26 Mo) et [le modèle UltiMed v2.1](https://github.com/SouSouleBarbu/MediDicte/releases/download/v0.2.0/MediDicte-UltiMed-v2.1.zip) (668 Mo). Prévoir 1,5 Go libres pendant l’installation. Vérifier les empreintes avec [SHA256SUMS.txt](https://github.com/SouSouleBarbu/MediDicte/releases/download/v0.3.1/SHA256SUMS.txt).
2. Installer l’APK signé. Ouvrir MédiDicte, toucher **Importer**, sélectionner le ZIP sans le décompresser puis attendre la vérification des quatre fichiers. Le ZIP téléchargé peut ensuite être supprimé.
3. Autoriser le microphone et activer MédiDicte dans la liste des claviers. Il est possible de conserver son clavier habituel.
4. Essayer une phrase fictive dans l’écran de MédiDicte avant toute utilisation. Si le clavier habituel apparaît, ouvrir le sélecteur de clavier Android et choisir **MédiDicte**.

## Dicter dans une application

- Placer le curseur dans un champ de texte vide ou à la fin d’un paragraphe. Ouvrir le sélecteur de clavier Android, généralement au bas de l’écran. Sous Gboard, un appui long sur la barre d’espace peut aussi ouvrir la liste.
- Choisir **MédiDicte**. Le micro démarre automatiquement. Le point rouge et le compteur indiquent que la prise est en cours. Les pauses ne mettent pas fin à la dictée. Les derniers passages apparaissent dans le clavier.
- Toucher **Terminer**. Le micro s’arrête. Après transcription des derniers mots, l’observation est insérée en une seule fois dans le champ actif. Relire le résultat directement dans l’application avant de le valider. MédiDicte ne touche jamais au bouton d’envoi.
- Toucher **Annuler** pendant l’écoute ou la transcription pour ne rien écrire. Après arrêt, le micro reste coupé. **Nouvelle dictée** permet de repartir sans fermer le clavier.
- **Clavier** revient au clavier précédent. Un appui long ouvre le sélecteur. MédiDicte ne remplace pas le bouton micro propre à Gboard.
- Le micro reste coupé dans les champs de mot de passe, les champs non textuels, sur un téléphone verrouillé et en cas de sélection de texte. Déplacer le curseur, quitter le champ, masquer le clavier ou éteindre l’écran annule la dictée.

## Dictée continue

Il n’y a pas de durée fixe par prise. Le moteur travaille sur des fenêtres de 24 secondes au plus, simultanément à l’enregistrement. MédiDicte privilégie les pauses. En parole continue, deux fenêtres voisines partagent un peu d’audio autour de la coupure. Le clavier utilise les positions temporelles des mots pour assembler les passages. Il peut néanmoins se tromper à la jonction.

Garder le champ ouvert et le clavier visible jusqu’à l’insertion. Le brouillon reste en mémoire uniquement. Si le microphone est interrompu ou si le téléphone accumule six passages en attente de traitement, MédiDicte arrête la prise et signale l’interruption. Si la dictée est interrompue ou le décodage échoue, le texte incomplet est abandonné. L’application de destination peut aussi limiter la longueur du champ.

## Confidentialité et limites

L’APK demande uniquement la permission microphone. Il ne possède aucune permission Internet. Le lien du modèle utilise le navigateur externe. La dictée et le brouillon restent en mémoire, sans fichier audio ni historique. L’application qui reçoit le texte peut le conserver ou le synchroniser. MédiDicte n’assure pas la sécurité de cette application.

Cette préversion expérimentale ne bénéficie d’aucune validation clinique. Elle peut omettre, confondre ou inventer des mots, notamment dans le bruit. Contrôler particulièrement les médicaments, décimales, unités, latéralités, chiffres et négations. Ne pas s’en servir pour exécuter des prescriptions automatiquement. Respecter les règles de son établissement et éviter la captation des conversations environnantes.

## Moteur

L’application capture un signal mono PCM 16 bits à 16 kHz. ONNX Runtime 1.24.3 exécute le prétraitement NeMo 128, l’encodeur et le décodeur conjoint int8. Le décodage TDT glouton est local. Aucune règle de substitution, liste de médicaments ni réécriture générative ne s’applique au texte. Les résultats peuvent donc différer des modes corrigés d’autres interfaces.

Les poids proviennent de la [révision épinglée d’UltiMed](https://huggingface.co/Olicorne/parakeet-tdt-0.6b-v3-ultra-UltiMed-v2.1-onnx/tree/86ba5816eb64d36b58582ad75be3052f133ac6d6). Le paquet contient à sa racine `nemo128.onnx`, `vocab.txt`, les deux fichiers ONNX de `int8/`, `config.json` et `NOTICE.txt`. Les tailles et empreintes des fichiers utilisés sont vérifiées avant activation. Le code de l’application et les poids sont distribués séparément.

## Développement

Utiliser JDK 17, le SDK Android 35 et le wrapper Gradle fourni.

```sh
./gradlew testReleaseUnitTest assembleDebug
```

Sous Windows, utiliser `gradlew.bat`. La variante de développement porte le suffixe `.debug`. La commande `./gradlew assembleRelease` produit un APK non signé.

### Publication automatique

Sur le poste de publication Windows, préparer les modifications dans `main`, augmenter `versionCode` et `versionName` dans `app/build.gradle` et valider les fichiers avec Git. Des notes de version peuvent être ajoutées dans `docs/releases/vX.Y.Z.md`. Utiliser PowerShell 7 avec Git Credential Manager, le SDK Android dans `ANDROID_HOME` et les Build Tools 35.0.0.

```powershell
./tools/Release.ps1 -CheckOnly
./tools/Release.ps1
```

Le script officiel utilise trois chemins locaux fournis par `MEDIDICTE_KEYSTORE`, `MEDIDICTE_PASSWORD_FILE` et `MEDIDICTE_LINEAGE` ou par les paramètres correspondants. La preuve de rotation est également intégrée à l’APK officiel. Ne jamais déposer de clé privée ni de mot de passe dans le dépôt. L’option `-CheckOnly` lance les tests, la compilation et les contrôles de signature sans envoyer de version. L’option `-TestedApk` permet de publier le fichier déjà testé sur téléphone après comparaison avec la compilation, hors métadonnées de révision Git.

La commande de publication envoie le code source, prépare le brouillon et y joint l’APK signé localement. Elle pousse ensuite le tag `vX.Y.Z`. [GitHub Actions](https://github.com/SouSouleBarbu/MediDicte/actions/workflows/release.yml) vérifie le commit, le nom, la version, les certificats et les empreintes des fichiers. Elle ajoute `SHA256SUMS.txt` et publie la préversion avec les archives du code source. Le modèle de la 0.2.0 est réutilisé. Un tag seul sans brouillon valide ne déclenche aucune publication publique. En cas d’interruption après le tag, relancer le workflow pour ce tag dans Actions.

### Copie automatique dans Google Drive

Sur le poste de publication, définir une fois le chemin local de la racine de « Mon Drive » avec `git config --local medidicte.driveRoot "CHEMIN_DE_MON_DRIVE"`. L’option `-DriveRoot` ou la variable `MEDIDICTE_DRIVE_ROOT` permet aussi de définir ce chemin. Google Drive pour ordinateur doit être en cours de synchronisation. Aucune autorisation Google n’est envoyée à GitHub.

Après confirmation de la publication sur GitHub, le script copie l’APK signé et vérifie son empreinte SHA-256 dans le dossier synchronisé. Il retire ensuite de cette racine les anciens APK de l’application dont le nom, la version, la taille et l’empreinte correspondent aux publications GitHub. Les sous-dossiers sont ignorés. Une vérification avec `-CheckOnly` ne touche pas à Drive.

En cas d’interruption après publication, reprendre uniquement la synchronisation avec `./tools/SyncDrive.ps1 -DriveRoot "CHEMIN_DE_MON_DRIVE" -Apk "CHEMIN_DE_L_APK" -Tag vX.Y.Z`. Le script refuse de republier une ancienne version ou d’écraser un fichier différent.

### Essai sur téléphone de développement

Le module d’instrumentation est séparé de l’application. Préparer localement une voix fictive au format PCM signé 16 bits little-endian, mono, 16 kHz, sans en-tête, dans `app/src/androidTest/assets/medidicte-test.pcm`. Ce fichier de test est ignoré par Git. Employer une phrase fictive contenant « apixaban », « thrombose », « dyspnée », « créatininémie » et « cent vingt-cinq millimoles ». Ne jamais employer de données patient.

Compiler `assembleReleaseAndroidTest` avec la même signature que l’application de test. Sur un appareil de développement où le modèle a été importé, installer les deux APK puis exécuter `adb shell am instrument -w org.diclair.ime.test/org.diclair.ime.LocalCheck`. Pour le test de dictée continue, ajouter avant compilation un deuxième fichier de synthèse nommé `observation.pcm` dans le même dossier. Prévoir 70 à 100 secondes de voix et les repères vérifiés par `KeyboardCheck.verifyContinuous`. Le test reproduit la lecture en temps réel, vérifie l’ordre des repères, la restitution du dernier passage, le démarrage automatique, l’annulation et l’insertion directe dans un éditeur isolé. Les tests ne sollicitent pas le micro et ne constituent pas une évaluation clinique.
