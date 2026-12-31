# Lire les exports de MédiDicte sous Windows

Les fichiers **.mdlog** sont chiffrés. Une fois déchiffrés, les fichiers **.jsonl** peuvent contenir des mots médicaux et des corrections personnelles. Garde-les dans un dossier privé hors synchronisation. N’utilise Drive que pour les lots chiffrés et si ton usage le permet. Ne mets jamais la clé dans ce dossier.

## 1. Récupérer les lots du téléphone

Dans les réglages du journal de MédiDicte, choisis les enregistrements à conserver et la destination. Si tu utilises le dossier du téléphone, retrouve les fichiers dans **Documents/MediDicte**. Copie-les par USB avec l’Explorateur Windows, ou utilise le script facultatif ci-dessous. Si tu as déjà choisi un dossier synchronisé depuis Android, inutile de configurer une seconde copie.

Récupère la clé d’export de chaque appareil dans MédiDicte. Conserve une copie séparée, par exemple dans un gestionnaire de mots de passe, avant toute désinstallation. Le code de douze caractères après « MediDicte- » dans le nom des lots distingue les deux sources. Conserve les noms d’origine pour traiter un dossier entier.

## 2. Déchiffrer uniquement sur ton PC

Ouvre **PowerShell 7.4 ou plus récent** dans le dossier contenant les scripts. Crée un dossier de sortie sur un disque local NTFS, distinct du dossier contenant les fichiers chiffrés. Adapte les deux chemins de cet exemple.

~~~powershell
New-Item -ItemType Directory -Path "$env:LOCALAPPDATA\MediDicte\Prive" -Force
.\Lire-MediDicte.ps1 -Source "D:\Sauvegardes\MediDicte" -Sortie "$env:LOCALAPPDATA\MediDicte\Prive"
~~~

Tous les lots à lire doivent déjà être accessibles localement. Le script demande la clé en saisie masquée pour chaque source ayant de nouveaux lots. Saisis les 44 caractères, y compris le signe égal à la fin. Pour limiter le traitement à un appareil, ajoute par exemple `-Appareil abcdef123456`. Pour déchiffrer un seul fichier, même renommé, donne le chemin complet du fichier .mdlog comme source.

Le lecteur authentifie et vérifie chaque lot avant d’écrire un fichier JSONL en accès privé pour ton compte Windows. Il refuse les fichiers endommagés et les mauvaises clés. Les fichiers de sortie existants sont ignorés sans vérification. Pour vérifier à nouveau une sauvegarde, choisis un dossier de sortie vide.

Pour l’analyse, déduplique chaque événement par le couple **source et seq**. Un export intégral peut reprendre les événements déjà envoyés. Pour retrouver le dernier état d’un geste ou d’un mot, groupe par **source et id**, puis trie par **seq** numérique. Une absence de correction observée ne prouve pas que le mot était juste.

## 3. Option de copie quotidienne via USB

Cette option sert si un PC autorisé dispose déjà de **Google Drive pour ordinateur** et d’un téléphone configuré pour le débogage USB. Le téléphone doit exporter vers **Documents/MediDicte**. Utilise uniquement un poste de confiance. La copie manuelle par transfert de fichiers suffit également.

Avec le téléphone branché, lance ces commandes depuis le dossier des scripts. Remplace la valeur de série par celle de ton téléphone affichée avec l’état « device ». Indique un dossier dédié déjà créé et privé. Pour un autre emplacement du SDK Android, précise aussi `-Adb "C:\chemin\platform-tools\adb.exe"`.

~~~powershell
& "$env:ANDROID_HOME\platform-tools\adb.exe" devices
.\Copier-MediDicte.ps1 -Serie SERIE_DU_TELEPHONE -Destination "G:\Mon Drive\MediDicte-prive"
~~~

Le script copie uniquement les lots portant les noms d’origine et l’en-tête MDLOG1. Il compare les empreintes des copies et ne supprime aucun fichier du téléphone. La vérification cryptographique par clé se fait ensuite pendant la lecture. Le client Drive du PC gère la synchronisation du dossier choisi.

Pour automatiser cette même commande, ouvre le **Planificateur de tâches** de Windows et crée une tâche de base par téléphone. Choisis une heure quotidienne où le téléphone est généralement branché. Exécute la tâche avec ta session ouverte, sans privilèges élevés.

- Dans « Programme », indique le chemin de PowerShell 7 obtenu avec `(Get-Command pwsh).Source`.
- Dans « Arguments », adapte la ligne suivante.

~~~text
-NoProfile -NonInteractive -File "C:\chemin\Copier-MediDicte.ps1" -Serie SERIE_DU_TELEPHONE -Destination "G:\Mon Drive\MediDicte-prive"
~~~

Si le téléphone est débranché ou le dossier absent, la copie attendra la prochaine exécution réussie. Tu peux aussi relancer la commande manuellement. Pour arrêter la copie automatique, désactive la tâche dans le Planificateur. Le réglage d’export Android se désactive séparément sur le téléphone. Aucune tâche Windows n’est créée par les scripts fournis.
