# Prédiction du mot suivant

Les deux fichiers TSV contiennent des textes fictifs. Le lot blind.tsv a servi à la mise au point (82 textes). Le lot validation.tsv a été évalué après fixation de la règle 0.6.16 (120 textes). Ces deux lots sont désormais connus. Conserver un nouveau lot séparé pour toute nouvelle optimisation.

Les codes C et M indiquent le registre attendu, courant ou médical. CM et MC correspondent à deux segments successifs. Le délimiteur <<>> devient un espace. Seul le préfixe avant la cible est disponible dans NextMode.

Prepare.java fonctionne sur le PC avec les classes de l’application et NextPositions.java. Le générateur utilise un export de messages envoyés déjà filtrés, un manifeste des textes de référence et le lexique. Les vrais messages, le manifeste et les profils restent hors de l’archive. Générer les entrées dans un dossier de travail privé vide.

Le test AdaptiveCheck lit les profils de comptages WhatsApp.hist, Sms.hist et SMS-Train.hist, le lot chiffré bank.gcm et un seul fichier fictif sous le nom blind.tsv par passage. Seul le test instrumenté du paquet isolé org.diclair.ime.verification accepte les entrées de mesure. Le résultat NextScores.json est agrégé. Rejouer successivement les deux lots, comparer les scores obtenus et compter une seule fois les SMS et les références. Retirer les fichiers temporaires et la clé de session à la fin du test.

Le contrôle NextWordCheck.adaptiveEditor utilise uniquement une saisie et un profil fictifs dans le processus isolé.
