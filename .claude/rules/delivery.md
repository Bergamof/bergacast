---
paths:
  - ".github/**"
  - "**/Dockerfile"
  - "compose.yaml"
  - ".env.example"
---

# Pièges et conventions : CI, images et Compose

- `FROM` des Dockerfile sans `ARG` : Dependabot ne résout pas `${…}` dans un `FROM`, donc ni tag ni empreinte ne seraient mis à jour ; relever une empreinte : requête `HEAD` sur `/v2/<image>/manifests/<tag>` du registre (en-tête `Docker-Content-Digest`, avec `Accept` index OCI/liste de manifestes pour l’empreinte multi-architecture).
- `main` est protégé avec branche à jour exigée : l'API `update_pull_request_branch` ajoute un commit de fusion sur la branche distante (`git fetch` + `git merge FETCH_HEAD` avant de repousser).
- `github/codeql-action/init` et `analyze` doivent avoir la même version (sinon « configuration error » de CodeQL) : groupe Dependabot `codeql-action` dans `.github/dependabot.yml`, à monter ensemble à la main si deux PR séparées subsistent.
- `docker compose` exige un `.env` (`POSTGRES_PASSWORD`, `BERGACAST_JWT_SECRET` en `:?`) même pour démarrer seulement `db`. Volume PostgreSQL 18 monté sur `/var/lib/postgresql` (et non `/var/lib/postgresql/data`).
