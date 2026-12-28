# Tutoriel : installer et régler OBD vers HA

Comptez 15 minutes. Il vous faut le téléphone, le boîtier OBD2 branché dans la voiture, et un accès administrateur à Home Assistant.

## 1. Créer un jeton dans Home Assistant
1. Dans HA, cliquez sur votre nom en bas à gauche, puis sur l'onglet **Sécurité**.
2. Tout en bas, dans **Jetons d'accès longue durée**, cliquez sur **Créer un jeton** et nommez-le par exemple « OBD téléphone ».
3. Copiez le jeton (il ne s'affiche qu'une fois) et envoyez-le-vous sur le téléphone, par exemple dans une note. Ne le partagez avec personne : il donne accès à votre HA.

> Avec deux téléphones, créez un jeton par téléphone.

## 2. Trouver l'adresse Bluetooth du boîtier
L'appli a besoin de l'adresse Bluetooth (dite « MAC ») du boîtier, de la forme `AA:BB:CC:DD:EE:FF`.
1. Branchez le boîtier sur la prise OBD de la voiture (souvent sous le volant) et mettez le contact.
2. Installez l'appli gratuite **nRF Connect** (Play Store) et lancez un scan.
3. Repérez le boîtier : un Vgate iCar Pro 2S apparaît sous le nom **IOS-Vlink**. Notez l'adresse affichée en dessous.

> N'appairez pas le boîtier dans les réglages Bluetooth d'Android : l'appli s'y connecte elle-même.

## 3. Installer l'appli
1. Téléchargez le fichier `obd-vers-ha-X.Y.apk` depuis la page **Releases** du dépôt, directement sur le téléphone.
2. Ouvrez-le. Android demande d'autoriser l'installation depuis cette source : acceptez.
3. Play Protect peut avertir que l'appli est inconnue : choisissez **Installer quand même**.

## 4. Régler l'appli
1. Ouvrez **OBD vers HA** et acceptez les autorisations **Appareils à proximité** et **Notifications**.
2. L'écran **Réglages** s'ouvre. Remplissez :
   - **Votre prénom** : il sera affiché comme conducteur.
   - **Adresse de Home Assistant** : par exemple `http://192.168.1.50:8123` à la maison, ou votre adresse Internet (`https://...`) pour recevoir les données partout.
   - **Jeton d'accès** : collez le jeton de l'étape 1.
   - **Adresse Bluetooth** du boîtier de votre voiture (Leaf ou Grande Panda). Laissez l'autre vide.
   - Leaf : **capacité de la batterie** en kWh (40 ou 62) ou en Ah. Elle sert au calcul de l'état de santé.
   - **Adresse locale de HA** (facultatif, conseillé) : l'adresse de HA sur votre réseau, par exemple `http://192.168.1.50:8123`. Quand le téléphone la joint depuis 3 minutes (vous êtes rentré), l'appli se met en veille et n'interroge plus la voiture : sans cela, des lectures permanentes au garage empêchent la voiture de dormir et peuvent **vider sa batterie 12 V**. Laissez vide pour ne jamais mettre en veille.
3. Appuyez sur **Enregistrer**, puis sur **Tester HA**. Le message « Connexion à HA OK » doit s'afficher.
4. Dans **Fonctionnement permanent**, chaque ligne doit être verte. Touchez une ligne orange pour la corriger (batterie « Sans restriction », etc.).
5. Appuyez sur **Démarrer la lecture**. Une notification permanente affiche l'état de chaque voiture.

Réglages conseillés selon les marques :
- **Samsung** : Paramètres > Applis > OBD vers HA > Batterie > **Sans restriction**.
- **Xiaomi** : activez aussi **Démarrage automatique**.

## 5. Les capteurs dans Home Assistant
Ouvrez **Outils de développement > États** et cherchez `obd_`. Les capteurs apparaissent à la première lecture réussie.

**Nissan Leaf** (`sensor.obd_leaf_...`) : `charge` (%), `soh` (%), `indice_sante` (Hx, %), `capacite_ah`, `tension_hv`, `batterie_12v`, `prise`, `mode_charge`, `contact`, `rapport` (levier), `vitesse`, `kilometrage`, `charges_rapides`, `charges_normales`, `pneu_avg`, `pneu_avd`, `pneu_arg`, `pneu_ard` (bar, seulement en roulant).

**Fiat Grande Panda** (`sensor.obd_panda_...`) : `kilometrage`, `vitesse`, `temp_moteur`, `tension_ecu`, `voyant_moteur`, `nb_defauts`, `codes_defaut`, et en test `carburant_l` et `autonomie`.

**Pour les deux** : `statut`, `derniere_lecture`, `conducteur`, `tension_12v_adaptateur`.

Des cartes et automatisations prêtes à copier sont dans [EXEMPLES.md](EXEMPLES.md).

Une valeur que la voiture ne donne pas n'est simplement pas créée. Quand la voiture ne répond plus, l'appli espace les lectures (une toutes les 5 minutes) pour ménager la batterie 12 V.

## 6. Garder la dernière valeur après un redémarrage de HA
Les capteurs `obd_` sont créés par l'appli et disparaissent quand HA redémarre, jusqu'à la lecture suivante. Pour une carte qui affiche toujours la dernière valeur connue, créez un capteur template à déclencheur, par exemple dans `templates.yaml` :

```yaml
- trigger:
    - trigger: state
      entity_id: sensor.obd_leaf_charge
      not_to: [unknown, unavailable]
  sensor:
    - name: Leaf charge
      unique_id: leaf_charge_memo
      unit_of_measurement: "%"
      device_class: battery
      state: "{{ trigger.to_state.state }}"
```

HA restaure ce capteur au démarrage : il garde la dernière valeur reçue.

## 7. Tuiles facultatives de l'écran de l'appli
Quelques tuiles de l'appli lisent des capteurs que vous pouvez créer vous-même dans HA. Sans eux, la tuile affiche « — » :
- Leaf : `sensor.leaf_autonomie` (km), `sensor.leaf_soc_tableau` (% du tableau de bord), `sensor.leaf_dernier_trajet` et `input_number.leaf_consommation` (utilisé par le bouton « Régler l'autonomie »).
- Grande Panda : `sensor.grande_panda_dernier_trajet`, `sensor.grande_panda_trajets_jour`, `sensor.grande_panda_vitesse_max_jour`.

## En cas de souci
- **« Connexion à HA » en erreur** : vérifiez l'adresse (avec `http://` ou `https://`) et le jeton. Depuis l'extérieur, l'adresse locale ne marche pas.
- **Bandeau rouge « Jeton refusé par Home Assistant »** (depuis la version 3.1) : HA n'accepte plus le jeton, par exemple parce qu'il a été supprimé. Créez-en un nouveau (étape 1), touchez le bandeau, collez-le et appuyez sur **Enregistrer**.
- **La voiture reste grise** : vérifiez l'adresse Bluetooth, et qu'aucun autre appareil (autre téléphone, ESP32, appli OBD) n'est déjà connecté au boîtier.
- **L'appli s'arrête toute seule** : réglez la batterie sur « Sans restriction ».
- Le **Journal** de l'appli montre ce qui se passe. Joignez-en une capture si vous ouvrez un ticket (« Issue ») sur GitHub, en masquant votre adresse HA.

## Mettre à jour
Ouvrez le nouveau fichier `.apk` et touchez **Mettre à jour**. Vos réglages et votre jeton sont conservés.
