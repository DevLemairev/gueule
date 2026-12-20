# Grande Bouche

Petite appli Android (Android 12 et +) : une boîte à sons tenant sur un seul écran.

## Fonctionnalités

- À la **première installation**, deux sons sont fournis : « Rire méchant »
  et « Gong ».
- Ajouter des sons de **quatre façons** :
  - **téléchargement** depuis une bibliothèque en ligne (extraits courts de
    Freesound, sans compte) ;
  - **enregistrement avec le micro** (le blanc en début d'enregistrement est
    automatiquement retiré) ;
  - **import d'un fichier audio local** (sélecteur de fichiers du téléphone).
- Pour chaque son : un **nom** (obligatoire) et un **smiley** (optionnel).
- **Édition** d'un son (nom / smiley) via le bouton **crayon**.
- **Sélecteur de vitesse** par son : x0,25, x0,5, x1 (défaut), x1,5, x2, x2,5,
  x3 — le choix est mémorisé pour chaque son ; changer la vitesse arrête tous
  les sons en cours puis lance immédiatement celui-ci.
- **Lecture superposée** : les boutons de lecture permettent de jouer plusieurs
  sons ensemble (y compris le même plusieurs fois).
- **Suppression** d'un son via l'icône corbeille (fichier + bouton). Si un son
  porte déjà le même nom à l'ajout, une **confirmation de remplacement** est
  demandée (l'ancien fichier est alors effacé).
- **Partage d'un son** via le bouton de partage : vers les applis classiques
  (mail, WhatsApp…) ou via **Grande Bouche**, qui prépare un **SMS avec un lien
  https cliquable** ; à la réception, l'appli télécharge le son (smiley inclus)
  et le propose à l'ajout. Si l'appli n'est pas installée, une **page de
  secours** (GitHub Pages) propose d'installer l'APK de la dernière release.
- **Liste scrollable** avec un **pied de page fixe** contenant un lien
  **« Partager l'appli »** qui ouvre le partage standard avec le lien vers le
  dépôt GitHub.
- Les sons et leurs réglages sont stockés dans le stockage privé de l'appli :
  la liste est retrouvée à chaque ouverture.

## Installer sur un smartphone (utilisation simple)

1. Télécharger le dernier APK depuis la page **Releases** de ce dépôt.
2. Sur le téléphone, ouvrir le fichier APK téléchargé.
3. Autoriser l'installation depuis cette source si Android le demande.

L'APK fourni est un build de debug : il s'installe directement, sans passer par
le Play Store.

## Prérequis sur l'ordi (développeur)

Chemins utilisés sur la machine de développement :

- **JDK 17** : `$HOME/jdk17`
- **SDK Android** (plateforme 34, build-tools 34.0.0, platform-tools) : `$HOME/android-sdk`
- **Gradle 8.7** : `$HOME/gradle/8.7`
- **CLI GitHub `gh`** (publication des releases) : `$HOME/bin/gh`, à connecter
  à votre compte GitHub avec `~/bin/gh auth login` si nécessaire.

## 1/ Activer le mode développeur et le débogage USB sur le smartphone

1. **Paramètres → À propos du téléphone** : appuyer **7 fois** sur
   **« Numéro de build »** → le message « Vous êtes maintenant développeur ! »
   confirme l'activation.
2. **Paramètres → Options pour les développeurs** : activer l'interrupteur
   **« Débogage USB »** et accepter l'avertissement.
3. Brancher le téléphone en USB à l'ordi, le **déverrouiller**, et choisir
   **« Transfert de fichiers »** si le menu USB s'affiche.
4. Accepter le popup **« Autoriser le débogage USB ? »** sur le téléphone
   (cocher « Toujours autoriser depuis cet ordinateur »).

Vérification depuis l'ordi :

```bash
~/android-sdk/platform-tools/adb devices
```

Le téléphone doit apparaître dans la liste (éventuellement marqué `unauthorized`
la première fois : accepter alors le popup sur le téléphone).

## 2/ Pousser l'APK sur le téléphone depuis l'ordi

Compiler d'abord l'APK (section « Compiler » ci-dessous), le téléphone étant
branché en USB et le débogage USB activé :

```bash
# Installer ou mettre à jour l'appli sur le téléphone connecté
~/android-sdk/platform-tools/adb install -r /data/devvincent/work/projects/apps/gueule/app/build/outputs/apk/debug/app-debug.apk
```

## Compiler l'APK

```bash
cd /data/devvincent/work/projects/apps/gueule
export JAVA_HOME=$HOME/jdk17
$HOME/gradle/8.7/bin/gradle assembleDebug
```

L'APK généré se trouve dans `app/build/outputs/apk/debug/app-debug.apk`.

## 3/ Publier une nouvelle version sur GitHub

Pour chaque nouvelle version :

1. Incrémenter `versionCode` et `versionName` dans `app/build.gradle`
   (ex. `versionCode 9`, `versionName "1.8"`).
2. Compiler l'APK (section « Compiler » ci-dessus).
3. Commiter et pousser les changements :
   ```bash
   cd /data/devvincent/work/projects/apps/gueule
   git add .
   git commit -m "Version 1.8"
   git push
   ```
4. Créer la release GitHub avec le nouvel APK :
   ```bash
   cp app/build/outputs/apk/debug/app-debug.apk /tmp/gueule-1.8.apk
   ~/bin/gh release create v1.8 /tmp/gueule-1.8.apk \
     --title "Grande Bouche 1.8" --notes "Notes de la version 1.8"
   ```

   Adapter `1.8` / `v1.8` au numéro de version. Si `gh` n'est pas connecté :
   `~/bin/gh auth login`.

La release apparaît sur la page **Releases** du dépôt ; les utilisateurs n'ont
qu'à retélécharger le nouvel APK pour mettre l'appli à jour.

> **À ne pas oublier à chaque publication :** les liens en dur vers l'APK de la
> dernière release doivent être mis à jour avec la nouvelle version :
> - celui de la page de secours `add/index.html` ;
> - celui de `shareApp()` dans `MainActivity.kt` (partage de l'appli).
>
> URL concernée : `https://github.com/DevLemairev/gueule/releases/download/vX.Y/gueule-X.Y.apk`.
> Committez et pushez les fichiers modifiés.
