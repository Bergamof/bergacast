# Configuration et déploiement

Variables d’environnement des trois images, puis mise en production sur Scaleway. La publication des versions est
décrite dans [`ci-cd.md`](ci-cd.md#release).

## Configuration

L’application se configure par variables d’environnement (liées aux propriétés `spring.*` et `bergacast.*` de
`backend/src/main/resources/application.yaml`) :

| Variable | Défaut | Rôle |
|----------|--------|------|
| `BERGACAST_JWT_SECRET` | *(aucun, obligatoire)* | Secret HMAC des JWT administrateur, **au moins 32 octets** ; l’application refuse de démarrer sinon. Générer avec `openssl rand -base64 48`. |
| `BERGACAST_PUBLIC_BASE_URL` | `http://localhost:8080` | URL publique du backend, utilisée pour les URL absolues de l’API (URL de publication). |
| `BERGACAST_MEDIA_BASE_URL` | *(aucun, obligatoire)* | URL publique du bucket (ou d’un CDN devant lui), base des URL des flux, de l’audio et des images, par ex. `https://s3.fr-par.scw.cloud/mon-bucket`. Doit différer de `BERGACAST_PUBLIC_BASE_URL`. |
| `BERGACAST_STORAGE_ENDPOINT` | `https://s3.fr-par.scw.cloud` | Point d’accès de l’API S3 (adresses en *path-style*). |
| `BERGACAST_STORAGE_REGION` | `fr-par` | Région du bucket. |
| `BERGACAST_STORAGE_BUCKET` | *(aucun, obligatoire)* | Nom du bucket. |
| `BERGACAST_STORAGE_ACCESS_KEY` / `BERGACAST_STORAGE_SECRET_KEY` | *(aucun, obligatoires)* | Clé d’API autorisée à écrire et supprimer dans le bucket. |
| `BERGACAST_CORS_ALLOWED_ORIGINS` | *(vide : aucune)* | Origines (séparées par des virgules) autorisées à appeler l’API depuis un navigateur : l’URL publique de la SPA d’administration, par ex. `https://admin.example.com`. |
| `PORT` | `8080` | Port d’écoute (fourni par la plateforme serverless). |
| `BERGACAST_MAX_UPLOAD_SIZE` | `500MB` | Taille maximale d’un upload (fichier et requête multipart). |
| `BERGACAST_MAX_IMAGE_UPLOAD_SIZE` | `20MB` | Taille maximale d’une image de couverture envoyée. |
| `SPRING_DATASOURCE_URL` | `jdbc:postgresql://localhost:5432/bergacast` | URL JDBC de PostgreSQL 18. |
| `SPRING_DATASOURCE_USERNAME` / `SPRING_DATASOURCE_PASSWORD` | `bergacast` / `bergacast` | Identifiants PostgreSQL. |

L’image de migration prend `BERGACAST_DATASOURCE_URL` (URL JDBC), `BERGACAST_DATASOURCE_USERNAME` et
`BERGACAST_DATASOURCE_PASSWORD` (tous obligatoires), et `BERGACAST_ADMIN_USERNAME` / `BERGACAST_ADMIN_PASSWORD`
(ensemble ; mot de passe d’au moins 12 caractères et 72 octets au plus) : l’administrateur que le job crée **s’il n’en
existe aucun** (jamais ensuite : les autres se gèrent par l’API). Non renseignés, le job le signale par un avertissement. L’utilisateur doit pouvoir créer et modifier les tables ;
`SPRING_DATASOURCE_*` du backend ne lui sert à rien, elle ne migre pas.

L’image frontend ne prend que `BERGACAST_API_URL` (obligatoire : origine publique du backend, par ex.
`https://api.example.com`, écrite au démarrage dans `/config.js`) et `PORT` (`8080` par défaut).

Avec Docker Compose s’ajoutent `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD` (base du conteneur `db`),
`BERGACAST_ADMIN_URL` (URL de la SPA, autorisée en CORS), `BERGACAST_PORT`, `BERGACAST_ADMIN_PORT` et
`BERGACAST_MEDIA_PORT` (ports publiés sur l’hôte, sur `127.0.0.1` seulement, `8080`, `8081` et `9090` par défaut) ; le stockage objet y est un
S3Mock local (bucket `bergacast`, sans authentification). Modèle : [`.env.example`](../.env.example).

# Production (Scaleway)

Ordre de mise en place : le stockage objet, la base (et son job de migration), les conteneurs, puis les releases qui déploient chaque nouvelle version.

## Stockage objet (Scaleway Object Storage)

1. Créer un bucket (région `fr-par`) et une application IAM avec une clé d’API ayant le droit d’écrire dans Object
   Storage (`ObjectStorageFullAccess`, idéalement limitée au projet) : `BERGACAST_STORAGE_ACCESS_KEY` /
   `BERGACAST_STORAGE_SECRET_KEY`.
2. Rendre les objets lisibles par tous, par une *bucket policy*. Chez Scaleway, une policy ne laisse passer **que**
   les principaux qu’elle liste : y inclure l’application du backend (et son propre utilisateur, pour garder la main
   depuis la console) :

   ```json
   {
     "Version": "2023-04-17",
     "Id": "bergacast",
     "Statement": [
       {"Sid": "PublicRead", "Effect": "Allow", "Principal": "*", "Action": ["s3:GetObject"],
        "Resource": ["MON-BUCKET/*"]},
       {"Sid": "Backend", "Effect": "Allow", "Principal": {"SCW": "application_id:ID-DE-L-APPLICATION"},
        "Action": ["s3:*"], "Resource": ["MON-BUCKET", "MON-BUCKET/*"]}
     ]
   }
   ```

3. `BERGACAST_MEDIA_BASE_URL` = `https://s3.fr-par.scw.cloud/MON-BUCKET`, ou l’URL d’un domaine dédié : domaine
   Edge Services (CDN) placé devant le bucket, ou `https://MON-BUCKET.s3.fr-par.scw.cloud`. Les robots ne lisent
   `robots.txt` qu’à la racine d’un domaine : avec un domaine dédié, y déposer une fois un `robots.txt`
   (`User-agent: *` / `Disallow: /`, type `text/plain`) ; avec l’URL path-style, la racine appartient à Scaleway et
   aucun `robots.txt` n’est possible (les flux portent de toute façon `itunes:block`/`googleplay:block`, et l’audio
   n’est lié que depuis eux).

## Migration de la base (Scaleway Serverless Job)

La base est migrée par un **job serverless** qui exécute l’image `rg.fr-par.scw.cloud/bergacast/bergacast-migration`, et
non par le backend : celui-ci démarre sans toucher à la base (une base serverless peut rester en pause). À créer une
fois dans la console Scaleway (*Serverless → Jobs → Create job definition*) :

- image `bergacast-migration`, tag `X.Y.Z` de la version à déployer ; 512 Mo de mémoire (la JVM et Liquibase) ;
- variables `BERGACAST_DATASOURCE_URL` (`jdbc:postgresql://<hôte>:<port>/<base>`), `BERGACAST_DATASOURCE_USERNAME` et, en
  variable **secrète**, `BERGACAST_DATASOURCE_PASSWORD` (Serverless SQL : utilisateur = ID du principal IAM, mot de passe
  = secret key d’une clé d’API de ce principal) ; `BERGACAST_ADMIN_USERNAME` et, en variable **secrète**,
  `BERGACAST_ADMIN_PASSWORD` (administrateur créé s’il n’en existe aucun) ;
- aucune planification : la release lance le job ([déroulé d’une release](ci-cd.md#release)) avant de redéployer le backend, et ne continue que si le
  run réussit. Pour le lancer à la main : `scw jobs definition start <id>`.

Deux rôles de base de données sont recommandés : celui du job possède le schéma (`CREATE`, `ALTER`, `DROP`, et
l’écriture dans `databasechangelog*`) ; celui du backend n’a que `SELECT`, `INSERT`, `UPDATE`, `DELETE` sur les
tables, pour qu’une compromission du backend ne puisse pas modifier le schéma. Les tables appartenant au rôle du job,
le backend ne peut les lire qu’après des `GRANT` (ou `ALTER DEFAULT PRIVILEGES`) qu’aucune migration ne pose : sur
Serverless SQL, où un seul principal sert souvent aux deux usages, c’est une limite acceptée tant que les deux rôles
ne sont pas séparés.

Un backend déployé avant la fin du job démarre (la sonde de vivacité ne lit pas la base) et ne signale le schéma
manquant qu’à la première requête : ne le redéployer qu'une fois le run terminé avec succès.

Liquibase verrouille la base par une ligne de sa table `DATABASECHANGELOGLOCK` (pas par un verrou consultatif
PostgreSQL) : deux runs simultanés ne migrent pas en même temps.

## Déploiement (conteneurs serverless)

La release déplace chaque conteneur modifié sur le tag `X.Y.Z` de sa nouvelle image (déploiement explicite, retour
arrière possible en relançant un conteneur sur un tag précédent depuis la console). Configurer chaque conteneur une
première fois sur un tag `X.Y.Z` existant.

- **backend** : port `8080` (la plateforme fournit `PORT`), variables de la section [Configuration](#configuration) ;
  `BERGACAST_PUBLIC_BASE_URL` = URL publique du conteneur backend, `BERGACAST_CORS_ALLOWED_ORIGINS` = URL publique du
  conteneur frontend, `SPRING_DATASOURCE_*` = base PostgreSQL (déjà migrée par le job), `BERGACAST_STORAGE_*` et `BERGACAST_MEDIA_BASE_URL` =
  bucket ; secrets (`BERGACAST_JWT_SECRET`, `BERGACAST_STORAGE_SECRET_KEY`, mots de passe) en
  variables secrètes. Sonde de santé : `/actuator/health/liveness` (n’interroge pas la base). Le pool de
  connexions ne garde aucune connexion inactive (fermée après 30 s) : une base serverless peut se mettre en pause.
  **Une seule instance** (`max-scale` = 1) : l’écriture des flux est sérialisée dans le processus.
- **frontend** : `BERGACAST_API_URL` = URL publique du backend ; 128 Mo de mémoire suffisent. Sonde : `/health`.

Réglages recommandés **côté Scaleway et GitHub** (configuration, aucun code à modifier) :

- **HTTPS seulement** : `http_option` = `redirected` sur le backend et le frontend, sinon un appel en `http://` enverrait
  le JWT ou le jeton `bgc_` en clair.
- **Base** : ajouter `sslmode=verify-full` (ou au moins `require`) à `SPRING_DATASOURCE_URL` et à
  `BERGACAST_DATASOURCE_URL` ; sans lui, le pilote retombe en clair si le serveur ne propose pas TLS.
- **Job de migration** : une fois l’administrateur initial créé, retirer `BERGACAST_ADMIN_USERNAME` et
  `BERGACAST_ADMIN_PASSWORD` de la définition du job (le mot de passe y resterait en clair).
- **GitHub** : placer `SCW_SECRET_KEY` (écriture dans le registry) dans un environnement restreint à `main`, comme
  `SCW_DEPLOY_SECRET_KEY`, plutôt qu’en secret de dépôt lisible par toute branche.
- **Mémoire du backend** : d’après la documentation Scaleway, `/tmp` est en RAM et reçoit les envois multipart. Avec des
  audios de quelques Mo, 256 Mo suffisent ; en cas de gros fichiers, augmenter la mémoire ou baisser
  `BERGACAST_MAX_UPLOAD_SIZE`.
