# API REST Discussion

Le chemin de base est `/silverpeas/services/discussion/{componentId}`, par exemple
`/silverpeas/services/discussion/discussion42`. Utiliser l'authentification REST Silverpeas
et le type `application/json` pour les échanges. Le rôle minimal est rédacteur.
Les gestionnaires peuvent consulter tous les canaux. Le serveur vérifie les droits du
demandeur sur le canal, y compris pour les actions qui reçoivent uniquement un identifiant
de message.

## Lecture

| GET | Résultat |
| --- | --- |
| `channels` | Canaux accessibles, y compris les archives, avec compteurs `unread` et `mentions` |
| `channels/{channel}/pins` | Messages épinglés du plus récent au plus ancien (`id`, `author`, `excerpt`) |
| `channels/{channel}/messages/{id}/context` | Message ciblé puis messages précédents du canal ou du fil identifié par `threadRootId`. Utiliser `nextBefore` pour poursuivre dans cet historique. |
| `channels/{channel}/events` | Agendas accessibles en écriture (`calendars`), nombre de personnes invitées (`inviteCount`) et horaires proposés (`defaults.zone`, `defaults.start`, `defaults.end`). |
| `channels/{channel}/visio` | Disponibilité de la visioconférence (`available`) et nombre de destinataires (`invitees`). |
| `channels/{channel}/messages?limit=30` | Historique du canal |
| `channels/{channel}/updates?after=42&id=a&id=b` | Nouveaux messages et état des messages demandés |
| `messages/{id}/updates?after=42&id=a` | Actualisation du fil du message racine |
| `messages/{id}/replies?limit=30` | Réponses au message racine |
| `channels/{channel}/participants` | Auteurs, avatar et présence visible pour le demandeur |
| `channels/{channel}/publications` | Publications citées accessibles au demandeur, triées par titre |
| `channels/{channel}/files` | Fichiers partagés avec leurs métadonnées et capacités de visualisation |
| `channels/{channel}/mentions` | Utilisateurs mentionnables dans ce canal (`id`, `name`, `avatar`) |
| `search?q=budget&offset=0` | Recherche dans les canaux accessibles |
| `search?q=budget&channel=main&offset=0` | Recherche dans un canal |

Utiliser le champ `id` de la liste des canaux pour `{channel}`. Le canal général
a pour identifiant `main` et son nom peut être absent. Le champ `conversationId`
permet de rattacher les messages des résultats de recherche à cette liste.

L'historique et les réponses sont triés du plus récent au plus ancien. La limite va de 1 à 100.
Pour la page suivante, si `hasMore` vaut vrai, transmettre `nextBefore` dans le paramètre
`before` (borne exclue). Le champ `manager` de la page indique si l’utilisateur est gestionnaire
de l’instance. Dans un canal actif, un gestionnaire ou l’auteur peut modifier
ou supprimer un message non supprimé. Le serveur vérifie les droits et la version
à chaque opération.

Chaque entrée de `messages` contient `message`, `unread`,
`replies`, `unreadReplies`, `likes`, `files` et `images`. Le champ `message.createdAt`
est exprimé en millisecondes depuis l'époque Unix. Retirer de l'affichage le texte des
messages dont `deleted` vaut vrai.

Pour actualiser le canal, utiliser le `syncSequence` de la première page puis de chaque
réponse à `updates` comme paramètre `after`. Répéter `id` pour les messages visibles à
rafraîchir (100 maximum). Fusionner par identifiant et poursuivre tant que
`syncSequence` est inférieur à `lastSequence`. La recherche renvoie directement les
messages et les champs `total`, `nextOffset` et `hasMore`.

## Écriture

| Méthode | Chemin | Corps JSON |
| --- | --- | --- |
| POST | `channels/{channel}/messages` | `{"body":"Bonjour"}` |
| POST | `messages/{id}/replies` | `{"body":"Merci"}` |
| PUT | `messages/{id}` | `{"body":"Texte corrigé","version":2}` |
| DELETE | `messages/{id}?version=2` | Aucun |
| POST | `messages/{id}/like` | `{"liked":true}` ou `{"liked":false}` |
| POST | `channels/{channel}/visible` | `["m1","m3"]` (1 à 100 identifiants visibles pendant au moins `readVisibilityMs`, fourni par la page) |
| POST | `channels/{channel}/read` | `{"sequence":42}` |

Les écritures renvoient HTTP 204, sauf la réaction qui renvoie le compteur et l'état
de la réaction du demandeur. Pour une mention, insérer `@[Nom affiché](123)` dans
le texte avec un identifiant fourni par `mentions`. Les fichiers et images existants
sont consultables dans les entrées de l'historique.

Utiliser la version reçue avec le message pour modifier ou supprimer celui-ci.
En cas de conflit (409), recharger le message avant de proposer une nouvelle modification.
Une donnée invalide peut produire un 400. En cas de refus d'accès (403), actualiser
les canaux et retirer du cache local les données devenues inaccessibles.

## Envoyer des pièces jointes

