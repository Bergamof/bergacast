# Publier avec des outils automatisés

Publication d’épisodes par API, URL publiques, réglages du flux, limites connues et connexion administrateur.

## 1. Obtenir un jeton d’API

Dans l’administration : *Podcasts* → podcast → *Jetons d’API* → créer un jeton. Le jeton (`bgc_…`) n’est affiché **qu’une
seule fois** ; seule son empreinte SHA-256 est conservée. Il n’autorise que la publication et la lecture des épisodes de
ce podcast.

## 2. Publier un épisode

`POST /api/v1/{slug}/episodes` en `multipart/form-data` avec deux parties :

- `metadata` (JSON ; type de partie `application/json`, `text/plain`, `application/octet-stream` ou absent) : `title` (requis), `description`, `publicationDate`
  (ISO 8601 avec fuseau, défaut : maintenant), `guid` (défaut : UUID aléatoire, unique par podcast), `durationSeconds`,
  `season`, `episodeNumber`, `episodeType` (`FULL` par défaut, `TRAILER`, `BONUS`), `explicit` ;
- `audio` : le fichier, de type `audio/*` (sinon `415`).

```sh
# BERGACAST_TOKEN : le jeton `bgc_…` obtenu à l’étape 1.
curl -X POST 'https://podcasts.example.com/api/v1/mon-podcast/episodes' \
  -H "Authorization: Bearer $BERGACAST_TOKEN" \
  -H 'Idempotency-Key: episode-42' \
  -F 'metadata={"title":"Épisode 42","description":"Description de l’épisode","publicationDate":"2026-11-01T06:00:00Z","durationSeconds":1800};type=application/json' \
  -F 'audio=@episode-42.mp3;type=audio/mpeg'
```

Réponses : `201 Created` + `Location` + représentation HAL de l’épisode ; avec un `Idempotency-Key` déjà utilisé pour
ce podcast, le même épisode est renvoyé (`201`, même `Location`, aucune création) — idéal pour réessayer sans risque ;
`409` si le `guid` existe déjà ; `413` si le fichier dépasse `BERGACAST_MAX_UPLOAD_SIZE` ; `422` si les métadonnées
sont invalides (Problem Details avec un tableau `errors[{field, message}]`) ; `401`/`403` pour un jeton absent, invalide
ou d’un autre podcast. L’administration affiche la commande prête à copier pour chaque podcast.

Lister les épisodes : `GET /api/v1/{slug}/episodes?page=0&size=20&sort=publicationDate,desc` (même jeton).

## 3. URL publiques

Sur le stockage objet, relatives à `BERGACAST_MEDIA_BASE_URL` (la clé de l’objet est le chemin de l’URL) :

| URL | Contenu |
|-----|---------|
| `/{slug}.xml` | Flux RSS 2.0 (+ iTunes) à ajouter par son URL dans une application d’écoute ; il demande à Apple et Google de ne pas référencer le podcast dans leurs annuaires (`itunes:block`, `googleplay:block`). `Cache-Control: public, max-age=300`. |
| `/{slug}/image.{jpg\|png}` | Image de couverture envoyée (`Cache-Control: public, max-age=300`). |
| `/{slug}/episodes/{episodeId}/audio.{ext}` | Fichier audio (cache immuable d’un an). |

Sur le backend (`BERGACAST_PUBLIC_BASE_URL`) : `/robots.txt` (fichier statique, `Disallow: /` sauf Swagger UI et `/v3/api-docs`, lisibles par les agents, toutes les réponses portent
`X-Robots-Tag: noindex, nofollow`, la SPA aussi) ; les anciennes URL des flux, images et audios sont redirigées
(`301`) vers le même chemin sur le stockage, sans interroger la base.

Le flux est écrit sur le stockage à chaque modification du podcast, de son image ou de ses épisodes. Un épisode
programmé dans le futur n’y apparaît qu’à l’écriture suivante après sa date : `POST
/api/v1/podcasts/{slug}/feed-publications` (administrateur, bouton de l’administration) réécrit le flux à la demande,
comme après un échec d’écriture (`503`).

Les URL absolues des réponses de l’API (`feedUrl`, `audio.url`, `image.url`) pointent vers le stockage ;
`publishUrl` vers le backend.

## 4. Réglages du flux

Chaque podcast a un objet `feed`, appliqué à chaque génération du flux, dans cet ordre :

1. `includeFutureEpisodes` (défaut `false`) : sans cette option, les épisodes dont la `publicationDate` est future
   au moment où le flux est écrit sont exclus ; un épisode programmé apparaît à la prochaine écriture du flux après
   sa date (nouvelle publication, modification, ou réécriture à la demande).
2. `maxEpisodes` (entier ≥ 1, `null` = tous) : ne garde que les N épisodes les plus récents selon `evictOldestBy`
   (`PUBLICATION_DATE` ou `ADDED_DATE` = date d’upload), les plus anciens sortent du flux (ils restent en base).
3. `sortBy` (`PUBLICATION_DATE` | `ADDED_DATE`) et `sortDirection` (`DESC` | `ASC`) : ordre des items (départage par
   l’autre date, puis l’identifiant).

## Limites connues

- Un JWT administrateur reste valide jusqu’à 15 minutes après la suppression de l’administrateur ou le changement de
  son mot de passe (jetons sans état).
- Le flux est un instantané écrit à chaque modification : un épisode programmé n’apparaît pas tout seul à sa date.
- L’audio d’un épisode programmé dans le futur est accessible à qui connaît son URL.
- Une image de couverture de 3000 px ou moins est publiée telle quelle, métadonnées EXIF (GPS compris) incluses ; seules
  les images réduites sont ré-encodées sans métadonnées.

## Authentification administrateur

`POST /api/v1/access-tokens` avec `{"username": "…", "password": "…"}` renvoie
`200 {accessToken, tokenType: "Bearer", expiresIn: 900}`, à passer dans `Authorization: Bearer …`. Après 3 échecs
consécutifs pour un même identifiant, les connexions de cet identifiant sont refusées en `429` (en-tête `Retry-After`)
pendant 10 s, durée doublée à chaque nouvel échec (une heure au plus) jusqu’à une connexion réussie. Les corps JSON de
l’API sont limités à 256 Kio (`413` au-delà).
