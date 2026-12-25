# Bergacast

Service auto-hébergé de publication de podcasts : des outils automatisés publient des épisodes par une API authentifiée par podcast ; métadonnées dans PostgreSQL, audio, images et flux RSS publics dans un stockage objet S3 ; une SPA d’administration gère le tout. Dépôt : github.com/Bergamof/bergacast, branche principale `main`.

## Stack
- `backend/` : Java 25, Spring Boot 4.2.1 (WebMVC, Security + resource server, Data JPA, HATEOAS), springdoc 3.3.0, PostgreSQL 18, AWS SDK v2 (`s3` + `url-connection-client`), Gradle (wrapper, Kotlin DSL), natif GraalVM.
- `migration/` : Liquibase **4.x** (5.x sous FSL, incompatible AGPL), Java 25, Gradle propre, JVM.
- `frontend/` : SvelteKit 3, Svelte 5 (runes), TypeScript 6, Vite 8, `adapter-static`, Vitest, Playwright + axe.
- Qualité : JUnit 5, Testcontainers (PostgreSQL + S3Mock), JaCoCo, Spotless, Checkstyle, javac `-Werror`, ESLint, Prettier, svelte-check.
- Versions épinglées dans `.sdkmanrc`, `.nvmrc` et `packageManager`/`engines` de `frontend/package.json` (lues par la CI) ; toute montée y est faite avec les Dockerfile (dont `NPM_VERSION`), `compose.yaml` et les `services` de la CI, dans le même commit. Images de base et actions épinglées par empreinte/SHA. Activation : README.

## Commandes
Docker requis pour les tests backend et migration (Testcontainers). Lancement local complet (base, stockage, variables) : README.
- Backend (dans `backend/`) : `./gradlew spotlessApply` ; `./gradlew spotlessCheck checkstyleMain checkstyleTest` ; `./gradlew check` (lint + tests) ; un test : `./gradlew test --tests 'fr.bergadev.bergacast.feed.FeedEpisodeSelectorTest'` ; `./gradlew bootJar` ; `./gradlew bootRun`.
- OpenAPI : `./gradlew generateOpenApiSpec` puis, à la racine, `npx --yes @stoplight/spectral-cli@6.17.0 lint backend/build/openapi.json --ruleset .spectral.yaml --fail-severity=warn`.
- Natif : `docker build -t bergacast-backend backend` (~5 min, ~8 Go de RAM) ; smoke test : `backend/scripts/smoke-test.sh` (variables en tête du script).
- Migration (dans `migration/`) : `./gradlew check` ; `./gradlew run` avec `BERGACAST_DATASOURCE_URL/USERNAME/PASSWORD` (avant le backend).
- Frontend (dans `frontend/`) : `npm ci`, `npm run dev`, `npm run format`, `npm run lint`, `npm run check`, `npm run test`, `npm run build`, puis `npm run test:e2e` (sans Chrome : `E2E_CHROMIUM_PATH`).
- Scripts de release (à la racine) : `docker run --rm -v "$PWD":/code:ro -w /code ubuntu:24.04 bash -c 'apt-get update -qq && apt-get install -y bats git shellcheck && shellcheck --external-sources .github/scripts/*.sh .github/scripts/*.bash .github/scripts/tests/*.bash && bats .github/scripts/tests'`.
- Compose : `cp .env.example .env`, `docker compose up -d --build` (SPA :8081, API :8080, bucket :9090).

## Contexte et outils MCP
- Connecteurs claude.ai coupés (`disableClaudeAiConnectors` dans `.claude/settings.json`) : sans usage ici.
- Serveurs MCP du projet : aucun (pas de `.mcp.json`). Un nouveau besoin s'y ajoute, avec accord d'Adrien.

