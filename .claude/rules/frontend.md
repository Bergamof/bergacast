---
paths:
  - "frontend/**"
---

# Pièges et conventions : SPA

- Accessibilité de la SPA : boutons en attente en `aria-disabled` (jamais `disabled` : le focus tomberait sur `body`) ; formulaires d’édition recréés seulement si la ressource change (`{#key}` sur l’identité, jamais sur le contenu : le focus serait perdu), valeurs rechargées après succès ; focus déplacé sur un titre stable (`tabindex=-1`) après une suppression (`ConfirmButton.afterConfirm`) ; statut écrit après le déplacement du focus (`focusThenAnnounce`) ; un bouton qui disparaît (« Annuler l’envoi ») rend d’abord le focus au bouton d’envoi ; Playwright ne remonte aucune progression d’envoi sur une requête interceptée : `installControllableUploads` (`e2e/support.ts`) remplace XMLHttpRequest ; indicateur statique de `app.html` jusqu’au montage (premier chargement) ; Lighthouse ne voit ni le focus ni la largeur à 320 px : parcours Playwright + axe (`frontend/e2e/`).
- SvelteKit 3 : pas de `svelte.config.js` (config dans `vite.config.ts`) ; imports `#lib/*` (champ `imports` de package.json) avec extension explicite au lieu de `$lib` ; `resolve()` de `$app/paths` prend l’id de route avec groupe (`resolve('/(app)/podcasts')`).
- `@vitest/coverage-v8` a `vitest` en peer exact : toujours les monter ensemble (groupe Dependabot `vitest`).
- Frontend : les routes importent `#lib/….ts`, `src/lib` garde des imports relatifs entre ses propres modules (convention, pas d'écart à corriger).
- Une alerte `npm audit` sans correctif se traite par une entrée datée de `frontend/npm-audit-exceptions.json` (accord d'Adrien), jamais en baissant le seuil ; la retirer dès qu'un correctif existe.
- `engine-strict=true` : Node ≠ 26 ou npm ≠ 12.2.2 → `npm ci` échoue ; installer `npm install -g npm@12.2.2`.
- `frontend/lighthouse/` simule l’API (audit Lighthouse et e2e) : à tenir à jour quand les ressources de l’API changent.
