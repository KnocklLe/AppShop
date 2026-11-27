<p align="center">
  <img src="docs/screenshots/icone.png" width="112" alt="Icône Mon Budget Courses">
</p>

<h1 align="center">Mon Budget Courses</h1>

<p align="center">
  Préparer ses courses, scanner ses tickets de caisse et tenir son budget — en français, en euros, hors connexion, synchronisable entre appareils.
</p>

<p align="center">
  <img alt="Android 8+" src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white">
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-2.4-7F52FF?logo=kotlin&logoColor=white">
  <img alt="Jetpack Compose" src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white">
  <img alt="Hors ligne" src="https://img.shields.io/badge/100%25-hors%20ligne-166534">
  <img alt="Tests" src="https://img.shields.io/badge/tests-67%20r%C3%A9ussis-16A34A">
</p>

---

Application Android native pensée pour une utilisation à une main sur un grand écran
(optimisée pour le Xiaomi 17T Pro, 1280×2772). Les données restent sur le téléphone : pas de compte,
pas de publicité. Seule exception, facultative : la synchronisation entre tes appareils via ton propre dépôt GitHub privé.

## Aperçu

| Accueil | Achat rapide | Liste de courses | Scanner |
|:---:|:---:|:---:|:---:|
| <img src="docs/screenshots/01_accueil.png" width="200"> | <img src="docs/screenshots/02_achat_rapide.png" width="200"> | <img src="docs/screenshots/03_liste.png" width="200"> | <img src="docs/screenshots/04_scanner.png" width="200"> |

| Recadrage | Vérification du ticket | Fiche du ticket | Historique |
|:---:|:---:|:---:|:---:|
| <img src="docs/screenshots/05a_recadrage.png" width="200"> | <img src="docs/screenshots/05_verification.png" width="200"> | <img src="docs/screenshots/07_ticket.png" width="200"> | <img src="docs/screenshots/06_historique.png" width="200"> |

| Budget | Statistiques | Assistant d'économies | Mode sombre |
|:---:|:---:|:---:|:---:|
| <img src="docs/screenshots/08_budget.png" width="200"> | <img src="docs/screenshots/09_statistiques.png" width="200"> | <img src="docs/screenshots/10_assistant.png" width="200"> | <img src="docs/screenshots/11_accueil_sombre.png" width="200"> |

## Fonctionnalités

**Tableau de bord** — budget du mois (reste, % utilisé, montant disponible par jour), dépenses de la
semaine, nombre de passages en magasin, montant moyen par achat, graphique des 6 derniers mois,
dernières dépenses et trois gros boutons : *Achat rapide*, *Nouvelle liste*, *Scanner*.

**Achat rapide** — un montant, éventuellement un magasin (suggestions), et c'est enregistré.
Catégorie, date et commentaire sont facultatifs. Bouton « Annuler » juste après la saisie.

**Listes de courses** — plusieurs listes, produits classés par rayon (fruits et légumes, viandes et
poissons, produits laitiers, boulangerie, boissons, épicerie, surgelés, hygiène, entretien, autres),
quantités, prix unitaires, total calculé en direct, cases à cocher, budget par liste, produits
habituels réutilisables, catégorie devinée automatiquement. *Terminer les courses* crée **une seule**
dépense, mise à jour si la liste est modifiée ensuite.

