# Lire les exports de MédiDicte sous Windows

## Mode USB en clair de la version 0.5.6

Le script **Synchroniser-Journaux.ps1** copie les lots JSONL et les bilans JSON déjà exportés par le Pixel. Il ne supprime pas les fichiers du téléphone et ne remplace jamais une copie existante. Il vérifie les empreintes des fichiers. Les lots sont lisibles sans clé et peuvent contenir des informations sensibles. Ne partage pas le dossier. Désactiver la synchronisation ne supprime pas les copies existantes.

Lance le script avec PowerShell 7.4 ou plus récent. Les paramètres **-Serie**, **-Destination** et, si nécessaire, **-Adb** indiquent le Pixel autorisé, le dossier Drive privé existant sur ton ordinateur et le chemin du programme adb.exe. **-Source** limite la copie à l’identifiant d’export du téléphone, le premier groupe de 12 caractères du nom du lot. La tâche de synchronisation de ce PC utilise ce filtre.

**Bilan-Journaux.py** lit les fichiers du dossier et n'affiche que des statistiques. Lance ce script avec Python 3 et le chemin du dossier comme unique argument. La semaine couvre les sept derniers jours. Les événements d’un même geste sont réunis. Les retouches ne prouvent pas à elles seules une erreur.

## Mode archives chiffrées

Les fichiers **.mdlog** sont chiffrés. Une fois déchiffrés, les fichiers **.jsonl** peuvent contenir des mots médicaux, des corrections personnelles, des mots précédant un geste et des mots déjà dictés. Garde-les dans un dossier privé hors synchronisation. N’utilise Drive que pour les lots chiffrés et si ton usage le permet. Ne mets jamais la clé dans ce dossier.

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

## 3. Examiner les gestes et leur contexte

Ouvre **Journal-MediDicte.html** dans un navigateur récent. Choisis **Ouvrir des journaux** et sélectionne ensemble les JSONL à consulter. Le lecteur fonctionne localement. Il ne crée pas de copie supplémentaire. **Fermer les données** vide la vue et les champs de recherche. Ferme ensuite l’onglet. Les fichiers déchiffrés restent sur ton disque.

Sélectionne un geste. La fiche indique les aides actives quand cette information figure dans le lot. Si tu as autorisé **Contexte du glissement** dans les réglages du journal Android, elle peut également afficher les informations suivantes.

- **Mots précédents** reprend, dans l’ordre, jusqu’à deux mots normalisés avant le curseur. Une liste vide signifie qu’aucun mot précédent n’a été enregistré pour ce geste.
- **Domaine détecté** indique le classement automatique de la phrase en neutre, clinique ou médicament. Il peut être erroné.
- **Mémoire vocale** indique si la mémoire était active et contenait au moins un mot éligible de cinq lettres ou plus dans le champ courant.
- **Candidats déjà dictés** réunit les mots communs à cette mémoire et à la liste complète des candidats du geste, dans l’ordre du classement avant prise en compte du contexte. Un mot peut donc apparaître ici sans figurer dans les trois suggestions visibles. Sa présence ne garantit pas que tu l’as choisi.

Le filtre **Contexte du geste** permet notamment de retrouver les gestes du domaine clinique ou ceux qui ont un candidat déjà dicté. La recherche **Mot ou contexte** couvre également les mots précédents et les candidats déjà dictés. Efface le filtre de contexte pour revoir aussi les corrections vocales.

Les anciens journaux restent lisibles. **Contexte absent des lots ouverts** peut indiquer un ancien lot, une collecte désactivée ou un geste dont le résultat est dans un autre fichier. Ce statut est distinct d’un domaine neutre. Charge les lots voisins ensemble si besoin.

Pour traiter les données par programme, associe les événements `gesture` et `gesture_result` de mêmes `source` et `id`. Le lecteur accepte `context` sur l’un ou l’autre et complète chaque champ dans l’ordre de `seq`. L’objet peut contenir `previous`, `domain` (0 neutre, 1 clinique, 2 médicament), `voiceAvailable` et `spokenMatches`. L’entier `contextOptions` de `gesture` donne les réglages du clavier. Additionne 1 pour les mots précédents, 2 pour le domaine et 4 pour la mémoire vocale. Ces réglages ne suffisent pas à reconstituer les mots d’un ancien lot.

## 4. Option de copie quotidienne via USB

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
