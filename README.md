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

## Installer sur un smartphone

1. Télécharger le dernier APK depuis la page **Releases** de ce dépôt.
2. Sur le téléphone, ouvrir le fichier APK téléchargé.
3. Autoriser l'installation depuis cette source si Android le demande.

L'APK fourni est un build de debug : il s'installe directement, sans passer par
le Play Store.

## Compiler depuis les sources

Prérequis : JDK 17, SDK Android (plateforme 34), Gradle 8.7.

```bash
export JAVA_HOME=/chemin/vers/jdk17
gradle assembleDebug
```

L'APK généré se trouve dans `app/build/outputs/apk/debug/app-debug.apk`.
