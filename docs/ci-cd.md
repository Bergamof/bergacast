# CI/CD

À lire avant de toucher à `.github/workflows/`, à `.github/scripts/` ou à la release.

## Intégration continue

Le workflow [`.github/workflows/ci.yml`](../.github/workflows/ci.yml) s’exécute sur chaque pull request (création, mise à
jour, réouverture, sortie de brouillon, modification du titre ou de la description), sur chaque push sur `main` et
chaque nuit sur `main` (contrôles de sécurité seulement : de nouvelles CVE apparaissent sans changement de code). Les
versions de Java et Node sont lues dans `.sdkmanrc` et `.nvmrc`, la version de npm dans `packageManager`.

| Job | Vérification |
|-----|--------------|
| `pr-title` | Titre de la PR au format Conventional Commits (`.github/scripts/check-pr-title.sh`, PR uniquement) |
| `release-scripts` | ShellCheck et tests bats des scripts de release (`.github/scripts/tests`) |
| `backend-lint` | Spotless + Checkstyle |
| `backend-test` | Tests JUnit (Testcontainers PostgreSQL) + couverture JaCoCo |
| `backend-build` | `bootJar` |
| `openapi-lint` | Génération du document OpenAPI puis lint Spectral (`.spectral.yaml`, échec dès un avertissement) |
| `frontend-lint` | Prettier, ESLint, svelte-check |
| `frontend-test` | Vitest + couverture |
| `frontend-build` | Build Vite |
| `backend-dependencies` | Trivy sur le jar (dépendances Java) : échec sur toute CVE critique ou haute (nuit comprise) |
| `frontend-dependencies` | `npm audit` de toutes les dépendances : échec sur toute vulnérabilité haute ou critique (nuit comprise) |
| `secrets` | gitleaks sur tout l’historique (faux positifs dans `.gitleaksignore`, nuit comprise) |
| `codeql` | CodeQL (Java, TypeScript, workflows ; requêtes `security-extended`) : échec sur toute alerte de sévérité haute ou critique non écartée (onglet *Security*) ; un faux positif s’écarte dans GitHub (*Dismiss alert*, avec la raison) |
| `frontend-lighthouse` | Lighthouse CI (`frontend/lighthouserc.json`) sur 8 pages servies avec une API simulée (`frontend/lighthouse/`) : Accessibilité et Bonnes pratiques ≥ 90 |
| `migration-check` | Spotless + Checkstyle (règles du backend) et tests JUnit du module de migration : base vide, base que Flyway avait migrée (schéma identique, rien n’est rejoué), idempotence |
| `migration-image` | Build de l’image (non publiée), exécution deux fois contre PostgreSQL, échec sans configuration, Trivy sur l’image |
| `migration-dependencies` | Trivy sur les jars que l’image exécute (Liquibase et ses dépendances) : échec sur toute CVE critique ou haute (nuit comprise) |
| `backend-image` | Build de l’image native (non publiée), démarrage contre PostgreSQL puis `backend/scripts/smoke-test.sh`, Trivy sur l’image |
| `frontend-image` | Build de l’image (non publiée), vérification du service (`config.js`, repli SPA, cache, refus d’une URL d’API invalide), Trivy sur l’image (nuit comprise) |

Le job `report` (`if: always()`, sur PR seulement) agrège l’output `summary` de chaque job, calculé dans une étape
`if: always()`, et publie ou met à jour un commentaire unique (repéré par `<!-- bergacast-ci-report -->`). Toute nouvelle
vérification va dans la CI, dans les `needs` de `report` **et** dans son tableau `checks`. La nuit, seuls
`backend-build`, `backend-dependencies`, `frontend-dependencies`, `migration-dependencies`, `secrets` et
`frontend-image` tournent (les autres portent `if: github.event_name != 'schedule'`).

### Détails

- `openapi-lint` transmet en artefact le document OpenAPI de la JVM : `backend-image` le compare à celui que sert
  l’image native (`smoke-test.sh`). `backend-build` transmet de même le jar à `backend-dependencies`.
- `codeql` : Java sans build. Un résultat haut ou critique bloque tant que l’API *code scanning* le dit ouvert ; sur une
  PR, l’API ne suit que les alertes des fichiers modifiés, les autres sont jugées sur `main`, où un résultat haut inconnu
  de l’API est bloquant. Un faux positif est écarté dans GitHub par Adrien, jamais exclu dans le dépôt.
- `frontend-lighthouse` vérifie aussi que chaque page a chargé ses données, puis lance les parcours `frontend/e2e/`
  (focus, statuts, reprises 412/503, page d’erreur, axe-core en clair et sombre, 320 px).
- `frontend-dependencies` : `npm audit` puis `.github/scripts/npm-audit-gate.sh` ; exceptions datées dans
  `frontend/npm-audit-exceptions.json`.

## Chaîne d’approvisionnement

- Actions épinglées par SHA (`# vX.Y.Z`), images de base par empreinte : Dependabot les met à jour (Dockerfile et
  `compose.yaml` ; majeures de `node`, `eclipse-temurin`, GraalVM et `postgres` montées à la main). Les `services` de
  `ci.yml` et les images Testcontainers ne sont pas suivis : à reporter à la main.
- Trivy (0.76.2) et gitleaks (8.30.1) installés depuis leurs releases avec SHA-256 épinglé (pas d’action tierce) ; scan Trivy partagé
  dans `.github/actions/trivy-scan` (échec sur CRITICAL/HIGH ; exceptions dans `.trivyignore.yaml`, chacune justifiée et datée d’une expiration).

## Protection de `main`

