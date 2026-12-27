# EmbedLock

EmbedLock is a document Q&A API for teams that need answers grounded in
internal documents. Each answer includes source references, each question is
audited, and PostgreSQL row-level security filters document chunks before
vector search returns them.

## Stack

- Java 25, Spring Boot, Maven, Spring Security, JWT
- PostgreSQL with the pgvector extension
- Static browser client served by Nginx
- OpenAI-compatible embeddings and chat completions

## Run locally

You need Docker Engine with the Docker Compose plugin. The stack builds the API
with Java 25 and serves the browser client with Nginx; neither Java nor Maven
needs to be installed on the host.

1. Copy `.env.example` to `.env` and set `OPENAI_API_KEY` (or configure an
   OpenAI-compatible endpoint and models).
2. Run `docker compose up --build`.
3. Open <http://localhost:5173>. The API is also available at
   <http://localhost:8080>; its health endpoint reports API and database status
   and returns HTTP 503 when PostgreSQL is unavailable. The optional demo
   accounts are `admin@embedlock.local` and `reader@embedlock.local`; both use
   the password configured by `EMBEDLOCK_DEMO_PASSWORD` (default:
   `ChangeThisDemoPassword!`).

The demo accounts and database passwords are for local development only.
Disable demo seeding and replace all secrets before exposing an instance to a
network. The app accepts UTF-8 `.txt` and `.md` files up to 5 MiB.

To stop the services, run `docker compose down`. To also delete the local
database volume and its data, run `docker compose down --volumes`.

If the page opens but reports a connection issue, check `docker compose ps`
and `docker compose logs api db`. The API health endpoint returns HTTP 503
until PostgreSQL is ready. Asking questions also requires a working model
provider configuration; login, uploads, and document listing do not require an
API key.

## Security model

JWTs carry a user's organization and assigned roles. The API sets those values
as transaction-local PostgreSQL settings before accessing tenant data.
`document_chunks` has forced row-level security, and its policy requires both
the current organization and an overlap between the document's allowed roles
and the authenticated user's roles. The nearest-neighbor query runs against
that protected table; filtering is not deferred to application code.

The database owner credentials are used by Flyway only. The application uses a
separate, non-owner database role so its normal queries cannot bypass row-level
security. Query text is recorded in `query_audit` for accountability.

The configured model provider receives only the question and chunks that
passed database-level access control. Use a provider and data-handling policy
appropriate for your organization.

## Web app

The web app includes workspace sign-in, role-aware document upload and search,
grounded Q&A with source excerpts, batch uploads with per-file results, query
history export to CSV, admin-managed member accounts, password updates, instant
document access changes, document deletion for admins and editors, and
connection status.
It is served from the `web` container and proxies `/api` requests to the API, so
the browser does not need a separate CORS configuration. Uploads accept one or
more UTF-8 `.txt` and `.md` files up to 5 MiB each. Query history can be
downloaded as a CSV file. Admin access changes update the document and every
existing chunk in one transaction, without re-uploading or re-embedding; each
change is recorded in a separate permission audit log.

## API

- `POST /api/auth/login` — exchange email and password for a JWT.
- `PUT /api/auth/password` — update the signed-in user's password.
- `GET /api/users` — list workspace members (ADMIN only).
- `POST /api/users` — create a workspace member (ADMIN only).
- `PATCH /api/admin/documents/{id}/permissions` — update document and chunk
  `allowedRoles` immediately (ADMIN only); permission changes are audited.
- `GET /api/admin/documents/permission-audit` — list the latest 100 access
  changes (ADMIN only).
- `POST /api/documents` — upload a text/Markdown file and assign allowed roles
  (ADMIN or EDITOR).
- `GET /api/documents` — list documents visible under the current RLS context.
- `DELETE /api/documents/{id}` — delete a visible document and its chunks
  (ADMIN or EDITOR).
- `POST /api/ask` — retrieve authorized chunks, generate a cited answer, and
  audit the query.
- `GET /api/audit` — list the caller's recent queries (ADMIN can see the org).
- `GET /api/health` — application and database readiness.

### Try the API directly

Log in with the seeded admin account, copy the returned `token`, and use it to
upload a document and ask a question:

```sh
curl -sS http://localhost:8080/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"email":"admin@embedlock.local","password":"ChangeThisDemoPassword!"}'

TOKEN='paste-token-here'
curl -sS http://localhost:8080/api/documents \
  -H "Authorization: Bearer $TOKEN" \
  -F 'file=@notes.md' \
  -F 'allowedRoles=READER'

curl -sS http://localhost:8080/api/ask \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"question":"What does the document say?"}'
```

## Configuration

See `.env.example` for the database, JWT, demo-seed, and model-provider
settings. `OPENAI_BASE_URL` should be an OpenAI-compatible API root, without
the `/embeddings` or `/chat/completions` suffix.
