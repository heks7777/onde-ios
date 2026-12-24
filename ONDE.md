# Onde • Orbite

Version dérivée de Metrolist 14.2.0, modifiée le 23 décembre 2026. Licence GPL-3.0 conservée. Ce travail indépendant ne constitue pas une version officielle de Metrolist.

## Interface
Le code Compose commun se trouve dans shared/src/commonMain/kotlin/com/metrolist/shared/ui. Le fichier theme/Orbite.kt définit les couleurs, la marque et les illustrations. Le thème est utilisé par le module Android et par le thème multiplateforme. Les écrans HomeContent, ArtistScreen, AlbumContent, PlaylistContent, SearchContent et LibraryContent, le mini-lecteur et PlayerScreen ont été adaptés. Les ressources graphiques originales générées pour ce projet sont incluses sous shared/src/commonMain/composeResources/drawable. Les visuels promotionnels de Gims ne sont pas des pochettes officielles. Les autres écrans, menus, commandes et crédits proviennent de Metrolist.

En mode compact, la pochette est entourée du nuage de bulles quel que soit le fond. L’accueil principal sur téléphone présente Gims et la sélection Orbite. La mise en page large et les onglets filtrés conservent les contenus du catalogue. La disponibilité des chansons dépend de YouTube Music. L’écran de verrouillage est géré par le système du téléphone.

## Android
Le nom de l’application est Onde FOSS. L’identifiant fr.onde.player.foss et le certificat de la précédente édition sont conservés pour une mise à jour sans désinstallation. Le code de version de la V2 est 160. La clé privée est exclue des sources.

Installer le JDK 25, les plateformes et outils Android indiqués dans docs/development.md, Android SDK 37.2, Build Tools 36.0.0, NDK 30.0.16248370 et CMake 4.1.2. Depuis le dossier racine, lancer bash gradlew :androidApp:assembleFossRelease. Pour la signature avec un nouveau certificat, voir les variables KEYSTORE_PATH, KEYSTORE_PASSWORD, KEY_ALIAS et KEY_PASSWORD. Une autre clé ne peut pas mettre à jour l’installation signée par Onde.

Option utilisée dans l’environnement Linux de travail pour réutiliser les deux bibliothèques Opus ARM de la même version officielle. Télécharger Metrolist-foss.apk depuis https://github.com/MetrolistGroup/Metrolist/releases/tag/v14.2.0 et exécuter les commandes suivantes à la racine du dossier.
    
    echo 'a6441aa41b2be4b6b3aa55eb396533006c6d10a094abf971a0046ab1160d7a30  Metrolist-foss.apk' | sha256sum -c -
    for abi in armeabi-v7a arm64-v8a; do
      mkdir -p "opusDecoder/build/opus-jniLibs/$abi"
      unzip -p Metrolist-foss.apk "lib/$abi/libopusV2JNI.so" > "opusDecoder/build/opus-jniLibs/$abi/libopusV2JNI.so"
    done
    bash gradlew :androidApp:assembleFossRelease -PondePrebuiltOpus

Les sous-modules sont fournis intégralement. metroproto correspond à c65557e90e90c23e62101e69bbdc98af9f6c7ce5 et libopus à a8b2545eec71e0f53ecead2d583e7b6baa42684d.

## iOS
Le code partagé est inclus, avec la cible iOS et le widget. Une compilation macOS reste nécessaire. Sur un Mac Apple Silicon équipé de Xcode et du JDK 25, lancer bash Construire-Orbite-iOS.command. Le script utilise scripts/build_ios.sh, contrôle le paquet et génère dist/Onde-Orbite-v3.ipa pour AltStore Classic. Un workflow manuel est disponible dans .github/workflows/onde.yml. Il doit être déclenché dans un dépôt personnel avec un exécuteur macOS. Ce workflow et la compilation Xcode n’ont pas été exécutés sous Linux. Seules les configurations ont été contrôlées. Le fichier README.md décrit le projet d’origine.

## Animation audio de la version 159

Le lecteur compact avec fond uni utilise les 18 bandes de l’analyseur AudioSpectrumMeter. Une hausse rapide de l’énergie, surtout dans les graves, fait pulser l’anneau et intensifie le halo. La vitesse du point dépend des basses et des attaques. Le mini-lecteur standard affiche cinq groupes de fréquences. La mesure est locale et ne nécessite aucune permission de microphone. Le traitement peut désactiver temporairement le décodage audio matériel déporté. La mise en pause et la sortie de l’écran actif arrêtent l’analyse d’Orbite. Les sorties distantes sans signal audio local ne permettent pas cette animation.