Pull request obligatoire, branche à jour, administrateurs inclus, et 19 vérifications obligatoires : *PR title*,
*Release scripts*, *Backend lint*, *Backend tests*, *Backend build*, *OpenAPI lint*, *Frontend lint*, *Frontend tests*,
*Frontend build*, *Backend dependencies (CVE)*, *Frontend dependencies (CVE)*, *Migration lint and tests*, *Migration
image*, *Migration dependencies (CVE)*, *Secrets (gitleaks)*, *CodeQL*, *Frontend Lighthouse*, *Backend native image*,
*Frontend image* (pas *PR report* : il rend compte, il ne juge pas). Chaque merge met les autres PR en retard : les
merger une par une.

## Release

Une release se lance **à la main** depuis `main` (*Actions → Release → Run workflow*,
[`release.yml`](../.github/workflows/release.yml)). Elle publie la version du commit de tête de `main` puis la déploie :

1. **CI** ([`.github/scripts/wait-for-ci.sh`](../.github/scripts/wait-for-ci.sh)) : la CI de ce commit doit être
   entièrement verte. Une CI encore en cours est attendue (jusqu’à 90 min) ; une CI échouée, annulée ou absente arrête la
   release.
2. **Plan** ([`.github/scripts/release-plan.sh`](../.github/scripts/release-plan.sh)) : modules modifiés depuis le
   dernier tag `vX.Y.Z` (`migration/`, `backend/`, `frontend/` ; aucun → rien n’est publié) et prochaine version, déduite
   des [Conventional Commits](https://www.conventionalcommits.org/fr/) de **tous** les commits depuis ce tag : `type!:`
   ou pied `BREAKING CHANGE:` → majeure, `feat` → mineure, tout autre type → patch. Première version : `1.0.0`.
3. **Publication** de l’image de chaque module modifié seulement, construite avec cette version (argument Docker
   `VERSION`), dans le Container Registry Scaleway, namespace `bergacast` (région `fr-par`), pour `linux/amd64`, avec les
   tags `X.Y.Z`, `X.Y`, `X`, `latest` et `sha-<sha court>` :
   - `rg.fr-par.scw.cloud/bergacast/bergacast-migration`
   - `rg.fr-par.scw.cloud/bergacast/bergacast-backend`
   - `rg.fr-par.scw.cloud/bergacast/bergacast-frontend`
4. **Migration** ([`.github/scripts/run-migration-job.sh`](../.github/scripts/run-migration-job.sh)), si l’image de
   migration a été publiée : la définition du job pointe sur la nouvelle image, le job est lancé et la release attend la
   fin du run, qui doit réussir.
5. **Redéploiement** ([`.github/scripts/deploy-container.sh`](../.github/scripts/deploy-container.sh)) des conteneurs
   dont l’image a été publiée : le backend d’abord, puis le frontend, chacun une fois la migration (si elle a eu lieu)
   et le déploiement précédent terminés avec succès. Un conteneur est considéré déployé quand il est `ready` sur la
   nouvelle image.
6. **Tag `vX.Y.Z`** sur le commit et **release GitHub** (images publiées, changements groupés par type), posés
   en dernier : les releases GitHub tiennent lieu de journal des modifications. En cas d’échec d’une étape, relancer la
   release rejoue la même version (publication et migration sont idempotentes) tant que le tag n’est pas posé.

Une seule version pour le dépôt, appliquée aux seuls modules modifiés : un module inchangé garde sa version
précédente (et n’est pas redéployé). Les versions sont visibles dans le pied de page de la SPA (interface et serveur), à
la racine de l’API (`GET /api/v1` → `version`) et dans `info.version` de l’OpenAPI. Dans le dépôt, `build.gradle.kts` et
`package.json` restent en `0.0.0-dev` : la version n’existe que dans les tags Git et les images.

Le titre de chaque PR doit donc suivre les Conventional Commits (job `pr-title`) : avec le merge squash (seul mode
autorisé, titre du commit = titre de la PR), il devient le message du commit sur `main`. Dependabot préfixe ses PR
par `build(deps)`, `build(deps-dev)` ou `ci(deps)`.

Configuration requise :

- secret de dépôt `SCW_SECRET_KEY` : clé d’API IAM ayant le droit d’écrire dans le registry ;
- environnement GitHub `production` (*Settings → Environments*), utilisé par la migration et les déploiements :
  secret `SCW_DEPLOY_SECRET_KEY` (clé d’API IAM distincte, autorisée à gérer les Serverless Jobs et les Serverless
  Containers), variables `SCW_JOB_DEFINITION_ID` (job de migration), `SCW_BACKEND_CONTAINER_ID`,
  `SCW_FRONTEND_CONTAINER_ID` (UUID) et, hors `fr-par`, `SCW_REGION`. Limiter l’environnement à la branche `main`
  (*Deployment branches*), faute de quoi un workflow modifié sur une autre branche pourrait lire ces secrets, et y
  ajouter des *required reviewers* pour confirmer chaque déploiement. `SCW_SECRET_KEY` (registry) est un secret de
  dépôt : protéger `main` par un ruleset (pull request obligatoire) limite qui peut modifier le workflow qui le lit.

Limites connues : un conteneur est déployé par tag (`X.Y.Z`), pas par empreinte (`@sha256:…`) : un tag republié par un
rejeu depuis un autre commit n’est pris en compte que par un `redeploy`, que le script déclenche quand le conteneur est
déjà sur ce tag (pas de déploiement par empreinte). Une migration réussie suivie d’un déploiement du backend
en échec laisse le schéma en avance sur le code : d’où des migrations compatibles avec la version précédente.