## CI
- `.github/workflows/ci.yml` : sur chaque PR → 19 vérifications (titre, scripts, lint/tests/build, OpenAPI, CVE, secrets, CodeQL, images, Lighthouse) → `report` qui commente la PR. Toute nouvelle vérification va aussi dans les `needs` **et** le tableau `checks` de `report`, et dans les vérifications obligatoires de `main`.
- `.github/workflows/release.yml` : release manuelle depuis `main` avec déploiement. Détail des deux : `docs/ci-cd.md`.

## Équipe d'agents (`.claude/agents/`)
| Agent | Rôle | Modèle |
|---|---|---|
| Chef Bouillon (session principale) | seul développeur : code, CI/CD, arbitrage | celui de la session |
| `gardien-du-phare` | UX & accessibilité (Lighthouse ≥ 90 A11y & Bonnes pratiques) | `sonnet` |
| `turbo-escargot` | performances | `sonnet` |
| `cerbere-le-paranoiaque` | sécurité & CVE | `opus` |
| `rest-en-paix` | REST & contrat OpenAPI | `sonnet` |
| `capitaine-assertion` | stratégie et qualité des tests | `sonnet` |
| `maniaque-du-plumeau` | clean code & architecture | `sonnet` |
| `madame-irma-des-versions` | versions & compatibilités | `haiku` |

Les spécialistes ne modifient aucun fichier : ils rendent des rapports que le chef suit.

## Méthode de travail
- Choix structurant non tranché, ou remise en cause d'un choix validé (périmètre, architecture, dépendance) : demander à Adrien.
- Boucle : le chef développe → rapports des seuls spécialistes concernés (briefs autosuffisants) → corrections → nouvelle passe, jusqu'à zéro bloquant ou majeur ; mineurs non traités listés à Adrien. Recommandation contestable : le chef tranche et justifie ; enjeu significatif → Adrien.
- Réutiliser les spécialistes existants, jamais de suppression sans accord d'Adrien ; piège appris → enrichir sa définition. `model:` toujours explicite, changé d'un cran seulement sur preuve et consigné dans « Décisions techniques ».

## Définition de « done » (sauf indication contraire d'Adrien)
- Terminé quand toutes les CI déclenchées sont vertes sur le dernier commit poussé ; des tests locaux verts ne suffisent pas.
- Après chaque push : suivre les runs ; échec → cause racine, correction, nouveau push.
- Interdit sans accord d'Adrien : skipper un test, assouplir le lint, `continue-on-error`, supprimer un job, baisser un seuil (couverture, Lighthouse, sévérité CVE).
- Échec externe (flaky, infra) : une relance, puis signalement avec diagnostic. ~3 échecs sur le même problème : s'arrêter et exposer les pistes.
- CI inaccessible : « terminé localement, CI non vérifiée », jamais « done ». CI verte : annoncer la fin avec le lien du run et cesser de surveiller.

## API REST
- Règles complètes et ressources du projet : `.claude/rules/api-rest.md`, à lire avant tout travail sur l'API ; entorse justifiée et consignée.
- Contrat : OpenAPI généré depuis le code (`/v3/api-docs`, `/swagger-ui.html`) ; versionnement : `/api/v1` ; hypermédia : HAL ; chemins dans `web/ApiPaths`.

## Architecture
- `backend/` : package-by-feature `fr.bergadev.bergacast` (`podcast`, `episode`, `audio`, `image`, `feed`, `storage`, `token`, `adminuser`, `security`, `web`, `requestlog`, `config`) ; tests en package miroir, `support/IntegrationTest`.
- `migration/` : job qui migre le schéma et crée l'administrateur initial ; le backend ne migre rien et démarre sans toucher à la base.
- `frontend/` : `src/lib` (logique, client API, composants), `src/routes`, API simulée `lighthouse/`, parcours `e2e/`.
- Flux principal : publication → base + bucket → flux `{slug}.xml` réécrit après commit → les applis d'écoute lisent le bucket seul.
- Détail : `docs/architecture.md`.

