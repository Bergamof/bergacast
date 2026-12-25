# Bergacast

Bergacast est un service **auto-hébergé de publication de podcasts**. Des outils automatisés (scripts, chaînes de
production audio, CI…) publient un épisode — fichier audio + métadonnées — sur une API authentifiée propre à chaque
podcast ; Bergacast stocke les métadonnées dans PostgreSQL, l’audio, les images et le flux RSS dans un **stockage objet
S3** (public en lecture) et publie, pour chaque podcast, un **flux RSS public** compatible Apple Podcasts ainsi que les
URL publiques des fichiers audio. Une interface d’administration web permet de tout gérer.

Dépôt : <https://github.com/Bergamof/bergacast> — licence [AGPL-3.0](LICENSE).

## Fonctionnalités

- Plusieurs podcasts, chacun avec son *slug* immuable et ses jetons d’API de publication.
- Publication d’épisodes (audio + métadonnées JSON) par API, rejouable sans doublon (`Idempotency-Key`).
- Flux RSS 2.0 (+ iTunes), images et audio servis directement par le stockage objet : les applications d’écoute ne
  sollicitent ni le backend ni la base.
- API REST `/api/v1` (HAL, Problem Details) documentée par OpenAPI, et interface web d’administration (SPA).

Architecture et modèle de domaine : [`docs/architecture.md`](docs/architecture.md).

## Démarrage rapide avec Docker Compose

Pour essayer Bergacast en une commande (base, stockage objet simulé, migration, backend et interface) :

```sh
cp .env.example .env
# Éditer .env : BERGACAST_JWT_SECRET (openssl rand -base64 48), BERGACAST_ADMIN_PASSWORD, POSTGRES_PASSWORD,
# éventuellement BERGACAST_PORT / BERGACAST_ADMIN_PORT et les URL publiques.
docker compose up -d --build
```

Le service `migration` applique le schéma puis s’arrête, avant le démarrage du backend. L’administration est alors sur <http://localhost:8081>, l’API sur
<http://localhost:8080> et les flux, images et audios sur <http://localhost:9090/bergacast>. Les données PostgreSQL sont
dans le volume `db-data`. La compilation native du backend prend plusieurs minutes.

```sh
docker compose logs -f backend   # logs du backend
docker compose down              # arrêt (données conservées)
docker compose down -v           # arrêt et suppression des données
```

