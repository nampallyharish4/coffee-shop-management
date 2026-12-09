# Application architecture

This is a modular monolith. The React SPA and Spring Boot REST API are packaged into one production container; the browser does not connect directly to Supabase.

## Container and component view

```mermaid
flowchart TD
    A[Admin] --> SPA
    C[Cashier] --> SPA
    B[Barista] --> SPA
    I[Inventory manager] --> SPA
    subgraph App[Render application container]
        SPA[React / Vite SPA] --> API[Axios API client]
        API -->|REST JSON / Bearer JWT| SEC[Spring Security filter chain]
        SEC --> AUTH[Auth controller and service]
        SEC --> CTR[Order / Menu / Category / User / Inventory / Analytics controllers]
        AUTH --> JWT[JWT utility and user details service]
        CTR --> SVC[Business services]
        CTR -.-> ERR[Global exception handler]
        SVC --> JPA[JPA repositories]
        JWT --> JPA
        HEALTH[Actuator health probes]
    end
    JPA -->|JDBC| DB[(Supabase PostgreSQL)]
    HEALTH -->|Readiness checks database| DB
```

## Checkout and security

- Spring Security enforces roles on API requests independently of React route guards.
- A checkout UUID is scoped to the cashier. A database transaction locks the cashier row, looks up an existing request and atomically deducts aggregated ingredient demand for new orders.
- Cancellation uses an order lock and restores original inventory usage.
- Public Actuator health probes expose status only. Metrics are collected in-process; external monitoring and alerting are not configured.
- Destructive maintenance is disabled by default.

## Deployment and verification

The Docker build uses the repository root as its context, builds the React frontend from the npm lockfile, and packages the generated Vite assets into the Spring Boot JAR. Render health checks target the readiness endpoint. Local development can run the two processes separately with MySQL; production is configured for PostgreSQL.

GitHub Actions runs Java 21 unit and security tests, frontend tests/build, disposable PostgreSQL transaction integration tests and a production image build. OSV-Scanner scans dependencies and Dependabot proposes updates. These describe configured checks, not a guarantee that every check has passed.

## Schema migration gate

The current deployment still uses Hibernate schema update. Before moving to Flyway, inventory the live schema and existing migration history, back up the database, construct and test a versioned baseline on a restored copy, validate both PostgreSQL and MySQL support or explicitly retire MySQL, and only then switch Hibernate to validate. Do not automatically baseline an unknown live database or enable Flyway against it without verification. The checkout schema change is documented in [CHECKOUT_IDEMPOTENCY.md](CHECKOUT_IDEMPOTENCY.md).