## Modèle de domaine
- **Podcast** (slug immuable, réglages de flux) → **Episode** (`guid` et `Idempotency-Key` uniques par podcast) → **AudioFile** (1:1) ; images facultatives de podcast et d'épisode ; **ApiToken** par podcast ; **AdminUser**.
- Clé d'un objet du bucket = chemin de son URL publique. Champs, contraintes et cascades : `docs/architecture.md`.

## Décisions techniques
Journal daté, avec les raisons : `docs/decisions.md` (à lire avant de remettre un choix en cause). À ne pas signaler ni « corriger » :
- Entorses REST : `POST access-tokens` et `feed-publications` → `200` ; `503` quand le flux n'a pas pu être écrit après commit.
- Limites acceptées : pas de révocation des JWT (15 min), audio des épisodes futurs lisible par URL, une seule instance du backend, OpenAPI public en production, pas de CSP.
- Pas de `Dockerfile` à la racine (un par module) : le `FAIL` correspondant de `verifier-init.sh` est attendu.
- Releases : journal des modifications = releases GitHub ; `CHANGELOG.md` figé à `v1.0.0`.

## Pièges et conventions
- Par techno, chargés selon le chemin : `.claude/rules/` (`backend.md`, `migration.md`, `frontend.md`, `delivery.md`).
- Bac à sable cloud : JDK 25 absent mais téléchargeable (`https://api.adoptium.net/v3/binary/latest/25/ga/linux/x64/jdk/hotspot/normal/eclipse` → `/opt/jdk25`) : compilation, lint et tests unitaires, pas d'intégration sans Docker. Node 22 : `npx npm@12.2.2 ci --engine-strict=false`. bats : `npm install bats@1` ; shellcheck : `pip install shellcheck-py`. Docker Hub/Maven Central limités (429), ghcr/Oracle bloqués (`mirror.gcr.io`), miroirs dans `~/.gradle/init.d` jamais commités, pas de build natif local.
- Ports 8080, 5173, 5432 : conflit fréquent → libérer ou changer `BERGACAST_PORT`/`SPRING_DATASOURCE_URL`.

## État du projet
- Fait : API, flux RSS, SPA, images de production, migrations en job, release avec déploiement, CI complète, protection de `main`.
- Mineurs non traités : refactors sans enjeu (`ImageResizer`, constructeurs de records, helper `Transactions`), confiance aux `X-Forwarded-*` pour les liens, déploiement par empreinte, scan nocturne des images distroless, épinglage des outils lancés par `npx`, seuils de couverture.
- À faire par Adrien : réglages Scaleway/GitHub (`docs/deployment.md`).

## Licence
AGPL-3.0 — tout nouveau fichier et toute dépendance restent compatibles.

## Code et Git
- Clean code et pratiques idiomatiques de chaque techno (la techno l'emporte sur la règle générique) ; tout nouveau code est testé.
- Conventional Commits en anglais ; branches `feat/…`, `fix/…`, `chore/…` depuis `main`, suite parlante en kebab-case anglais (jamais `fix/bug`, `wip`…) ; préfixe imposé par l'outil conservé.
- Autorisation permanente d'Adrien : quand l'outil impose une branche au nom non parlant (ex. `claude/intelligent-planck-nfgb33`), la renommer en `claude/<suite-parlante>` et pousser/ouvrir la PR sur ce nom sans demander ; idem pour une branche dédiée à une PR séparée. Jamais pousser sur `main` ni sur une branche d'autrui.
- Titre de PR = message du commit squash sur `main`, source de la version SemVer ; lint et tests au vert avant chaque commit.

## Maintenance de ce fichier
- Avant chaque commit, le mettre à jour si la tâche a changé stack, commandes, CI, MCP, équipe, architecture, domaine, décisions, pièges ou état. Même commit.
- Rester sous ~150 lignes : condenser, déplacer le détail dans `docs/` ou `.claude/rules/`, supprimer l'obsolète.
