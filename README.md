![CI](https://github.com/gbolahan507/giveaway/actions/workflows/ci.yml/badge.svg)

# Giveaway API

A neighbourhood surplus-giveaway API. Post things you don't need; neighbours claim them.

## Live

Deployed on **AWS ECS Fargate** behind an Application Load Balancer, in
eu-west-2, against a private RDS PostgreSQL 18 instance.

```bash
curl https://<service>.eu-west-2.on.aws/actuator/health
curl https://<service>.eu-west-2.on.aws/items
```

The database is not publicly reachable: it accepts connections only from the
security group the task runs with. The same container image runs on a laptop,
in Docker Compose and on AWS — only the environment variables differ
(`DATABASE_URL`, `DB_USER`, `DB_PASSWORD`).

> The service is torn down between demos to avoid running up a bill (~$50 a
> month left running, most of it the load balancer). Express Mode assigns a
> new hostname on each deploy, so the URL above is a shape rather than an
> address — it redeploys from the image already in ECR in about ten minutes.

## The problem

Two people tap "Claim" on the same sofa at the same instant. Exactly one must win,
the other must be told no — and the loser must **never** be told yes.

The naive version reads the item, checks `status == AVAILABLE` in Java, then saves.
Under concurrency both requests pass the check before either writes, both are told
they won, and the second write silently overwrites the first — a **lost update**.

## The solution

The check and the write happen in one atomic statement:

```sql
UPDATE items
SET status = 'CLAIMED', claimed_by = :userId, claimed_at = :now
WHERE id = :itemId AND status = 'AVAILABLE';
```

The database decides the winner. The number of rows affected is the answer:

- **1 row** → this request won → `200 OK`
- **0 rows** → someone else got there first → `409 Conflict`

No `SELECT ... FOR UPDATE`, no version column, and no lock held across a network
round trip — an optimistic compare-and-set on the status itself.

Other rules: claiming your own item → `403`; re-claiming an item you already hold
→ `200` (idempotent); the poster's contact details are hidden until you've claimed.

## The proof

`ClaimConcurrencySpec` (Spock) fires two claims at the same moment:

- two threads wait on a `CountDownLatch`, released together so they genuinely collide
- outcomes are collected through `Future.get()`, so exceptions inside threads reach the assertions
- it asserts on the **pair**: exactly one success **and** exactly one conflict

To prove the test catches the bug, I removed `AND status = 'AVAILABLE'` and re-ran it.
It failed with two successes — both users told `claimedByMe=true` — then passed again
once the condition was restored.

The spec runs on every push via GitHub Actions against a real Postgres.

## Authentication

Register, log in, carry a token:

```bash
curl -X POST $BASE/auth/register -H 'Content-Type: application/json' \
  -d '{"displayName":"Hameed","email":"me@example.com","password":"password123"}'

TOKEN=$(curl -s -X POST $BASE/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"me@example.com","password":"password123"}' \
  | python3 -c 'import sys,json; print(json.load(sys.stdin)["token"])')

curl -X POST $BASE/items -H "Authorization: Bearer $TOKEN" ...
```

Passwords are stored as BCrypt hashes — algorithm, work factor and a random
per-user salt in one string, capped at 72 bytes because BCrypt silently
truncates beyond that. A failed login returns the same `401` and the same
message whether the email is unknown or the password is wrong, and an unknown
email is still compared against a dummy hash so the *response time* does not
leak the difference either.

The token is a JWT signed with HS256, carrying `iss`, `sub`, `iat` and `exp`,
valid for 24 hours. `sub` is the user's id rather than their email: a JWT is
signed, not encrypted, so every claim is readable by anyone holding it, and
an email can change. There is no revocation — a token is valid until it
expires. That is a deliberate trade for an app whose worst case is a
mis-claimed free sofa; a shorter expiry would need refresh tokens.

`/auth/**`, `GET /items`, `GET /items/{id}` and `/actuator/**` are open.
Everything else requires a token. Health has to stay open or the load
balancer's check fails and every target is marked unhealthy.

Browsing anonymously is safe because the list projection never selects
`contact` — the column is not in the query. On a single item, `contact` is
returned only to the poster or the person who claimed it; everyone else,
signed in or not, gets `null`.

### Why the identity header had to go

Until JWT landed, requests carried `Giveaway-User-Id` as a stand-in. Adding
token validation alone would not have fixed it: the filter would prove the
caller was a real user, and then the controller would still take *which* user
from a header the caller typed. Any registered account could have read every
poster's phone number by passing their id, or listed items under someone
else's name with its own number in `contact`.

The rule it comes down to: never let the caller supply the answer to a
question you are about to make a decision on. `scripts/smoke.sh` asserts it —
it sends Bob's token with Hameed's id in the old header and checks the item
is posted as Bob.

## Status

The claim flow, the filtered list endpoint and authentication are complete
and tested. Still to come: release-claim, `GET /me/items` and `/me/claims`,
and image upload via presigned S3 URLs — deliberately after authentication,
so the "is this your item?" check rests on a signed token rather than a
forgeable header.

Design decisions and their trade-offs are recorded in
[`docs/CHALLENGES.md`](docs/CHALLENGES.md) — including the duplicate-create
problem and why idempotency keys are the answer.

## Running it

From a cold machine, in this order. Postgres must be up before anything
else: both the app and the tests ask it for its version at startup, and
without it you get `Unable to determine Dialect`, which looks like a
config error but only means nothing answered on 5433.

```bash
# terminal 1
docker compose up -d            # Postgres on localhost:5433
docker ps                       # confirm it is actually running
cd api && ./mvnw spring-boot:run

# terminal 2 (the app holds the first one)
./scripts/smoke.sh              # end-to-end: register, login, privacy checks, four claim outcomes
cd api && ./mvnw test           # unit, browse and concurrency specs
```

The smoke test takes an optional base URL, so the same script runs against a
deployed instance: `./scripts/smoke.sh https://<service>.eu-west-2.on.aws`.

Stopping for the day: `docker compose down`. The data survives in the volume.

Two things that bite:

- **Port 8080 already in use** — the app is running twice.
  `lsof -i :8080`, then `kill <pid>`.
- **Shell variables are empty in a new terminal.** `$TOKEN` and `$ITEM` do
  not survive, so a hand-written curl gives `401`. Log in again.
  `scripts/smoke.sh` registers its own users on every run and is unaffected.
- **Behaviour not matching the code** usually means the JVM is still running
  the classes it started with. Restart before debugging the logic.

## Stack

Java 21 · Spring Boot 4.1 · Spring Data JPA · PostgreSQL 18 · Spring Security 7 · Spock 2.4 / Groovy 5 · GitHub Actions

## Data model

```mermaid
erDiagram
    USERS ||--o{ ITEMS : posts
    USERS ||--o{ ITEMS : claims

    USERS {
        uuid id PK
        string email UK
        string password_hash
        string display_name
        timestamp created_at
    }

    ITEMS {
        uuid id PK
        string title
        string description "nullable"
        enum category
        string area
        string contact
        enum status "AVAILABLE | CLAIMED"
        uuid posted_by FK
        uuid claimed_by FK "nullable"
        timestamp posted_at
        timestamp claimed_at "nullable"
    }
```

Read each relationship both ways:

- A user **posts** one or many items — an item **is posted by** exactly one user.
- A user **claims** one or many items — an item **is claimed by** at most one user.

That second sentence is where the nullable columns come from: an item must have a
poster, but may have no claimer. A null `claimed_by` *is* "available".

### Why only two tables

- `category` and `status` are enums, not tables. Fixed sets with nothing to say
  about themselves don't earn a row.
- `contact` is per-item, not per-user — you might give a phone number for one item
  and an email for another. It would only need its own table if an item could have
  several contacts.
- There is no `claims` table. A claim is `claimed_by` + `claimed_at` on the item.
  It would become a table the day we need claim *history* rather than the current
  claimer.

More detail in [`docs/`](docs/).