Pour publier dans un canal ou répondre à un message, utiliser le même POST avec
`multipart/form-data`. Laisser le client HTTP générer la frontière multipart.
Utiliser `body` pour le texte, `files` pour chaque document et `images` pour chaque
image à afficher dans le message. Répéter ces noms sans suffixe `[]`.
Le texte est facultatif en présence d'au moins une pièce jointe.

Exemple avec une session Silverpeas authentifiée dans un fichier de cookies.

```bash
curl -b cookies.txt -F 'body=Compte rendu' -F 'files=@compte-rendu.pdf' \
  -F 'images=@photo.jpg' \
  "$BASE/channels/main/messages"

curl -b cookies.txt -F 'files=@annexe.pdf' "$BASE/messages/$MESSAGE_ID/replies"
```

`BASE` est l'URL complète de l'instance REST. Les limites de nombre et de taille
sont celles de l'instance Discussion. Un fichier vide, une image invalide ou un
dépassement de ces limites entraîne le rejet de tout le message (400).

### Live discussion

POST `live-token` with the authenticated mobile session returns a single-use token for
`/silverpeas/ws/{token}/sse/common`. Renew it on reconnect. Filter events by instanceId.
DISCUSSION_CHANGED invalidates REST data. DISCUSSION_TYPING is ephemeral and scoped
by channelScope and threadRootId. Apply increasing revisions per user and expire after ttl ms.
POST `channels/{channel}/typing?tab={clientId}&active=true&threadRootId={root}`
on input, omitting threadRootId outside threads. Send active=false on stop. No draft text is sent.

### Notifications

GET `messages/{id}/channel` resolves a notification target with the current user's access rights.
GET and PUT `channels/{channel}/notifications` use `{"mode":"MENTIONS","desktop":true}`.
Mode is ALL, MENTIONS or NONE for this channel. The optional desktop setting applies to the
entire instance. Silvermail delivery and mobile Firebase registration remain independent.

### Visioconférence

`POST channels/{channel}/visio` accepte `{"title":"Réunion","threadRootId":"…"}`.
Omettre `threadRootId` pour publier directement dans le canal. Le titre est obligatoire
(160 caractères maximum). Le service vérifie les droits et la disponibilité, publie le lien
et invite les destinataires du canal comme sur desktop. La réponse contient `id`, `title`
et `url`. Le client ne doit pas republier le lien.

### Événement

`POST channels/{channel}/events` crée un événement dans un agenda de l’espace.
Exemple de corps JSON pour un canal, avec les dates locales du profil Silverpeas :

```json
{"calendarId":"cal","title":"Réunion","description":"","start":"2026-12-22T09:00","end":"2026-12-22T10:00"}
```

Ajouter `threadRootId` pour publier dans un fil. Le titre est obligatoire (160 caractères
maximum), la description facultative (2 000 caractères maximum). Le serveur vérifie les
droits sur le canal et l’agenda, invite les participants et publie le lien de l’événement.
La réponse contient `id` et `url`.

### Vote

`GET channels/{channel}/votes` liste les applications Vote de l’espace accessibles en
création (`id`, `label`, `forcedAnonymous`). `POST channels/{channel}/votes` crée le vote
et publie son lien dans le canal ou le fil indiqué par le champ facultatif `threadRootId`.
La réponse contient `id` et `url`.

```json
{"instanceId":"pollingStation16","question":"Quand ?","answers":["Lundi","Mardi"],"multiple":false,"anonymous":true}
```

Hors Discussion, `GET /silverpeas/services/votes/{instanceId}` renvoie une liste vide
ou la seule application autorisée. Un POST sur cette même URL (sans `threadRootId`)
crée le vote sans annonce et répond 204. Le rôle publisher ou supérieur est requis.
Dans les deux cas, la question est limitée à 160 caractères et les 2 à 10 réponses
doivent être distinctes, avec 200 caractères maximum par réponse.

### Boîte à idées

`GET channels/{channel}/ideas` liste les boîtes à idées de l’espace accessibles en
écriture (`id`, `label`). `POST channels/{channel}/ideas` propose une idée et publie
son titre et son permalien dans le canal ou le fil indiqué par `threadRootId` (facultatif).
La réponse contient `id`, `url` et `pending`. La modération reste celle de la boîte cible.

```json
{"boxId":"suggestionBox17","title":"Atelier","description":"Partager nos pratiques"}
```

Hors Discussion, `GET /silverpeas/services/ideas/{boxId}` renvoie `label`, `writable`
et `items` (idées publiées). `GET /silverpeas/services/ideas/{boxId}/{id}` vérifie
les droits de consultation de l’idée et fournit son contenu HTML. `POST` sur la
collection exige le rôle rédacteur ou supérieur et le même corps sans `threadRootId`.
Il ne publie aucune annonce. Le titre (160 caractères) et la description en texte
simple (2 000 caractères) sont obligatoires pour les deux parcours.

La fiche indique si l’idée est publiée (`validated`) et si l’utilisateur peut
participer (`canParticipate`). SPMobile utilise les services Silverpeas existants
`/silverpeas/services/comments/{boxId}/Suggestion/{id}` et
`/silverpeas/services/rating/{boxId}/Suggestion/{id}` pour les idées validées.
