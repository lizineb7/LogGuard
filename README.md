# LogGuard

LogGuard est une plateforme de surveillance de logs et de détection d'attaques (un mini-SIEM), réalisée en **Jakarta EE 10** dans le cadre d'un projet académique. Elle collecte les logs de plusieurs applications, les indexe, y détecte des comportements suspects et prévient l'analyste en direct.

Tout le projet tourne dans **9 conteneurs Docker** et démarre avec une seule commande.

- [Fonctionnalités](#fonctionnalités)
- [Démarrage rapide](#démarrage-rapide)
- [Architecture](#architecture)
- [Conteneurisation](#conteneurisation)
- [Règles de détection](#règles-de-détection)
- [Simuler des attaques](#simuler-des-attaques)
- [API REST](#api-rest)
- [Structure du dépôt](#structure-du-dépôt)
- [Développement](#développement)

## Fonctionnalités

- **Collecte** des logs en UDP (syslog) et en HTTP (JSON).
- **Recherche** plein texte, statistiques et tableaux de bord Grafana.
- **Détection** automatique : force brute, compte compromis, pic d'erreurs, pic de latence.
- **Alertes** sans doublons, envoyées par e-mail et affichées en direct dans la console (WebSocket).
- **Réaction** : traitement des alertes et blocage de l'IP attaquante.
- **Rapport PDF** de sécurité des dernières 24 heures.
- **Deux rôles** : `ANALYST` (consulte, traite, bloque) et `ADMIN` (gère aussi les règles et les utilisateurs).

## Démarrage rapide

**Prérequis :** Docker avec Docker Compose v2. Java, Maven et Node.js ne sont pas nécessaires : la compilation se fait dans les images.

Depuis la racine du dépôt :

```bash
docker compose -f deploy/docker-compose.yml up -d --build
```

Le premier lancement est plus long, car Docker télécharge les images et les dépendances. Vérifiez ensuite que `loguard`, `auth-service`, `api-service` et `web-service` sont `healthy` :

```bash
docker compose -f deploy/docker-compose.yml ps
```

| Interface | Adresse | Comptes de démonstration |
|---|---|---|
| Console LogGuard | http://localhost:8080 | `admin` / `admin123` (ADMIN), `analyst` / `analyst123` (ANALYST) |
| Boutique de démo | http://localhost:8081 | `alice` / `alice123`, `bob` / `bob123`, `admin` / `secret` |
| Grafana | http://localhost:3000 | aucun (lecture anonyme) |
| MailHog (e-mails d'alerte) | http://localhost:8025 | aucun |

Pour arrêter en gardant les données :

```bash
docker compose -f deploy/docker-compose.yml down
```

Pour arrêter **et supprimer** les données PostgreSQL et Elasticsearch :

```bash
docker compose -f deploy/docker-compose.yml down -v
```

## Architecture

### Vue d'ensemble

![Schéma d'architecture de LogGuard : les sources envoient leurs logs à la plateforme, qui les indexe dans Elasticsearch, détecte les attaques et prévient l'analyste](assets/architecture.svg)

- **(A) Indexation :** chaque log est envoyé à Elasticsearch, où la console et Grafana le lisent.
- **(B) Détection :** le même log passe dans le moteur de règles, qui peut créer une alerte dans PostgreSQL et prévenir l'analyste.
- **Blocage (pointillés) :** quand l'analyste bloque une IP, la plateforme envoie la liste à `auth-service`, qui refuse alors ses requêtes.

### Parcours d'un log, de l'émission à l'alerte

```mermaid
sequenceDiagram
    autonumber
    participant S as Service simulé
    participant I as ingestion.war
    participant Q as File JMS « logs »
    participant M as MDB LogConsumer
    participant E as Elasticsearch
    participant R as RuleEngine
    participant P as PostgreSQL
    participant U as Analyste

    S->>I: ligne de log (UDP ou HTTP)
    I->>Q: LogEvent en JSON
    Q->>M: onMessage() (jusqu'à 4 en parallèle)
    M->>E: indexation par lots (100 logs ou 2 s)
    M->>R: évaluation par les 4 détecteurs
    opt seuil dépassé
        R->>P: crée l'alerte ou met à jour celle déjà ouverte
        opt nouvelle alerte
            R-->>U: e-mail (MailHog) et notification WebSocket
        end
    end
```

La file JMS sépare la réception, qui doit rester rapide, du traitement, qui est plus lent. Elle est durable et absorbe les pics de trafic.

### Technologies

| Domaine | Technologies |
|---|---|
| Backend | Java 17, Jakarta EE 10 (Servlet, JSP, CDI, EJB, JMS, JPA, JAX-RS, WebSocket, Security, Mail) |
| Serveur | WildFly 34, avec ActiveMQ Artemis pour JMS |
| Données | PostgreSQL 16, Elasticsearch 8.15 |
| Interface | React 19, TypeScript, Vite, Tailwind CSS, TanStack Query, Recharts |
| Observabilité | Grafana 11.2 |
| Rapport PDF | OpenPDF |
| Build et tests | Maven multi-module, JUnit 5 |

## Conteneurisation

### Les 9 conteneurs

Tout est décrit dans [`deploy/docker-compose.yml`](deploy/docker-compose.yml). Les versions des images sont fixées dans [`deploy/.env`](deploy/.env).

| Conteneur | Image | Port sur la machine | Rôle |
|---|---|---|---|
| `loguard` | construite, base WildFly | 8080, 5514/udp | La plateforme : `ingestion.war` et `ROOT.war` |
| `web-service` | construite, base WildFly | 8081 | Boutique de démo, logs en UDP |
| `auth-service` | construite, base WildFly | 8082 | Vérifie les logins, logs en UDP, refuse les IP bloquées |
| `api-service` | construite, base WildFly | 8083 | API de commandes, logs en HTTP |
| `simulator` | construite, base Alpine | aucun | Génère le trafic normal en continu, et les attaques à la demande |
| `postgres` | `postgres` | 5432 | Règles, alertes, comptes, IP bloquées |
| `elasticsearch` | `elasticsearch` | 9200 | Stockage et recherche des logs |
| `grafana` | `grafana/grafana` | 3000 | Tableaux de bord |
| `mailhog` | `mailhog/mailhog` | 8025 | Faux serveur SMTP qui affiche les e-mails d'alerte |

### Construction des images

Les images de la plateforme et des services utilisent un **build en deux étapes** : Maven compile dans une première image, puis seuls les WAR sont copiés dans l'image WildFly finale.

```mermaid
flowchart LR
    src["Code source"]

    subgraph p["platform.Dockerfile"]
        direction LR
        p1["Étape 1 : Maven + JDK 17<br/>compile les WAR et l'interface React"]
        p2["Étape 2 : WildFly<br/>pilote PostgreSQL + configure.cli"]
        p1 -->|"ingestion.war, ROOT.war"| p2
    end

    subgraph s["sim-service.Dockerfile"]
        direction LR
        s1["Étape 1 : Maven + JDK 17<br/>compile le module MODULE"]
        s2["Étape 2 : WildFly<br/>un seul WAR"]
        s1 -->|"ROOT.war"| s2
    end

    subgraph b["simulator/Dockerfile"]
        b1["Alpine + bash + curl<br/>scripts de scénarios"]
    end

    src --> p1
    src --> s1
    src --> b1
    p2 --> i1["loguard"]
    s2 --> i2["auth-service<br/>api-service<br/>web-service"]
    b1 --> i3["simulator"]
```

- **Un seul Dockerfile pour les trois services simulés** : l'argument `MODULE` choisit le module Maven à compiler.
- **WildFly est configuré pendant la construction** : [`deploy/wildfly/configure.cli`](deploy/wildfly/configure.cli) crée la file JMS `logs`, la source de données `LogGuardDS` et la liaison SMTP vers MailHog.
- **Les caches Maven et npm** sont conservés entre deux constructions.

### Réseau, démarrage et données

- **Réseau :** Compose crée un réseau commun. Les conteneurs se joignent par leur nom, par exemple `http://elasticsearch:9200` ou `loguard:5514`.
- **Ordre de démarrage :** `loguard` attend que PostgreSQL et Elasticsearch soient prêts, `web-service` attend `auth-service`, et `simulator` attend les trois services.
- **Santé :** PostgreSQL, Elasticsearch, la plateforme et les trois services ont un `healthcheck`.
- **Données :** les volumes `pgdata` (PostgreSQL) et `esdata` (Elasticsearch) survivent à un `down`, mais pas à un `down -v`.
- **Grafana :** la source de données et les tableaux de bord sont montés depuis [`deploy/grafana`](deploy/grafana), sans réglage manuel.

### Variables d'environnement principales

Elles se modifient dans `docker-compose.yml`.

| Variable | Conteneur | Rôle |
|---|---|---|
| `LOG_TRANSPORT` | services simulés | `udp` ou `http` : façon d'envoyer les logs |
| `INGESTION_HOST`, `INGESTION_UDP_PORT` | services en UDP | Destination des logs UDP |
| `INGESTION_HTTP_URL` | services en HTTP | Destination des logs HTTP |
| `DB_HOST`, `ES_URL` | `loguard` | Adresses de PostgreSQL et d'Elasticsearch |
| `ALERT_EMAIL_TO` | `loguard` | Destinataire des e-mails d'alerte |
| `MONITORED_SERVICES` | `loguard` | Services affichés dans la carte de santé |
| `LOGUARD_DEV_TOOLS` | `loguard` | `true` affiche le menu « Simulate attack » |
| `ADMIN_PASSWORD`, `ANALYST_PASSWORD` | `loguard` | Mots de passe initiaux de la console (facultatif, lus à la création des comptes) |

## Règles de détection

Valeurs par défaut, modifiables par un `ADMIN` dans l'écran **Rules**, sans redémarrage :

| Règle | Se déclenche quand | Seuil | Cooldown | Gravité |
|---|---|---|---|---|
| `BRUTE_FORCE` | une IP échoue plusieurs fois à se connecter | 5 échecs en 60 s | 120 s | HIGH |
| `SUSPICIOUS_LOGIN` | une IP réussit à se connecter après plusieurs échecs | 3 échecs en 300 s | 300 s | CRITICAL |
| `ERROR_BURST` | un service renvoie trop d'erreurs | 10 erreurs en 30 s | 120 s | MEDIUM |
| `LATENCY_SPIKE` | un service devient trop lent (10 requêtes minimum) | moyenne de 1000 ms sur 60 s | 180 s | MEDIUM |

Tant qu'une alerte est ouverte pour la même règle et la même IP (ou le même service), les nouveaux déclenchements la mettent à jour au lieu d'en créer une autre. Le cooldown est le délai minimum entre deux nouvelles alertes.

## Simuler des attaques

**Depuis la console :** connectez-vous en `admin`, puis ouvrez le menu **Simulate attack**.

**En ligne de commande :**

```bash
docker compose -f deploy/docker-compose.yml run --rm --no-deps simulator brute-force
```

Remplacez `brute-force` par l'un de ces scénarios :

| Scénario | Raccourci | Résultat attendu |
|---|---|---|
| `brute-force` | `make attack` | Alerte `BRUTE_FORCE` |
| `credential-stuffing` | `make stuffing` | Alerte `BRUTE_FORCE` |
| `compromise` | `make compromise` | Alerte `SUSPICIOUS_LOGIN` |
| `error-burst` | `make incident` | Alerte `ERROR_BURST` |
| `slow` | `make slow` | Alerte `LATENCY_SPIKE` |
| `spike` | `make spike` | Pic de trafic dans Grafana, sans alerte |

Si vous relancez la même attaque aussitôt, il est normal de ne pas voir de nouvelle alerte : l'alerte ouverte est mise à jour, ou le cooldown est en cours.

## API REST

L'API est exposée sous `http://localhost:8080/api`. Toutes les routes demandent une session, sauf le login.

| Ressource | Usage | Rôle |
|---|---|---|
| `/auth/login`, `/auth/logout`, `/auth/me` | Session | public pour le login |
| `/alerts` | Liste, compteurs, détail, changement de statut | ANALYST, ADMIN |
| `/logs/search` | Recherche dans les logs | ANALYST, ADMIN |
| `/stats/summary`, `/stats/timeseries` | Chiffres et courbes | ANALYST, ADMIN |
| `/blocked-ips` | Blocage et déblocage d'IP | ANALYST, ADMIN |
| `/reports/summary.pdf` | Rapport PDF | ANALYST, ADMIN |
| `/system/health` | Santé de la plateforme | ANALYST, ADMIN |
| `/rules` | Lecture des règles, modification | lecture : tous ; modification : ADMIN |
| `/users` | Gestion des comptes | ADMIN |
| `/system/simulate-attack` | Attaques de démonstration | ADMIN |

Deux points d'entrée sont en dehors de `/api` : `POST /ingestion/logs` pour recevoir des logs, et le WebSocket `/ws/alerts` pour les alertes en direct.

## Structure du dépôt

```text
LogGuard/
├── common/                 Bibliothèque partagée : émission et parsing des logs, filtres
├── simulated-services/     Les trois applications surveillées
│   ├── web-service/        Boutique (Servlets + JSP)
│   ├── auth-service/       API de connexion
│   └── api-service/        API de commandes
├── ingestion-service/      ingestion.war : réception UDP et HTTP, envoi dans la file JMS
├── processing-engine/      ROOT.war : MDB, règles, alertes, API REST, sécurité, rapport
│   └── frontend/           Console React
├── simulator/              Scénarios de trafic et d'attaques (bash)
├── deploy/                 Docker Compose, Dockerfiles, configuration WildFly et Grafana
└── assets/                 Schéma d'architecture du README
```

## Développement

**Compiler et lancer les tests** (JDK 17 et Maven requis) :

```bash
mvn test
```

**Travailler sur l'interface sans Docker**, avec une API simulée (Node.js requis) :

```bash
npm --prefix processing-engine/frontend ci
npm --prefix processing-engine/frontend run dev:mock
```

**Reconstruire seulement la plateforme** après une modification :

```bash
docker compose -f deploy/docker-compose.yml up -d --build loguard
```

**Suivre les logs de la plateforme :**

```bash
docker compose -f deploy/docker-compose.yml logs -f --tail 100 loguard
```
