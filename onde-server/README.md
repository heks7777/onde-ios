# Onde Club

API de référence pour une distribution directe. Le binaire de démonstration a une origine vide et ne contacte jamais Stripe. Les comptes locaux de test ne migrent pas automatiquement.

## Mise en service en environnement de test

Utiliser Python 3.12 sur un serveur avec HTTPS. Créer un environnement virtuel et installer les dépendances du fichier requirements.txt. Lancer les tests avec `python -m unittest -v`. Lancer une instance avec `uvicorn main:app --host 127.0.0.1 --port 8000 --no-access-log`. Installer un proxy TLS devant ce port avec limites de débit et de taille de requête, configuration fiable des IP et sans journalisation des corps ou des jetons.

Fournir au processus, depuis le gestionnaire de secrets de l’hébergeur, les variables suivantes.

| Variable | Contenu |
| --- | --- |
| ONDE_ORIGIN | Origine HTTPS publique de cette API, sans chemin |
| ONDE_DB | Chemin absolu vers une base SQLite persistante privée, hors répertoire servi |
| STRIPE_SECRET_KEY | Nouvelle clé de test Stripe, exclusivement côté serveur |
| ONDE_MONTHLY_PRICE | Identifiant du prix mensuel récurrent |
| ONDE_ANNUAL_PRICE | Identifiant du prix annuel récurrent |
| ONDE_LICENSED_IDS | Identifiants de titres dont la licence autorise explicitement le téléchargement, séparés par des virgules. Liste vide par défaut |

Configurer les deux tarifs dans Stripe et activer le portail client pour gérer la résiliation. Dans le code mobile, définir uniquement ONDE_API dans OndeServer.kt avec la même origine HTTPS et recompiler. Les sessions durent 24 heures au maximum. L’application interroge le serveur après authentification, toutes les trois minutes en fonctionnement et sur demande. Le serveur lit l’état actuel chez Stripe. La redirection après paiement ne prouve aucun droit.

## Limites de la version

Le mode réel est bloqué par défaut. Ne passer ONDE_ENABLE_LIVE à yes qu’après vérification du catalogue, des tarifs, des obligations de vente, de la sécurité et des règles de distribution. Prévoir réinitialisation de mot de passe, suppression de compte, sauvegardes protégées, invalidation serveur à la déconnexion et traitement des paiements concurrents avant ouverture au public. Aucun identifiant bancaire ne doit être inscrit dans les sources. Stripe gère les coordonnées de versement depuis son tableau de bord.

Les limitations du lecteur sont locales à l’installation. Le quota ne couvre pas tous les chemins de contrôle distant. La coupure est une promotion visuelle interne, visible dans l’interface active. Le filtre des téléchargements bloque les nouvelles demandes hors liste. Il ne chiffre ni ne révoque les fichiers existants. Un service de distribution sous licence doit aussi appliquer les autorisations côté serveur. Les paramètres du lecteur et la bibliothèque restent communs à l’appareil.

## Hébergement gratuit envisagé

Le fichier render.yaml à la racine demande une instance web Free, sans disque payant. Sur Neon, créer une base PostgreSQL Free dédiée en Europe. Placer son URL avec TLS directement dans le secret DATABASE_URL de Render. Ne jamais déposer cette URL dans le dépôt, le client, le chat ou les logs. En présence de la variable RENDER, le serveur refuse de démarrer sans PostgreSQL pour éviter de perdre les comptes sur un disque temporaire. L’URL publique de Render est détectée automatiquement. Après déploiement, vérifier /health, créer un compte de test, redémarrer puis vérifier que ce compte peut à nouveau se connecter. Les offres gratuites ont des quotas et peuvent se mettre en veille.

Pour une intégration de test, configurer dans Stripe deux tarifs récurrents en euros, 499 centimes par mois et 4999 centimes par an. Le serveur refuse une session si le montant, la devise ou la périodicité ne correspondent pas. Sans secrets Stripe, l’inscription et la connexion à distance fonctionnent et aucun paiement ne peut être créé.
