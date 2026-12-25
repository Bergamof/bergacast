---
paths:
  - "migration/**"
  - "backend/build.gradle.kts"
  - "backend/settings.gradle.kts"
---

# Pièges et conventions : migration du schéma

- Administrateur initial : créé par le job de migration (`InitialAdministrator` lit `BERGACAST_ADMIN_USERNAME/PASSWORD`, `AdministratorAccounts.createIfNone` : `INSERT … WHERE NOT EXISTS`, hash `{bcrypt}` du même encodeur délégant que le backend), jamais par le backend ; `TestcontainersConfiguration` appelle `MigrationMain.run` pour migrer et créer l’administrateur des tests ; `StartupWithoutDatabaseTest` démarre le vrai backend sans base.
- Le BOM Spring Boot gère Liquibase 5 (FSL) : `backend/build.gradle.kts` impose `strictly("4.33.0")` à `liquibase-core` pour ses tests (même version que `migration/build.gradle.kts`, un écart fait échouer la résolution) ; vérifier avec `./gradlew dependencyInsight --dependency liquibase-core --configuration testRuntimeClasspath`.
- Migration : `Migrator` encapsule `LiquibaseException`/`UnexpectedLiquibaseException` dans `MigrationFailedException` ; ne jamais modifier un changeset appliqué ; build Docker du module impossible dans le bac à sable (TLS interceptée dans `docker build`) : image vérifiée en CI, exécution vérifiée en copiant `build/install/*/lib` dans une image distroless.
- Changer le schéma : un fichier dans `migration/src/main/resources/db/changelog/changes/`, inclus dans `db.changelog-master.yaml` ; transformations de données ou manipulation d’objets du stockage en Java (`customChange`). La migration s’exécute **avant** le redéploiement du backend : elle reste compatible avec le backend précédent (ajouter d’abord, supprimer à la release suivante).
