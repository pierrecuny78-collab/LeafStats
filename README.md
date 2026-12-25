# LeafStats

Observatoire mondial des statistiques économiques, sociales, professionnelles et environnementales, comparaisons entre pays et indicateurs, et suivi personnel de prix et d'objets.

## Version 0.4.0
- 34 indicateurs officiels Banque mondiale (emploi, économie, prix et inflation, finance, population, santé, éducation, science, énergie, environnement, numérique) pour 49 territoires, recherche de pays et d'indicateurs, thèmes, favoris et récents dès l'Accueil.
- Détail par indicateur : graphique d'évolution multi-séries, barres, classement des pays (dernière valeur et année affichées), résumé plus bas/plus haut/moyenne/variation, historique annuel complet.
- Comparer : un indicateur entre 6 pays maximum (graphique + classement + années communes), ou jusqu'à 4 indicateurs d'un pays en base 100 (évolutions comparées, unités différentes).
- Prix et inflation officiels : inflation IPC, indice des prix (2010 = 100), déflateur du PIB.
- Énergie et science : renouvelables, électricité renouvelable/fossile, importations d'énergie, consommation d'électricité, R&D, brevets.
- Mes prix : suivi personnel d'objets/produits saisi par l'utilisateur (ajout, relevés datés, évolution, plus bas/plus haut/moyenne, prix cible avec alerte locale), recherche et favoris. Données personnelles jamais mélangées aux statistiques officielles.
- Seuils/objectifs locaux par indicateur et pays, alertes affichées dans l'application.
- Export CSV (stats du pays, prix personnels) et JSON réimportable des prix ; import sans doublons, sélecteur de fichiers sans filtre strict.
- Cache hors ligne par pays conservé lors d'une synchronisation partielle (même format qu'en 0.3.x, migration sans perte), erreurs réseau explicites, mode calme, journal de plantage lisible.

## Sources
Banque mondiale connectée pour les indicateurs du catalogue. INSEE, Eurostat, OCDE, OIT/ILOSTAT, OMS, FAO et Nations unies restent des intégrations futures possibles.

## Règles de fiabilité
- Sources officielles uniquement pour les statistiques publiques.
- Chaque donnée conserve sa source, son indicateur, son unité, son territoire et sa période de référence.
- Observations et estimations sont étiquetées ; aucune prévision n'est présentée comme un fait.
- Aucun chiffre fictif n'est affiché comme une statistique réelle.
- Les données téléchargées restent consultables hors ligne ; les prix personnels sont saisis par l'utilisateur et restent sur le téléphone.

## Technologie
Android natif, Kotlin, Jetpack Compose. Tests unitaires de la logique (comparaisons, prix personnels, export/import, cache, seuils) dans `app/src/test`.
