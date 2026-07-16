# Product Brief : Minuteur de Boxe & Musique (Code Name: PunchTimer)

## 1. Concept et Proposition de Valeur (USP)

L'idée centrale : Un chronomètre d'entraînement fractionné (Boxe, HIIT, Tabata) conçu spécifiquement pour les sportifs qui écoutent de la musique.
Le différenciateur (USP) : Contrairement aux minuteurs classiques, l'application interagit intelligemment avec le lecteur audio du téléphone (Spotify, Deezer, Apple Music) :
- Baisse du volume musical (Ducking) lors des avertissements (ex: 10 secondes restantes).
- Mise en pause de la musique pendant les phases de repos et reprise automatique lors des phases d'effort (ou inversement selon la préférence).

## 2. Architecture Technique (Android / Kotlin / Jetpack Compose)

### A. Gestion du Temps et Arrière-plan
- Moteur principal : Utilisation obligatoire d'un Foreground Service. Cela immunise le minuteur contre le mode veille (Doze) d'Android lorsque l'écran est verrouillé.
- Notification persistante : Affichage de l'état de l'entraînement en direct sur l'écran de verrouillage. Utilisation d'un PendingIntent (avec le flag FLAG_SINGLE_TOP) pour permettre à l'utilisateur de rouvrir l'app en un clic.
- Source de vérité : Un Repository (Singleton) contenant des StateFlow pour le temps restant et l'état actuel. Le Service met à jour le flux, et l'interface (Jetpack Compose) l'observe passivement en temps réel.

### B. Gestion Audio et Effets Sonores
- Sons courts (Bips, Gong) : Préchargement des fichiers locaux (dans res/raw) via SoundPool pour garantir une lecture instantanée sans latence (zéro délai de décodage).
- Contrôle de la musique tierce :
  - Simulation de commandes matérielles via AudioManager (KEYCODE_MEDIA_PAUSE et KEYCODE_MEDIA_PLAY) pour contrôler les lecteurs comme Spotify sans nécessiter de SDK propriétaire.
  - Utilisation de AudioFocusRequest (avec l'option DUCK) pour baisser poliment le volume général pendant le retentissement du gong ou des bips de transition.

## 3. Stratégie de Monétisation (Modèle Freemium)
L'application sera gratuite mais financée par l'attention, avec une option de confort payante.

### A. Version Gratuite (Google AdMob)
- Bannière (AdView) : Placée discrètement en bas de l'écran principal du minuteur pour générer des revenus passifs sans casser l'UX.
- Interstitiel (Plein écran) : Déclenché uniquement à la fin de l'entraînement (écran de résumé/félicitations) pour ne jamais interrompre l'effort du sportif.

### B. Version Premium (Google Play Billing Library)
- Modèle : Achat unique In-App (One-time purchase), type "Premium Unlock" (ex: 2,99€).
- Mécanique : Interrogation des serveurs Google au lancement pour vérifier le statut de l'achat, stocké ensuite dans un StateFlow global pour masquer les encarts AdMob de l'UI Compose. (Nécessite de bien implémenter l'acknowledgePurchase pour éviter les remboursements automatiques).

## 4. Marketing et ASO (App Store Optimization)

### A. Identité Visuelle et Nom
- Nom ASO (Store) : PunchTimer - Minuteur Boxe & Musique (Intègre la marque, le mot-clé d'action et le différenciateur clé).
- Nom d'affichage (OS) : PunchTimer (Moins de 12 caractères pour éviter la troncature sur l'écran d'accueil).
- Package & Repo : com.domaine.punchtimer / punch-timer-android.
- Icône : Création d'une métaphore visuelle forte (ex: un chronomètre dont l'aiguille est une note de musique, ou un gant de boxe avec un casque audio).

### B. Optimisation de la Fiche Play Store
- Description courte (80 caractères) : Focus absolu sur l'USP : "Le seul chrono de boxe qui gère le volume de votre musique (Spotify, Deezer)."
- Captures d'écran : Utilisation de mockups (Screenshot Design). La capture #2 doit obligatoirement illustrer la fonction de contrôle musical avec un texte explicite.
- Localisation (Hack ASO) : Traduction de la fiche (titre et descriptions) dans les 10 langues majeures pour capter le trafic mondial sur un outil utilitaire universel.

### C. Stratégie de Notation (In-App Review API)
- Déclenchement intelligent : Utilisation de l'API native ReviewManagerFactory pour demander une note.
- Timing : Jamais au démarrage. Exclusivement déclenché sur l'écran de résumé après des jalons de succès clés (ex: à la fin du 3ème, 15ème et 50ème entraînement terminé).
