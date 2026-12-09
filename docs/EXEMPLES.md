# Exemples prêts à copier

Cartes de tableau de bord et automatisations pour Home Assistant, avec les capteurs créés par l'appli (`sensor.obd_leaf_...` et `sensor.obd_panda_...`). Elles n'utilisent que des cartes standard de HA : rien à installer.

> Les valeurs n'arrivent que lorsque le téléphone est à portée du boîtier et que la voiture répond. Pour suivre une charge à la maison, laissez un téléphone (même un vieux) près de la voiture avec l'appli active.

Pour les notifications, remplacez `notify.notify` par votre service, par exemple `notify.mobile_app_mon_telephone` (voir **Outils de développement > Actions**, tapez `notify`).

## Cartes de tableau de bord
Dans un tableau de bord : **Modifier > Ajouter une carte > Manuel**, puis collez le code.

### Leaf : batterie et charge
```yaml
type: vertical-stack
cards:
  - type: gauge
    entity: sensor.obd_leaf_charge
    name: Charge Leaf
    min: 0
    max: 100
    severity:
      red: 0
      yellow: 20
      green: 50
  - type: entities
    entities:
      - entity: sensor.obd_leaf_prise
        name: Prise
      - entity: sensor.obd_leaf_mode_charge
        name: Mode de charge
      - entity: sensor.obd_leaf_soh
        name: Santé batterie (SOH)
      - entity: sensor.obd_leaf_batterie_12v
        name: Batterie 12 V
      - entity: sensor.obd_leaf_kilometrage
        name: Compteur
      - entity: sensor.obd_leaf_derniere_lecture
        name: Dernière lecture
```

### Leaf : pression des pneus
Les pressions ne sont lues qu'en roulant (les capteurs des roues se réveillent au mouvement).
```yaml
type: glance
title: Pneus Leaf (bar)
columns: 4
entities:
  - entity: sensor.obd_leaf_pneu_avg
    name: AV G
  - entity: sensor.obd_leaf_pneu_avd
    name: AV D
  - entity: sensor.obd_leaf_pneu_arg
    name: AR G
  - entity: sensor.obd_leaf_pneu_ard
    name: AR D
```

### Grande Panda : moteur et défauts
```yaml
type: entities
title: Grande Panda
entities:
  - entity: sensor.obd_panda_kilometrage
    name: Compteur
  - entity: sensor.obd_panda_temp_moteur
    name: Température moteur
  - entity: sensor.obd_panda_tension_ecu
    name: Tension
  - entity: sensor.obd_panda_voyant_moteur
    name: Voyant moteur
  - entity: sensor.obd_panda_codes_defaut
    name: Codes défaut
  - entity: sensor.obd_panda_statut
    name: Statut
```

### Historique de la charge sur 24 h
```yaml
type: history-graph
title: Charge Leaf (24 h)
hours_to_show: 24
entities:
  - entity: sensor.obd_leaf_charge
```

### Alerte visible seulement en cas de défaut
```yaml
type: conditional
conditions:
  - condition: state
    entity: sensor.obd_panda_voyant_moteur
    state: allumé
card:
  type: markdown
  content: >
    ## ⚠️ Voyant moteur allumé
    Codes : **{{ states('sensor.obd_panda_codes_defaut') }}**
```

## Automatisations
Dans **Paramètres > Automatisations > Créer > Modifier en YAML**, collez le code.

### Fin de charge (Leaf)
Prévient quand la charge atteint 80 % ou quand la charge s'arrête alors que la voiture est encore branchée.
```yaml
alias: Leaf - fin de charge
mode: single
triggers:
  - trigger: numeric_state
    entity_id: sensor.obd_leaf_charge
    above: 80
    id: seuil
  - trigger: state
    entity_id: sensor.obd_leaf_mode_charge
    to: pas de charge
    from:
      - charge L1
      - charge L2
      - charge rapide
    id: arret
conditions:
  - condition: state
    entity_id: sensor.obd_leaf_prise
    state: branchée
actions:
  - action: notify.notify
    data:
      title: Leaf
      message: >
        {% if trigger.id == 'seuil' %}La batterie a dépassé 80 %{% else %}La charge est terminée{% endif %}
        ({{ states('sensor.obd_leaf_charge') }} %).
```

### Batterie 12 V faible
Une batterie 12 V au repos sous 12 V est à surveiller.
```yaml
alias: Voiture - batterie 12 V faible
mode: single
triggers:
  - trigger: numeric_state
    entity_id: sensor.obd_leaf_batterie_12v
    below: 12
    for: "00:05:00"
actions:
  - action: notify.notify
    data:
      title: Batterie 12 V
      message: "Batterie 12 V de la Leaf à {{ states('sensor.obd_leaf_batterie_12v') }} V."
```
Pour une autre voiture, utilisez son capteur de tension, par exemple `sensor.obd_panda_tension_12v_adaptateur`.

### Voyant moteur ou codes défaut
```yaml
alias: Voiture - voyant moteur
mode: single
triggers:
  - trigger: state
    entity_id: sensor.obd_panda_voyant_moteur
    to: allumé
  - trigger: state
    entity_id: sensor.obd_panda_codes_defaut
conditions:
  - condition: template
    value_template: >
      {{ states('sensor.obd_panda_codes_defaut') not in ['aucun', 'unknown', 'unavailable', '']
         or is_state('sensor.obd_panda_voyant_moteur', 'allumé') }}
actions:
  - action: notify.notify
    data:
      title: Voyant moteur
      message: "Codes défaut : {{ states('sensor.obd_panda_codes_defaut') }}"
```

### Pression des pneus basse (Leaf)
Seuil à adapter à la pression conseillée pour votre voiture (étiquette dans la portière).
```yaml
alias: Leaf - pneu sous-gonflé
mode: single
triggers:
  - trigger: numeric_state
    entity_id:
      - sensor.obd_leaf_pneu_avg
      - sensor.obd_leaf_pneu_avd
      - sensor.obd_leaf_pneu_arg
      - sensor.obd_leaf_pneu_ard
    below: 2.1
actions:
  - action: notify.notify
    data:
      title: Pneus Leaf
      message: "{{ trigger.to_state.name }} : {{ trigger.to_state.state }} bar. Pensez à regonfler."
```
