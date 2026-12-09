# LeafStats

Observatoire mondial des statistiques économiques, sociales, professionnelles et environnementales.

## Version 0.3.0
- Sélection de 12 pays pour consulter leurs séries officielles.
- 13 indicateurs : emploi, économie, finance, population, santé, éducation, environnement et numérique.
- Recherche dans les indicateurs.
- Historique jusqu'à 70 observations annuelles lorsque la source les fournit.
- Cache hors ligne distinct par pays, avec conservation des séries non récupérées lors d'une synchronisation partielle.

## Vision
Explorer les statistiques publiques, suivre leur évolution annuelle et comparer les territoires, en commençant par la France puis en élargissant au monde.

## Sources
Banque mondiale connectée pour les indicateurs présents dans le catalogue. INSEE, Eurostat, OCDE, OIT/ILOSTAT, OMS, FAO et Nations unies sont prévues pour les prochaines intégrations.

## Règles de fiabilité
- Sources officielles uniquement.
- Chaque donnée conserve sa source, son indicateur, son unité, son territoire et sa période de référence.
- Observations, estimations et prévisions doivent être distinguées.
- Aucun chiffre fictif n'est affiché comme une statistique réelle.
- Les données téléchargées restent consultables hors ligne.

## Thèmes
Emploi, recrutement, métiers, banques et finance, économie, entreprises, logement, éducation, santé, population, environnement, énergie, transports et comparaisons internationales.

## Technologie
Android natif, Kotlin, Jetpack Compose.
