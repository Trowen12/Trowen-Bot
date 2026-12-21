# Database

PostgreSQL is started by the root `docker-compose.yml`.

Flyway owns schema changes in:
`backend/src/main/resources/db/migration/`

Do not manually modify an already-applied migration. Add a new versioned migration (for example `V2__add_market_ticks.sql`) for subsequent schema changes.

The initial schema establishes storage foundations only. It does not yet include all production requirements, retention policies, encryption, partitioning, or broker reconciliation workflows.
