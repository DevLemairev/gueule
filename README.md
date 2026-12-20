# Gueule

Petite appli Android (Android 12 et +) : une boîte à sons tenant sur un seul écran.

- Ajouter des sons en les **téléchargeant** depuis une bibliothèque en ligne
  (extraits courts de Freesound, sans compte), **ou** en les **enregistrant avec
  le micro** (le blanc en début d'enregistrement est automatiquement retiré).
- Pour chaque son : un **nom** et un **smiley**, puis un bouton de lecture.
- **Sélecteur de vitesse** par son : x0,25, x0,5, x1 (défaut), x1,5, x2, x2,5, x3 —
  le choix est mémorisé pour chaque son.
- **Suppression** d'un son via l'icône corbeille (fichier + bouton).
- Les boutons de lecture permettent de **superposer plusieurs sons** (y compris
  le même plusieurs fois) ; le sélecteur de vitesse arrête tous les sons en
  cours avant de lancer le sien.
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
   (ex. `versionCode 5`, `versionName "1.4"`).
2. Compiler l'APK (section « Compiler » ci-dessus).
3. Commiter et pousser les changements :
   ```bash
   cd /data/devvincent/work/projects/apps/gueule
   git add .
   git commit -m "Version 1.4"
   git push
   ```
4. Créer la release GitHub avec le nouvel APK :
   ```bash
   cp app/build/outputs/apk/debug/app-debug.apk /tmp/gueule-1.4.apk
   ~/bin/gh release create v1.4 /tmp/gueule-1.4.apk \
     --title "Gueule 1.4" --notes "Notes de la version 1.4"
   ```

   Adapter `1.4` / `v1.4` au numéro de version. Si `gh` n'est pas connecté :
   `~/bin/gh auth login`.

La release apparaît sur la page **Releases** du dépôt ; les utilisateurs n'ont
qu'à retélécharger le nouvel APK pour mettre l'appli à jour.

> **À ne pas oublier à chaque publication :** la page de secours
> `add/index.html` contient un lien en dur vers l'APK de la dernière release
> (URL `https://github.com/DevLemairev/gueule/releases/download/vX.Y/gueule-X.Y.apk`).
> Mettez ce lien à jour avec la nouvelle version, puis commitez et pushez
> `add/index.html` pour que la page de secours reste à jour.
