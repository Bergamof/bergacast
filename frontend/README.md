# Bergacast — interface d’administration

SPA SvelteKit (Svelte 5, TypeScript, `adapter-static`) servie à la racine de son propre domaine par
[static-web-server](https://static-web-server.net) (image `Dockerfile`). Elle consomme l’API REST `/api/v1` du backend
(HAL + Problem Details, JWT), éventuellement sur une autre origine (CORS).

Prérequis et commandes : [README du dépôt](../README.md#développement). Organisation du code :
[architecture](../docs/architecture.md).

## Configuration à l’exécution

`/config.js`, chargé par `src/app.html` avant l’application, définit `globalThis.bergacastConfig.apiUrl` : l’URL du
backend (`src/lib/runtime-config.ts`). En développement (`static/config.js`), elle est vide : l’API est sur la même
origine grâce au proxy Vite. Dans l’image, `docker/docker-entrypoint.sh` réécrit ce fichier au démarrage à partir de
`BERGACAST_API_URL` (obligatoire, origine http(s) seulement) : une seule image sert tous les environnements. Réglages
du serveur (cache, en-têtes de sécurité, fichiers précompressés) : `docker/static-web-server.toml`.