Toutes les variables : [`docs/deployment.md`](docs/deployment.md#configuration).

## Développement

### Prérequis

| Outil | Version | Installation |
|-------|---------|--------------|
| [SDKMAN!](https://sdkman.io/) | récent | <https://sdkman.io/install> — fournit Java 25 (Temurin `25.0.5-tem`, épinglé dans `.sdkmanrc`) |
| [nvm](https://github.com/nvm-sh/nvm) | récent | <https://github.com/nvm-sh/nvm#installing-and-updating> — fournit Node 26 (épinglé dans `.nvmrc`) |
| npm | 12.2.2 | épinglé par `packageManager` dans `frontend/package.json` (voir ci-dessous) |
| [Docker](https://www.docker.com/) avec Docker Compose v2 | récent | <https://docs.docker.com/get-started/get-docker/> — requis pour la base locale, les tests backend (Testcontainers) et l’image |

Gradle n’a pas besoin d’être installé : le wrapper `backend/gradlew` (Gradle 9.9.4) est fourni.

### Activation de l’auto-configuration de l’environnement

Les versions des outils sont épinglées dans des fichiers versionnés, lus aussi par la CI : `.sdkmanrc` (Java) et
`.nvmrc` (Node), plus `packageManager`/`engines` dans `frontend/package.json` (npm, Node). Seuls SDKMAN! et nvm sont
pris en charge.

#### Java avec SDKMAN!

Depuis la racine du dépôt :

```sh
sdk env install   # installe la version de .sdkmanrc (25.0.5-tem) si elle manque
sdk env           # active cette version dans le shell courant
```

Activation automatique à chaque `cd` dans le projet : dans `~/.sdkman/etc/config`, mettre

```properties
sdkman_auto_env=true
```

puis ouvrir un nouveau terminal. SDKMAN! active alors la version de `.sdkmanrc` en entrant dans le dossier et revient
à la version par défaut en le quittant.

Vérification :

```sh
java -version   # doit afficher : openjdk version "25.0.5" … (Temurin)
```

#### Node avec nvm

Depuis la racine du dépôt :

```sh
nvm install   # installe la version de .nvmrc (26) si elle manque
nvm use       # active cette version dans le shell courant
```

Activation automatique à chaque `cd` : ajouter le hook officiel de nvm **après** les lignes d’initialisation de nvm.

**zsh** (`~/.zshrc`) :

```zsh
# place this after nvm initialization!
autoload -U add-zsh-hook

load-nvmrc() {
  local nvmrc_path
  nvmrc_path="$(nvm_find_nvmrc)"

  if [ -n "$nvmrc_path" ]; then
    local nvmrc_node_version
    nvmrc_node_version=$(nvm version "$(cat "${nvmrc_path}")")

    if [ "$nvmrc_node_version" = "N/A" ]; then
      nvm install
    elif [ "$nvmrc_node_version" != "$(nvm version)" ]; then
      nvm use
    fi
  elif [ -n "$(PWD=$OLDPWD nvm_find_nvmrc)" ] && [ "$(nvm version)" != "$(nvm version default)" ]; then
    echo "Reverting to nvm default version"
    nvm use default
  fi
}

add-zsh-hook chpwd load-nvmrc
load-nvmrc
```

**bash** (`~/.bashrc`) :

```bash
cdnvm() {
    command cd "$@" || return $?
    nvm_path="$(nvm_find_up .nvmrc | command tr -d '\n')"

    # If there are no .nvmrc file, use the default nvm version
    if [[ ! $nvm_path = *[^[:space:]]* ]]; then

        declare default_version
        default_version="$(nvm version default)"

        # If there is no default version, set it to `node`
        # This will use the latest version on your machine
        if [ $default_version = 'N/A' ]; then
            nvm alias default node
            default_version=$(nvm version default)
        fi

        # If the current version is not the default version, set it to use the default version
        if [ "$(nvm current)" != "${default_version}" ]; then
            nvm use default
        fi
    elif [[ -s "${nvm_path}/.nvmrc" && -r "${nvm_path}/.nvmrc" ]]; then
        declare nvm_version
        nvm_version=$(<"${nvm_path}"/.nvmrc)

        declare locally_resolved_nvm_version
        # `nvm ls` will check all locally-available versions
        # If there are multiple matching versions, take the latest one
        # Remove the `->` and `*` characters and spaces
        # `locally_resolved_nvm_version` will be `N/A` if no local versions are found
        locally_resolved_nvm_version=$(nvm ls --no-colors "${nvm_version}" | command tail -1 | command tr -d '\->*' | command tr -d '[:space:]')

        # If it is not already installed, install it
        # `nvm install` will implicitly use the newly-installed version
        if [ "${locally_resolved_nvm_version}" = 'N/A' ]; then
            nvm install "${nvm_version}";
        elif [ "$(nvm current)" != "${locally_resolved_nvm_version}" ]; then
            nvm use "${nvm_version}";
        fi
    fi
}

alias cd='cdnvm'
cdnvm "$PWD" || exit
```

Vérification :

```sh
node -v   # doit afficher v26.x
```

#### npm 12.2.2

`frontend/package.json` déclare `"packageManager": "npm@12.2.2"` et `frontend/.npmrc` active `engine-strict=true` :
une autre version de Node que 26 fait échouer l’installation. Après avoir activé Node 26 :

```sh
npm install -g npm@12.2.2
npm -v   # 12.2.2
```

Alternative avec Corepack (fourni avec Node 26), qui respecte le champ `packageManager` : `corepack enable npm`.

### Lancer en local (développement)

1. **Base de données** — un PostgreSQL 18 jetable, port 5432 publié sur l’hôte (le service `db` de `compose.yaml` ne
   publie pas de port) :

   ```sh
   docker run -d --name bergacast-dev-db \
     -e POSTGRES_DB=bergacast -e POSTGRES_USER=bergacast -e POSTGRES_PASSWORD=bergacast \
     -p 5432:5432 -v bergacast-dev-db:/var/lib/postgresql postgres:18
   ```

2. **Stockage objet** — un S3Mock jetable (compatible S3, sans authentification), bucket `bergacast` lisible sur
   <http://localhost:9090/bergacast> :

   ```sh
   docker run -d --name bergacast-dev-s3 -e COM_ADOBE_TESTING_S3MOCK_STORE_INITIAL_BUCKETS=bergacast \
     -p 9090:9090 adobe/s3mock:5.2.3
   ```

3. **Schéma** (dans `migration/`, Java 25 actif) — à relancer après chaque `git pull` qui ajoute une migration :

   ```sh
   BERGACAST_DATASOURCE_URL=jdbc:postgresql://localhost:5432/bergacast \
   BERGACAST_DATASOURCE_USERNAME=bergacast BERGACAST_DATASOURCE_PASSWORD=bergacast \
   BERGACAST_ADMIN_USERNAME=admin BERGACAST_ADMIN_PASSWORD=change-me-please-123 \
   ./gradlew run
   ```

   Le job crée aussi l’administrateur (`admin`) s’il n’y en a pas encore.

4. **Backend** (dans `backend/`, Java 25 actif) — le schéma doit déjà exister :

   ```sh
   BERGACAST_JWT_SECRET="$(openssl rand -base64 48)" \
   BERGACAST_STORAGE_ENDPOINT=http://localhost:9090 BERGACAST_STORAGE_BUCKET=bergacast \
   BERGACAST_STORAGE_ACCESS_KEY=local BERGACAST_STORAGE_SECRET_KEY=local \
   BERGACAST_MEDIA_BASE_URL=http://localhost:9090/bergacast \
   ./gradlew bootRun
   ```

   L’API écoute sur <http://localhost:8080> (identifiants de base par défaut : `bergacast`/`bergacast`).

5. **Frontend** (dans `frontend/`, Node 26 et npm 12.2.2 actifs) :

   ```sh
   npm ci
   npm run dev
   ```

   L’interface est servie sur <http://localhost:5173> ; Vite redirige `/api`, `/v3` et `/swagger-ui` vers
   `http://localhost:8080`.

Arrêt : `docker rm -f bergacast-dev-db bergacast-dev-s3` (ajouter `docker volume rm bergacast-dev-db` pour effacer
les données de la base).

### Tests, lint et build

#### Backend (dans `backend/`, Java 25)

| Commande | Rôle |
|----------|------|
| `./gradlew spotlessApply` | Formate le code (palantir-java-format pour Java, ktlint pour `*.gradle.kts`). |
| `./gradlew spotlessCheck checkstyleMain checkstyleTest` | Lint (formatage + Checkstyle, zéro avertissement toléré). |
| `./gradlew test` | Tests unitaires et d’intégration (Testcontainers PostgreSQL 18 : **Docker requis**) + rapport JaCoCo. |
| `./gradlew test --tests 'fr.bergadev.bergacast.feed.FeedEpisodeSelectorTest'` | Une seule classe de test. |
| `./gradlew check` | Lint + tests. |
| `./gradlew bootJar` | Jar exécutable (JVM) dans `build/libs/`. |
| `./gradlew nativeCompile` | Exécutable natif `build/native/nativeCompile/bergacast` (**GraalVM 25 requis** comme `JAVA_HOME`, ~8 Go de RAM, plusieurs minutes ; sinon passer par l’image Docker). |
| `scripts/smoke-test.sh` | Test de bout en bout d’un backend lancé (`BASE_URL`, `MEDIA_URL`, `ADMIN_USERNAME`, `ADMIN_PASSWORD`, `CORS_ORIGIN` ; requiert curl et jq), utilisé en CI sur l’image native. |
| `./gradlew generateOpenApiSpec` | Écrit le document OpenAPI dans `build/openapi.json` (démarre l’application sur Testcontainers : **Docker requis**). |

Rapports : `build/reports/tests/test/`, `build/reports/jacoco/test/`, `build/reports/checkstyle/`.

#### Migration (dans `migration/`, Java 25)

| Commande | Rôle |
|----------|------|
| `./gradlew spotlessApply` / `./gradlew check` | Formatage ; lint (Spotless, Checkstyle du backend) + tests (Testcontainers PostgreSQL 18 : **Docker requis**). |
| `BERGACAST_DATASOURCE_URL=… BERGACAST_DATASOURCE_USERNAME=… BERGACAST_DATASOURCE_PASSWORD=… ./gradlew run` | Migre la base indiquée. |

Changer le schéma : voir [`.claude/rules/migration.md`](.claude/rules/migration.md).

#### Frontend (dans `frontend/`, Node 26, npm 12.2.2)

| Commande | Rôle |
|----------|------|
| `npm ci` | Installe les dépendances (versions de `package-lock.json`). |
| `npm run dev` | Serveur de développement. |
| `npm run format` | Formate avec Prettier. |
| `npm run lint` | Prettier (vérification) + ESLint. |
| `npm run check` | svelte-check (types, avertissements bloquants). |
| `npm run test` | Vitest + couverture (`coverage/`). |
| `npm run test:e2e` | Parcours clavier et lecteur d’écran + axe-core (Playwright, sur `build/` et l’API simulée de `lighthouse/` ; Chrome installé requis, ou `E2E_CHROMIUM_PATH`). Lancer `npm run build` avant. |
| `npm run build` | Build statique dans `build/`. |

## Documentation de l’API

Backend lancé : Swagger UI sur `/swagger-ui.html`, document OpenAPI sur `/v3/api-docs` (publics, y compris en
production), point d’entrée hypermédia `GET /api/v1`. Publier un épisode, URL publiques, réglages du flux et limites
connues : [`docs/publishing.md`](docs/publishing.md).

## Intégration continue

Chaque pull request est vérifiée : titre (Conventional Commits), lint, tests et build des trois modules, lint OpenAPI,
CVE des dépendances et des images, secrets (gitleaks), CodeQL, images Docker et Lighthouse (Accessibilité et Bonnes
pratiques ≥ 90). Le job `report` publie le résultat en commentaire sur la PR. Les contrôles de sécurité tournent aussi
chaque nuit sur `main`, qui est protégée (19 vérifications obligatoires, branche à jour). Détail :
[`docs/ci-cd.md`](docs/ci-cd.md).

## Déploiement

Production sur Scaleway (Serverless Containers, Serverless Jobs, Object Storage), par une release lancée à la main
(*Actions → Release*). Configuration et mise en place : [`docs/deployment.md`](docs/deployment.md) ; releases :
[`docs/ci-cd.md`](docs/ci-cd.md#release).

## Sécurité

Pour signaler une vulnérabilité, voir [`SECURITY.md`](SECURITY.md).

## Licence

Bergacast est distribué sous licence [GNU Affero General Public License v3.0](LICENSE). Si vous exposez une version
modifiée sur un réseau, vous devez en publier le code source.
