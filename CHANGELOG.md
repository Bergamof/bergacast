# Changelog

This file is frozen at `v1.0.0`. Later versions are described by their
[GitHub releases](https://github.com/Bergamof/bergacast/releases), generated from the Conventional Commits of the merged
pull requests.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [1.0.0] - 2026-10-24

### Added

- Podcast management through the REST API `/api/v1` (HAL, Problem Details RFC 9457, pagination, strong `ETag` /
  `If-Match`, JSON Merge Patch), with immutable slugs and reserved names.
- Episode publishing by `multipart/form-data` upload on `POST /api/v1/{slug}/episodes`, with `Idempotency-Key` support
  and duplicate `guid` detection.
- Audio storage in PostgreSQL large objects, public streaming with byte ranges, and a public RSS 2.0 feed per podcast
  with iTunes extensions and feed settings.
- Per-podcast API tokens, admin JWT authentication and admin user management.
- Admin single-page application (SvelteKit, Svelte 5) and public OpenAPI documentation.
- One production image per module (GraalVM native backend, static-web-server frontend) and a Docker Compose stack.
- CI on pull requests with a report comment, automated releases and weekly Dependabot updates.

[1.0.0]: https://github.com/Bergamof/bergacast/releases/tag/v1.0.0