Le test scripts/orbite/PulseCheck.kt se compile sur JVM avec les fichiers AudioSpectrumMeter.kt, BubbleCloud.kt et OrbitPulse.kt, kotlinx-coroutines-core et atomicfu. Il vérifie deux cadences à 44,1 et 48 kHz, le retour au silence et la séparation des aigus.

## Nuage de bulles (version 160)

Dans le lecteur compact en portrait, 42 bulles aux reflets de l’illustration Orbite originale se rassemblent autour de la pochette sur tous les fonds. Les basses changent leur taille. Les attaques projettent des groupes de bulles qui éclatent, se fragmentent puis se reforment. Sans données audio, les bulles flottent sans éclater. En pause, le rendu se fige. Le mode plein écran avec pochette en arrière-plan conserve son image et affiche les bulles par-dessus si les commandes sont visibles, hors paroles et vidéo. Les modes paysage, télévision et les dispositions à petite pochette ont leurs propres commandes.

Le test scripts/orbite/PulseCheck.kt vérifie aussi le nombre de salves et la reformation des bulles. La démo web indépendante utilise une boucle synthétisée localement et l’analyseur Web Audio.

## Onde Orbite V3

Sur téléphone, ouvrir le sélecteur à côté du logo onde dans Accueil ou choisir Réglages → Apparence → Onde V3. Les quatre palettes disponibles sont Orbite, Éclipse, Crépuscule et Océan. Le choix reste enregistré sur l’appareil.

Le lecteur compact en portrait affiche la pochette dans une sphère et utilise la couleur de la pochette si elle est disponible. Les 42 bulles sont projetées en perspective et peintes par profondeur sur un Canvas Compose. Le niveau du grave module la taille et les attaques déclenchent les salves. La réduction des animations désactive le nuage animé et le mouvement des dégradés. Les paroles mot à mot dépendent des horodatages fournis avec chaque titre.

La V3 conserve les identifiants de la V2. Android utilise le code 161. Pour iPhone, dans Codemagic lancer une nouvelle compilation de main avec « Onde Orbite V3 | iPhone ». Le fichier attendu est dist/Onde-Orbite-v3.ipa. Utiliser le même compte de signature que pour la V2. Sur les appareils déjà configurés, vérifier les préférences de barre flottante et de paroles.

Pour le contrôle sur appareil, essayer les quatre palettes, relancer l’application et vérifier la persistance du choix. Ouvrir le lecteur depuis la barre réduite, mettre en pause puis reprendre, ajouter un favori et faire défiler les albums d’un artiste. Vérifier les paroles sur un morceau avec horodatages de mots.

## Onde Club · version de démonstration

Le workflow « Onde Club Test | iPhone » produit Onde-Club-test.ipa. Android utilise le code 162. Ces builds mettent à jour l’installation V3 existante. Sur Android, revenir au code 161 requiert en général une désinstallation. Sauvegarder la bibliothèque avant tout essai.

Au démarrage du processus, créer un profil local ou ouvrir celui de cet appareil. Le pseudo et le vérificateur de mot de passe sont stockés parmi les paramètres sécurisés exclus des sauvegardes. Aucun serveur de comptes, synchronisation ou récupération à distance. Le verrou protège l’entrée dans l’interface mobile. Les services système, les fichiers de la bibliothèque et les commandes multimédias ne sont pas protégés par ce verrou.

Tester Free puis ouvrir le menu du thème → Mon compte, ou Réglages → Apparence → Mon compte Onde. Les choix Premium mensuel et annuel simulent les mêmes droits pour la session. Aucun prix, encaissement, renouvellement ou reçu. Les droits se réinitialisent à la déconnexion ou à la fin du processus. Ne pas distribuer cette variante comme abonnement commercial. Avant mise en vente, intégrer un fournisseur de comptes et vérifier côté serveur achats, renouvellements, remboursements et expiration. Les fonctions de personnalisation sont distinctes des droits de diffusion musicale.

La démo affiche 4,99 € par mois et 49,99 € par an. Free propose six commandes de saut sur une fenêtre glissante de 60 minutes et une promotion visuelle interne de dix secondes à l’arrivée du cinquième titre distinct consécutif. Les modifications manuelles de la file et le téléchargement sont réservés à Premium. Les quatre thèmes et les paroles restent accessibles à tous. Le catalogue téléchargeable est vide par défaut. Voir onde-server/README.md pour la variante connectée.
