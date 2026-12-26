# Onde Club — PayPal Sandbox

API HTTPS pour la distribution directe d'Onde. Elle conserve les comptes existants
dans PostgreSQL et ne traite que des transactions fictives PayPal Sandbox.
Le client utilise l'origine HTTPS publique, sans secret. Aucun abonnement réel
ni accès Premium ne sont déduits d'une simple redirection après paiement.

## Configuration privée du serveur (Railway / Neon)

| Variable | Contenu |
| --- | --- |
| DATABASE_URL | Connexion PostgreSQL Neon, TLS, conserver la valeur existante |
| ONDE_ORIGIN | Origine HTTPS publique, sans chemin |
| PAYPAL_CLIENT_ID | Identifiant de l’application PayPal Sandbox |
| PAYPAL_CLIENT_SECRET | Secret de l’application Sandbox, uniquement dans les variables du serveur |
| PAYPAL_MONTHLY_PLAN | Identifiant du plan récurrent EUR 4,99, mensuel |
| PAYPAL_ANNUAL_PLAN | Identifiant du plan récurrent EUR 49,99, annuel |
| ONDE_LICENSED_IDS | IDs de titres explicitement licenciés pour le téléchargement. Laisser vide par défaut |

Créer uniquement les plans dans le compte marchand fictif, un cycle régulier
illimité, sans essai, frais initial ni taxe supplémentaire. L'API vérifie les
montants et l'identité du plan avant de créer un abonnement. Utiliser un
compte personnel Sandbox fictif pour l'approbation. Le client ne collecte
jamais le mot de passe PayPal. La résiliation se fait dans PayPal Sandbox.

Le service ne contient aucune URL d'API PayPal réelle ; ne pas remplacer le
domaine Sandbox pour accepter des paiements. En production commerciale,
la validation de l'identité du vendeur, la licence du catalogue, les règles de
distribution, preuves de paiement, notifications signées, les remboursements,
les obligations fiscales et les cas concurrents doivent être évalués.

## Connexion Onde

Une session serveur est valable 30 jours ; le jeton aléatoire est stocké
haché côté serveur et dans le stockage sécurisé du système côté client,
exclu des sauvegardes. Une erreur réseau ne supprime pas le jeton mais
les droits Premium sont suspendus jusqu'à vérification. La déconnexion
supprime la session côté serveur lorsque la connexion est disponible et
efface toujours le jeton local. Les comptes locaux de démonstration
ne migrent pas automatiquement.

## Vérification

Installer les dépendances à partir de requirements.txt. Lancer
`python -m unittest -v` dans ce dossier. Ces tests emploient une base
temporaire et des réponses PayPal fictives, ne font aucun achat et ne
prouvent pas que les identifiants Sandbox de l'utilisateur sont configurés.
Après déploiement, vérifier /health, inscription, reconnexion, redémarrage
du serveur, approbation par un acheteur Sandbox, statut Monthly / Annual
et résiliation. Recompiler le client avec la même URL puis vérifier fermeture,
réouverture et déconnexion sur appareil.

Le catalogue hors connexion reste désactivé tant que les droits
correspondants ne sont pas explicitement établis.
