# Compiler l'appli

Sous Linux (ou WSL sous Windows), avec Java 17 ou plus récent, `curl`, `unzip` et `zip`. Pas besoin d'Android Studio.

```bash
cd app
bash get-tools.sh                  # télécharge android.jar, aapt2, dx et apksig dans /tmp/tools
keytool -genkeypair -storetype PKCS12 -keystore ma-cle.p12 -alias obd -keyalg RSA -keysize 2048 -validity 10000
KS=ma-cle.p12 KSPASS=votre-mot-de-passe bash build.sh
```

L'APK signé est créé dans `/tmp/obdbuild/out/obd-vers-ha.apk`.

> Gardez votre clé `.p12` et son mot de passe pour vous, et ne les mettez jamais dans le dépôt (le `.gitignore` les exclut). Android n'accepte une mise à jour que si elle est signée avec la même clé que l'appli installée.

Le numéro de version se règle en haut de `build.sh` (`VC` et `VN`).

## Organisation du code
| Fichier | Rôle |
|---|---|
| `ObdService.java` | Service de premier plan : scan Bluetooth permanent, un fil par voiture |
| `BleElm.java` | Liaison BLE avec le boîtier ELM327 |
| `Obd.java` | Envoi des commandes AT / OBD et lecture des réponses multi-trames |
| `CarLink.java` | Boucle commune : connexion, lecture périodique, envoi à HA |
| `LeafLink.java`, `PandaLink.java` | Les requêtes propres à chaque voiture |
| `HaClient.java` | Envoi à Home Assistant (`POST /api/states/sensor.obd_...`) |
| `MainActivity.java` | Écran de l'appli et réglages |
| `Watchdog.java`, `BootReceiver.java` | Relance après arrêt ou redémarrage du téléphone |

## Ajouter une voiture
1. Copiez `PandaLink.java` en `MaVoitureLink.java` et changez le nom court (`"panda"`) : il donne le préfixe des capteurs (`sensor.obd_<nom>_...`).
2. Dans `poll()`, envoyez vos requêtes avec `obd.query("<en-tête>", "<requête>", <délai ms>)` puis publiez chaque valeur avec `post(...)`. Les PID standards se demandent sur l'en-tête `7DF` (mode 01).
3. Ajoutez un réglage d'adresse Bluetooth dans `Settings.java` et `MainActivity.java`, et créez le lien dans `ObdService.java`.

Pour trouver les PID d'un modèle, le projet communautaire [OBDb](https://github.com/OBDb) en recense beaucoup (un dépôt par modèle).