**Scan des tickets de caisse**
- Scanner de documents ML Kit (détection des bords, recadrage, filtres), appareil photo ou galerie.
- Recadrage manuel, rotation et amélioration de la lisibilité.
- Reconnaissance de texte **sur l'appareil** : magasin, adresse, date et heure, produits, quantités,
  prix au kilo, remises, total HT, total TTC, montant réellement payé (carte, espèces avec rendu,
  titres-restaurant, bons d'achat).
- Écran de vérification : chaque information est modifiable, les éléments douteux sont signalés en orange,
  l'écart entre la somme des articles et le total est détecté.
- Détection des doublons (même ticket, même photo, ou achat déjà saisi autrement — avec rattachement).
- Ticket illisible : nouvelle photo ou saisie manuelle du montant, la photo est conservée.

**Portefeuille de tickets** — photos, magasin, date, montant et produits ; recherche par magasin,
produit, date ou montant ; modification, suppression et partage de la photo.

**Budget** — mensuel, hebdomadaire, par catégorie et par liste, avec code couleur :
🟢 maîtrisé, 🟠 80 % atteints, 🔴 dépassé.

**Historique** — par jour, semaine, mois ou tout ; regroupé par date, magasin ou catégorie ;
filtre par origine (achat rapide, liste, ticket) ; recherche.

**Statistiques** — période au choix (dont personnalisée), totaux mensuel et annuel, moyenne par passage,
courbe cumulée face au budget, catégories les plus coûteuses (anneau interactif), magasins,
comparaison de 6 mois, réductions obtenues.

**Assistant d'économies** — comparaison avec le mois précédent (global et par catégorie), semaine ou
achat inhabituel, projection de fin de mois, budget par jour, comparaison de prix entre magasins,
économies réalisées, estimation des prochaines courses et du mois suivant. Chaque conseil est calculé
**uniquement** à partir des dépenses enregistrées.

**Notifications** (toutes désactivables) — 80 % du budget, budget dépassé, rappel pour préparer une liste,
bilan hebdomadaire, bilan mensuel.

**Synchronisation entre appareils** — bouton « Synchroniser » sur l'accueil. Chaque appareil échange un
fichier `sync.json` (et les photos des tickets) dans un **dépôt GitHub privé** : dépenses, articles, tickets,
listes, produits habituels, catégories et budgets. Fusion enregistrement par enregistrement : la modification
la plus récente l'emporte, les suppressions sont propagées, une écriture simultanée d'un autre appareil est
détectée puis refusionnée. Jeton d'accès chiffré par l'Android Keystore ; les dépôts publics sont refusés.

**Mettre à jour** — *Paramètres › Mettre à jour* recherche une nouvelle version dans les
[Releases](https://github.com/KnocklLe/AppShop/releases) de ce dépôt, la télécharge, vérifie le fichier
(empreinte SHA-256, nom du paquet, numéro de version) et ouvre l'installateur d'Android. Une bannière apparaît
sur l'accueil quand une version est disponible (vérification au plus une fois par jour, désactivable).
Les données sont conservées.

**Paramètres** — budgets, thème clair / sombre / système, catégories (ajout, renommage, couleurs,
icônes, ordre), export CSV (dépenses ou articles, compatible Excel), rapport PDF, archive ZIP des tickets,
sauvegarde et restauration complètes, suppression des données, page de confidentialité.

## Installation

### Depuis un APK

1. Télécharger `MonBudgetCourses-x.y.z.apk` depuis la page
   [Releases](https://github.com/KnocklLe/AppShop/releases) (le fichier `-x86_64` est réservé aux émulateurs).
2. L'ouvrir sur le téléphone. Android / HyperOS demande d'autoriser l'installation
   d'applications inconnues pour cette source : accepter.
3. Les versions suivantes s'installent depuis l'application : *Paramètres › Mettre à jour*.

### Publier une nouvelle version

Augmenter `versionCode` et `versionName` dans `app/build.gradle.kts`, puis :

```bash
./gradlew assembleRelease                      # APK téléphones (ARM)
gh release create v1.2.1 MonBudgetCourses-1.2.1.apk --title "Mon Budget Courses 1.2.1" --notes "…"
```

Les APK doivent être signés avec la même clé que la version installée, sinon Android refuse la mise à jour.

### Compiler

Prérequis : JDK 17 ou plus récent, SDK Android avec la plateforme 37.2 (`platforms;android-37.2`).
Créer un fichier `local.properties` à la racine contenant `sdk.dir=<chemin du SDK Android>`.

```bash
./gradlew testDebugUnitTest   # tests unitaires et d'intégration
./gradlew assembleDebug       # APK de développement (toutes architectures)
./gradlew assembleRelease     # APK optimisé (R8) pour téléphones ARM
./gradlew assembleRelease -PwithX86   # même APK + x86_64, pour l'émulateur
```

L'APK release est signé avec la clé de développement locale, suffisante pour une installation
personnelle. Une publication sur le Play Store demanderait une clé de signature dédiée.

## Synchronisation : mise en place

1. Sur github.com, créer un dépôt **privé** (il peut rester vide), par exemple `mes-courses-sync`.
2. *Settings › Developer settings › Personal access tokens › Fine-grained tokens › Generate new token* :
   accès limité à ce seul dépôt, permission **Contents : Read and write**, date d'expiration au choix.
3. Dans l'application : *Paramètres › Synchronisation*, saisir `proprietaire/depot` et le jeton, puis *Tester*.
4. Faire de même sur chaque appareil, puis toucher **Synchroniser** (bouton ⟳ de l'accueil).

Dans le dépôt, les données se trouvent dans `mon-budget-courses/sync.json` et les photos dans
`mon-budget-courses/tickets/` (dossier modifiable).

## Architecture

```
app/src/main/java/fr/monbudgetcourses/
├── core/           Money (centimes), Quantity, périodes (semaine du lundi), dates FR, texte
├── domain/         Kotlin pur, sans Android, entièrement testé
│   ├── budget/       seuils 80 % / 100 %, budget journalier
│   ├── allocation/   répartition d'une dépense par catégorie (plus fort reste)
│   ├── products/     catégorisation automatique des produits
│   ├── receipt/      analyse des tickets (ReceiptParser, OcrRowAssembler), doublons
│   └── analytics/    statistiques et assistant d'économies
├── data/           Room (entités, DAO), dépôts, DataStore, sauvegarde et exports CSV/PDF/ZIP
├── ocr/            ML Kit Text Recognition, préparation des images (EXIF, recadrage, contraste, dHash)
├── notifications/  alertes de budget, WorkManager (rappels, bilans)
├── update/         recherche, téléchargement vérifié et installation des mises à jour (Releases GitHub)
├── sync/           format sync.json, fusion (SyncMerger), moteur, client API GitHub, jeton chiffré
└── ui/             Compose Material 3 : thème, composants, graphiques Canvas, écrans, navigation typée
```

| Brique | Choix |
|---|---|
| Langage / UI | Kotlin 2.4, Jetpack Compose (BOM 2026.11.01), Material 3 |
| Base de données | Room 2.8 (SQLite local), DataStore pour les réglages |
| OCR | ML Kit Text Recognition 16.0.1 (modèle intégré, hors ligne) |
| Scan | ML Kit Document Scanner 16.0.0, repli appareil photo + recadrage maison |
| Tâches de fond | WorkManager 2.12 |
| Build | AGP 9.5.3, Gradle 9.8.2, compileSdk 37.2, minSdk 26, targetSdk 36 |
| Tests | JUnit 4, Robolectric 4.18, Room en mémoire |

## Calculs fiables

- Tous les montants sont stockés en **centimes** (`Long`) et les quantités en millièmes :
  aucun calcul monétaire en virgule flottante, arrondis au centime explicites.
- Achats rapides, listes et tickets alimentent **une seule** table de dépenses : une liste ne produit
  jamais plus d'une dépense (index unique) et un ticket peut être rattaché à un achat déjà saisi.
- La répartition par catégorie utilise la méthode du plus fort reste : la somme des catégories est
  toujours exactement égale au total.

## Confidentialité

- Permissions : notifications ; Internet pour la synchronisation GitHub (rien n'est envoyé tant qu'elle
  n'est pas configurée et lancée) et pour la recherche de mises à jour (simple lecture de la page Releases
  publique, sans aucune donnée personnelle) ; installation de mises à jour (toujours confirmée dans
  l'installateur d'Android). Aucune permission caméra ou stockage.
- La reconnaissance de texte s'exécute sur le téléphone ; les photos sont stockées dans l'espace privé de
  l'application, invisible depuis la galerie.
- Les sauvegardes et exports ne sont créés qu'à la demande, à l'emplacement choisi (stockage,
  Google Drive…). La sauvegarde automatique d'Android, si elle est activée, exclut les photos.

## Tests

67 tests automatisés :

- **Calculs** : formats et saisies en euros, arrondis, seuils de budget, budget journalier, répartition par catégorie.
- **Tickets** : formats Carrefour et Lidl, quantités et prix au kilo, remises, ticket partiellement illisible,
  texte OCR réel issu de ML Kit, total absent, espèces avec rendu, bon d'achat, date future rejetée,
  reconstitution des colonnes OCR, confiance faible.
- **Doublons et assistant** : même ticket, même photo, achat déjà saisi, conseils et statistiques.
- **Synchronisation** : fusion (plus récent, suppressions, égalité déterministe, une dépense par liste),
  client GitHub contre un faux serveur reproduisant l'API (conflits de version, base64, photos, dépôt public refusé),
  deux appareils simulés (envoi, réception, modification, suppression, conflit, écriture simultanée),
  migration d'une base de la version 1.0.0.
- **Mises à jour** : comparaison de versions, choix de l'APK selon le processeur, téléchargement refusé si
  incomplet, corrompu ou si ce n'est pas l'application.
- **Base de données** (Robolectric) : achat rapide puis suppression, liste validée deux fois sans doublon,
  rattachement ticket / achat rapide, suppression de catégorie, sauvegarde puis restauration, export CSV.

Les parcours complets ont aussi été vérifiés sur émulateur Android 16 (format 1280×2772 et 360 dp),
en mode clair et sombre, hors connexion, en version de développement et en version release optimisée.

## Limites connues

- La qualité de lecture dépend de la photo : un ticket thermique pâle ou froissé demandera parfois
  quelques corrections dans l'écran de vérification.
- Le scanner de documents s'appuie sur les services Google Play, qui téléchargent leur module au premier
  usage (connexion nécessaire une seule fois). Sans eux, *Photo* + recadrage manuel fonctionnent hors ligne.
- La synchronisation est manuelle (bouton) et nécessite un compte GitHub avec un dépôt privé et un jeton
  d'accès. Si une même dépense est modifiée sur deux appareils avant synchronisation, seule la modification
  la plus récente est gardée (pas de fusion champ par champ).
- Les rappels et bilans peuvent arriver avec quelques minutes de décalage (planification économe en batterie).
