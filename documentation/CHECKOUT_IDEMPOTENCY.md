# Checkout idempotency and schema rollout

The POS supplies an optional UUID requestId on POST /api/orders. A repeat request from the same cashier with the same order contents returns the existing order; a reused ID with different contents returns HTTP 409. Client-supplied totals and prices are not part of the replay comparison. Old API clients without a request ID continue to work, but are not protected against duplicate submission.

The transaction locks the cashier row before looking up the request ID, and a unique constraint provides a database-level backstop. A successful replay returns the order's current representation, not a frozen response. The browser retains the key for the current page session on ambiguous failures; a reload or new tab does not retain it.

## Database rollout

Back up the database first. For installations using Hibernate ddl-auto=update, inspect the generated schema and confirm the constraint exists. For manually managed databases, apply the following once, before deploying the new application:

```sql
ALTER TABLE orders ADD COLUMN request_id VARCHAR(36);
ALTER TABLE orders ADD CONSTRAINT uk_orders_cashier_request UNIQUE (cashier_id, request_id);
```

These statements are suitable for PostgreSQL and MySQL, where existing NULL request IDs are allowed. Do not apply again if Hibernate already created the column or constraint. Verify by inspecting the schema. Do not rewrite historical orders.

## Verification

Use a disposable PostgreSQL database. Submit two simultaneous POSTs with the same cashier and UUID, verify that one order and one deduction are recorded, and retry with changed quantities to verify HTTP 409. Repeat with separate cashier accounts, and test retry after an intentionally lost response. No production database changes were performed by this pull request.
