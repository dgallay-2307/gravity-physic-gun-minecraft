<div align="center">

![GMod Gravity & Physics Guns Banner](docs/images/banner.png)

# GMod Gravity, Physics & Portal Guns — Minecraft Fabric 1.20.1

[![Minecraft](https://img.shields.io/badge/Minecraft-1.20.1-brightgreen?style=for-the-badge)](https://www.minecraft.net/)
[![Mod Loader](https://img.shields.io/badge/Loader-Fabric-dbd0b4?style=for-the-badge)](https://fabricmc.net/)
[![Release](https://img.shields.io/github/v/release/dgallay-2307/gravity-physic-gun-minecraft?style=for-the-badge&color=00b8ff)](https://github.com/dgallay-2307/gravity-physic-gun-minecraft/releases)
[![Build](https://img.shields.io/github/actions/workflow/status/dgallay-2307/gravity-physic-gun-minecraft/release.yml?style=for-the-badge&label=Build%20JAR)](https://github.com/dgallay-2307/gravity-physic-gun-minecraft/actions)

Reproduit fidèlement le **Gravity Gun** d'*Half-Life 2*, le **Physics Gun** de *Garry's Mod* et le **Portal Gun** de *Portal 1 & 2* dans Minecraft **1.20.1 (Fabric)**, utilisables en **solo** comme en **multijoueur** (architecture client/serveur stricte).

[Télécharger la dernière version (.jar)](https://github.com/dgallay-2307/gravity-physic-gun-minecraft/releases/latest)

</div>

---

## Aperçu des armes 3D

Les trois armes disposent de modèles 3D détaillés créés sur mesure avec Blockbench (54 à 55 éléments chacun, griffes articulées en Y, chambre d'énergie lumineuse, pose à deux mains en vue 3e personne `F5`, rendu inventaire et vue première personne).

| Gravity Gun | Physics Gun |
| :---: | :---: |
| ![Gravity Gun Preview](docs/images/gravity_gun.png) | ![Physics Gun Preview](docs/images/physics_gun.png) |

<div align="center">

![Portal Gun Preview](docs/images/portal_gun.png)

</div>

---

## Fonctionnalités

### Gravity Gun (`gmodguns:gravity_gun`)
- **Portée de saisie : 30 blocs** (mobs, items au sol, TNT, bateaux, minecarts et blocs destructibles).
- **Transport de blocs complet :** les blocs saisis se détachent temporairement du monde (en préservant les données NBT comme le contenu des coffres/fours, sans duplication). Les blocs indestructibles (bedrock, portails, barrières, command blocks, etc.) sont protégés.
- **Lancer à la souris avec inertie :** donnez un coup de souris et relâchez le clic droit pour projeter un bloc ou un mob avec une vitesse proportionnelle à votre mouvement (jusqu'à `6.5` blocs/tick).
- **Gravité naturelle au relâchement :** si vous relâchez doucement, les mobs comme les blocs retombent sous l'effet de la gravité, et les blocs se replacent proprement sur la grille de voxels à l'atterrissage.
- **Propulsion violente (Clic gauche en maintenant) :** tire la cible à très haute vitesse (`4.2` blocs/tick), infligeant des **dégâts cinétiques proportionnels à la vitesse** et un fort recul aux créatures percutées (ainsi que des dégâts d'impact mural).
- **Impulsion directe / *Punt* (Clic gauche sans rien tenir) :** repousse et projette instantanément le mob ou le bloc visé jusqu'à `22.5` blocs.

### Physics Gun (`gmodguns:physics_gun`)
- **Portée de saisie : 60 blocs** (et jusqu'à **75 blocs** à la molette).
- **Faisceau lumineux cyan dynamique :** rayon courbé façon Garry's Mod (courbe de Bézier ondulante et pulsante triple couche) partant exactement du canon de l'arme vers la cible, visible en vue **1re personne**, en vue **3e personne (`F5`)** et pour **tous les joueurs en multijoueur**.
- **Contrôle de la distance à la molette :** rapprochez ou éloignez l'objet/mob tenu sans changer d'emplacement dans votre barre rapide.
- **Rotation 3D synchronisée (Yaw / Pitch) :** maintenez la touche **`R`** (configurable dans les Contrôles) et bougez la souris (ou la molette / `Shift + molette` par crans de 15°) pour faire pivoter précisément les blocs et entités sur leurs axes sans faire tourner votre caméra.
- **Système de *Freeze* persistant :** un **Clic gauche** pendant le maintien fige définitivement l'objet ou le mob dans les airs (`vélocité = 0`, sans gravité, IA des mobs suspendue, blocs figés solides sur lesquels on peut marcher). L'état figé est sauvegardé côté serveur (`PersistentState`) et **persiste après redémarrage du monde ou du serveur**.
- **Dégel instantané :** faites un nouveau **Clic droit** sur une cible figée pour la reprendre en main, ou visez-la sans rien tenir et appuyez sur **`R`** pour la dégeler et la laisser retomber.
- **Lancer par inertie :** comme le Gravity Gun, un mouvement rapide de souris suivi du relâchement du clic droit projette la cible dans la direction du geste.

### Portal Gun (`gmodguns:portal_gun`)
- **Projectiles lumineux rapides :** tire un projectile plasma **Bleu (`#00A2FF`)** au Clic gauche et **Orange (`#FF6A00`)** au Clic droit qui ouvre un portail 3D à l'impact.
- **Placement sur les 6 directions (murs, sols et plafonds) :** vérifie automatiquement la solidité de la surface (refuse bedrock, liquides, barrières et blocs non pleins) et l'espace libre devant la face (2 blocs de haut sur un mur). Un seul portail bleu et un seul portail orange actifs par joueur.
- **Rendu 3D animé :** ovale lumineux plaqué à `0.02` bloc de la surface avec contour brillant ondulant et particules ; **centre plein/opaque** tant que le binôme n'est pas posé, puis **vortex sombre tourbillonnant animé** dès que les deux portails sont liés.
- **Conservation du Momentum & Boucles infinies (*Speedy thing goes in, speedy thing comes out*) :**
  - Téléporte joueurs, mobs, items, flèches, TNT et blocs lancés au Gravity Gun en réinjectant la vitesse entrante le long de la normale de sortie (jusqu'à `4.8` blocs/tick).
  - Accumulation d'accélération dans les boucles verticales sol ↔ plafond avec redirection en plein vol vers un mur pour des sauts propulsés massifs (*fling*).
  - Réorientation automatique du joueur, immunité aux dégâts de chute lors de la traversée/boucle et cooldown ciblé par portail.
- **Fermeture instantanée :** touche dédiée **`G`** (configurable) pour refermer immédiatement les deux portails actifs.

---

## Commandes & Contrôles

### Gravity Gun
| Action | Touche / Souris | Effet |
| :--- | :--- | :--- |
| **Attraper & maintenir** | Maintenir **Clic droit** | Saisit l'entité ou le bloc visé (jusqu'à 30 blocs) |
| **Lâcher / Lancer à la souris** | Relâcher **Clic droit** | Dépose sous gravité ou projette selon la vitesse de la souris |
| **Propulser** | **Clic gauche** *(en maintenant)* | Propulse violemment la cible + dégâts d'impact cinétiques |
| **Impulsion (*Punt*)** | **Clic gauche** *(à vide)* | Projette directement la cible visée (jusqu'à 22.5 blocs) |

### Physics Gun
| Action | Touche / Souris | Effet |
| :--- | :--- | :--- |
| **Attraper & maintenir** | Maintenir **Clic droit** | Saisit l'entité/bloc (jusqu'à 60 blocs) ou libère une cible figée |
| **Rapprocher / Éloigner** | **Molette** *(en maintenant)* | Ajuste la distance entre 1.8 et 75 blocs |
| **Pivoter (libre)** | Maintenir **`R`** + **Souris** | Fait pivoter la cible sur Yaw / Pitch (caméra verrouillée) |
| **Pivoter (crans de 15°)** | Maintenir **`R`** + **Molette** *(+ Shift pour Pitch)* | Rotation précise par pas de 15° |
| **Figer dans les airs** | **Clic gauche** *(en maintenant)* | Fige définitivement la cible (persiste après redémarrage) |
| **Dégeler la cible visée** | **`R`** *(sans rien tenir)* | Dégèle le bloc ou le mob figé visé et réactive sa gravité |
| **Lâcher / Projeter** | Relâcher **Clic droit** | Relâche avec gravité et inertie de la souris |

### Portal Gun
| Action | Touche / Souris | Effet |
| :--- | :--- | :--- |
| **Portail Bleu** | **Clic gauche** | Tire un projectile bleu ouvrant un portail bleu (mur, sol, plafond) |
| **Portail Orange** | **Clic droit** | Tire un projectile orange ouvrant un portail orange lié au bleu |
| **Fermer les portails** | **`G`** *(configurable)* | Referme et supprime immédiatement vos deux portails actifs |

> Les trois armes sont accessibles dans l'onglet créatif dédié **GMod Guns** (ou via `/give @s gmodguns:gravity_gun`, `gmodguns:physics_gun` et `gmodguns:portal_gun`).

---

## Installation

### Prérequis
- **Minecraft** `1.20.1`
- **Fabric Loader** `>= 0.16.10` (recommandé : `0.16.14` ou plus récent)
- **Fabric API** pour `1.20.1`
- **Java 17**

### Étapes
1. Téléchargez le fichier `gmodguns-<version>.jar` depuis la page [**Releases**](https://github.com/dgallay-2307/gravity-physic-gun-minecraft/releases/latest).
2. Placez le `.jar` (ainsi que Fabric API `1.20.1`) dans le dossier `mods/` de votre client Minecraft (et du serveur en multijoueur).
3. Lancez Minecraft avec le profil Fabric 1.20.1 (`>= 0.16.10`).

---

## Compilation depuis les sources

```bash
# Compiler le mod (.jar dans build/libs/)
./gradlew build

# Lancer directement un client Minecraft de test
./gradlew runClient
```

### Releases automatiques (CI/CD)
À chaque push sur la branche `main`, le workflow GitHub Actions [release.yml](.github/workflows/release.yml) incrémente automatiquement le numéro de version sémantique (en commençant à `1.0.0`, puis `1.0.1`, `1.0.2`, ...), compile le `.jar` remappé et le publie automatiquement dans **GitHub Releases**.

---

## Licence
Distribué sous licence [MIT](LICENSE).
