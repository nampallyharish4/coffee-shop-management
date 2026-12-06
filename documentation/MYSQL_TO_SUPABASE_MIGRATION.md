# MySQL to Supabase migration

The migration runner copies the coffee-shop tables from MySQL into an empty PostgreSQL database, such as a Supabase project. It preserves IDs, relationships, and stored values, then verifies each table's row count. The target is never cleared or merged: the runner stops if any target application table already contains rows.

## Before migrating

1. Create a Supabase project and copy its JDBC-compatible PostgreSQL connection details from the Supabase dashboard. Use an SSL-enabled connection. If the direct database host is not reachable from your machine, use the Supabase session pooler connection details.
2. Take a private backup of the MySQL database and stop the app or otherwise prevent writes during the migration.
3. Configure the following environment variables in the same PowerShell session that will run the script. Do not commit credentials or paste them into source files:

   - `MYSQL_SOURCE_URL` — JDBC URL for the local MySQL `coffee_shop` database.
   - `MYSQL_SOURCE_USERNAME` and `MYSQL_SOURCE_PASSWORD` — source database credentials.
   - `SPRING_DATASOURCE_URL` — the Supabase JDBC URL.
   - `SPRING_DATASOURCE_USERNAME` and `SPRING_DATASOURCE_PASSWORD` — Supabase database credentials.
   - `SPRING_DATASOURCE_DRIVER=org.postgresql.Driver`
   - `SPRING_JPA_DIALECT=org.hibernate.dialect.PostgreSQLDialect`
   - `SPRING_JPA_HIBERNATE_DDL_AUTO=update`

   PowerShell example for non-secret settings (enter the real values locally):

   ```powershell
   $env:MYSQL_SOURCE_URL = 'jdbc:mysql://localhost:3306/coffee_shop?useSSL=false&serverTimezone=UTC&allowPublicKeyRetrieval=true'
   $env:SPRING_DATASOURCE_DRIVER = 'org.postgresql.Driver'
   $env:SPRING_JPA_DIALECT = 'org.hibernate.dialect.PostgreSQLDialect'
   $env:SPRING_JPA_HIBERNATE_DDL_AUTO = 'update'
   ```

4. Ensure the Supabase project is dedicated to this app and its application tables are empty. The migration starts Hibernate with sample-data seeding disabled, so it can create the schema without inserting demo records.

## Run the migration

From the repository root, run:

```powershell
.\scripts\migrate-mysql-to-supabase.ps1
```

The runner checks that the source is MySQL, the target is PostgreSQL, all expected tables exist, and the target application tables are empty. It copies records in foreign-key order inside a target transaction, resets generated-ID sequences, and verifies copied row counts. Any error rolls back the target transaction where possible and fails the command; it does not print connection credentials.

The migration covers users, roles, user-role mappings, categories, inventory items, menu items and ingredients, orders and order items, payments, and inventory usage.

## Point the deployed backend to Supabase

The Render blueprint no longer creates a separate Render PostgreSQL database. The supplied Supabase project URL is configured as a JDBC PostgreSQL URL in `render.yaml`. During the first blueprint setup, provide the following `sync: false` values in the Render dashboard:

- `SPRING_DATASOURCE_USERNAME` — the database username shown by Supabase (typically `postgres` for a direct connection).
- `SPRING_DATASOURCE_PASSWORD` — the database password from the Supabase project.

The URL must use `jdbc:postgresql:` and SSL (`sslmode=require`). For Render, use the Supabase session pooler host, port, and database name from the project's **Connect** dialog. Shared session-pooler usernames include the project reference (for example, `postgres.<project-ref>`); direct connections use `postgres`. Keep the URL host-only: Spring receives the username and password from separate environment variables, so never embed credentials as `user:password@host` or commit them to the repository. The `NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY` is not used by this server-side JDBC integration and is not a database password. Also set:

```text
SPRING_DATASOURCE_DRIVER=org.postgresql.Driver
SPRING_JPA_DIALECT=org.hibernate.dialect.PostgreSQLDialect
SPRING_JPA_HIBERNATE_DDL_AUTO=update
APP_DATA_SEED_ENABLED=false
```

These settings are already configured by `render.yaml`; only the database username and password need to be supplied. The Docker entrypoint honors the explicit `SPRING_DATASOURCE_URL`. Keep the Supabase password in Render's secret environment configuration, not in Git. Set `ALLOWED_ORIGINS` to the deployed Vercel origin.
