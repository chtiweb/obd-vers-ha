# OBD vers HA

Appli Android qui lit votre voiture par un boîtier OBD2 Bluetooth (BLE) et envoie les valeurs à **Home Assistant**, sans ESP32, sans cloud et sans abonnement. Le téléphone qui est dans la voiture fait le relais : il se connecte tout seul au boîtier quand la voiture est là, lit les données toutes les 30 secondes et les pousse dans HA.

![Écran de l'appli](captures/ecran-appli.png)

## Ce que fait l'appli
- Connexion automatique au boîtier dès qu'il émet (voiture allumée ou réveillée).
- Fonctionne en arrière-plan avec une notification permanente, repart seule après un redémarrage du téléphone.
- Envoie chaque valeur dans HA sous la forme `sensor.obd_leaf_...` ou `sensor.obd_panda_...` (API REST de HA, avec un jeton longue durée).
- Plusieurs téléphones possibles (par exemple un par conducteur) : l'appli indique qui conduisait.
- Écran sombre, une page par voiture, que l'on fait glisser. La version de l'appli et son état (voiture = lecture, lune = veille, carré = arrêtée) s'affichent en haut.
- **Veille à la maison** (facultatif) : quand le téléphone joint l'adresse locale de HA depuis 3 minutes, l'appli lâche le boîtier OBD pour laisser dormir la voiture et ne pas vider sa batterie 12 V. Elle fait une seule mesure de la batterie 12 V au repos 30 minutes après l'arrivée (`sensor.obd_<voiture>_tension_12v_repos`).
- Bandeau rouge si Home Assistant refuse le jeton.

## Voitures prises en charge
| Voiture | Valeurs lues |
|---|---|
| **Nissan Leaf** (ZE1, testée sur une 40 kWh) | charge batterie, état de santé (SOH), indice Hx, capacité (Ah), tension HT, batterie 12 V, prise, mode de charge, contact, vitesse, kilométrage, compteurs de charges rapides et normales, pression des 4 pneus (en roulant) |
| **Fiat Grande Panda** (hybride, 2024+) | kilométrage, vitesse, température moteur, tension, voyant moteur et codes défaut ; essence et autonomie en test |

> ⚠️ **Les autres voitures ne sont pas encore prises en charge.** Chaque constructeur utilise ses propres codes (PID) pour les données intéressantes (batterie, compteur…). Pour en ajouter une, voir [Ajouter une voiture](docs/COMPILER.md#ajouter-une-voiture). Les contributions sont bienvenues.

## Matériel
- Un téléphone Android 8 ou plus récent avec Bluetooth.
- Un boîtier OBD2 **Bluetooth Low Energy** compatible ELM327. Testé avec le **Vgate iCar Pro 2S** (il s'annonce sous le nom `IOS-Vlink`). Les boîtiers Bluetooth « classiques » (non BLE) ne fonctionnent pas.
- Home Assistant joignable depuis le téléphone (en local ou depuis Internet si vous voulez les données hors de chez vous).

## Installation
1. Téléchargez le fichier `.apk` dans la page [Releases](../../releases) du dépôt.
2. Suivez le **[tutoriel pas à pas](docs/TUTO.md)** : jeton HA, installation, réglages, vérification dans HA.

## Capteurs créés dans Home Assistant
Voir la [liste complète](docs/TUTO.md#5-les-capteurs-dans-home-assistant) et des [exemples de cartes et d'automatisations](docs/EXEMPLES.md) prêts à copier.

## Compiler soi-même
Pas besoin d'Android Studio : un script télécharge les outils et compile l'APK. Voir [docs/COMPILER.md](docs/COMPILER.md).

## Limites connues
- Un boîtier n'accepte qu'une seule connexion à la fois : si un téléphone (ou un ESP32) est connecté, les autres attendent.
- Les capteurs envoyés par l'appli disparaissent au redémarrage de HA jusqu'à la lecture suivante. Pour garder la dernière valeur, créez un capteur « template » à déclencheur (exemple dans le tutoriel).
- Grande Panda : pas de pression des pneus (la voiture mesure les pneus indirectement), niveau d'essence et autonomie à confirmer.

## Licence
MIT, voir [LICENSE](LICENSE). Projet personnel, sans lien avec Nissan, Fiat, Vgate ou Home Assistant. Utilisation à vos risques : l'appli ne fait que lire, elle n'écrit rien dans la voiture.
