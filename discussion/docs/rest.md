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
| `channels/{channel}/messages?limit=30` | Historique du canal |
| `channels/{channel}/updates?after=42&id=a&id=b` | Nouveaux messages et état des messages demandés |
| `messages/{id}/replies?limit=30` | Réponses au message racine |
| `channels/{channel}/participants` | Auteurs et présence |
| `channels/{channel}/mentions` | Utilisateurs mentionnables |
| `search?q=budget&offset=0` | Recherche dans les canaux accessibles |
| `search?q=budget&channel=main&offset=0` | Recherche dans un canal |

Utiliser le champ `id` de la liste des canaux pour `{channel}`. Le canal général
a pour identifiant `main` et son nom peut être absent. Le champ `conversationId`
permet de rattacher les messages des résultats de recherche à cette liste.

L'historique et les réponses sont triés du plus récent au plus ancien. La limite va de 1 à 100.
Pour la page suivante, si `hasMore` vaut vrai, transmettre `nextBefore` dans le paramètre
`before` (borne exclue). Chaque entrée de `messages` contient `message`, `unread`,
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
