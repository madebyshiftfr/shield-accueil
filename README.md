# Accueil Shield

Un écran d'accueil léger pour NVIDIA Shield TV (Android TV) : bandeau avec heure, météo et boutons,
4 grosses tuiles au centre et 8 petites tuiles modifiables autour.

- Aucune image, aucun service en arrière-plan, animations limitées au fondu et au zoom.
- Météo via Open-Meteo, mise à jour environ toutes les 30 minutes. Un appui sur la météo permet de choisir sa ville.
- Appui maintenu sur OK : changer ou retirer une tuile.
- Pied de page : stockage libre, RAM libre, réseau et adresse IP, boutons « Libérer la RAM », « Vider le cache » et « Applis ».
- Bouton « Veille » : écran noir, ou option anti-veille (écran de veille discret ou écran toujours allumé sur l'accueil).
- Badge « 1 » sur « Mise à jour » quand une nouvelle version est disponible.

## Installer sur la Shield

1. Installer l'appli **Downloader** depuis le Play Store de la Shield.
2. Autoriser Downloader à installer des applis inconnues quand la Shield le demande.
3. Dans Downloader, saisir l'adresse de l'APK :
   `https://github.com/madebyshiftfr/shield-accueil/raw/main/dist/Accueil-Shield.apk`
4. Installer.

## Mettre à jour

Dans l'appli, bouton **Mise à jour** du bandeau : elle compare la version avec `dist/version.txt`,
télécharge `dist/Accueil-Shield.apk` et lance l'installation.
Au premier usage, la Shield demande d'autoriser l'appli à installer des applis.

## Démarrer à la place de l'accueil Android (une seule fois)

Depuis un ordinateur sur le même Wi-Fi, avec le débogage USB / réseau activé sur la Shield :

```
adb connect ADRESSE_IP_DE_LA_SHIELD:5555
adb shell pm disable-user --user 0 com.google.android.tvlauncher
```

Pour revenir à l'accueil d'origine :

```
adb shell pm enable com.google.android.tvlauncher
```

## Compiler

```
gradle assembleRelease
```

Il faut le SDK Android (plateforme 34) ; l'APK est généré dans `app/build/outputs/apk/release/`.
