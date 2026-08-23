# Issue #1 connection flow design

## Summary

Extend `satzwerk-parser` with a backend-owned connection flow that lets an external importer choose a Satzwerk base URL, connect with either a personal access token or a hosted partner-grant flow, and receive a short-lived connection session token for later requests.

The existing parser endpoint stays in place. It gains a connection-session requirement so later import-related requests can reuse connection state without asking the user for credentials again.

## Current context

This repository is a Kotlin/Spring Boot API with one public parser endpoint:

- `POST /api/workout/parse`

It has no frontend, no persistence layer, and no user authentication system. The design must fit that shape.

## Goals

- Let a client submit or confirm the target Satzwerk base URL before import work starts.
- Support two credential models:
  - personal access token for self-managed usage
  - hosted partner-grant flow for hosted usage
- Return reusable connection state from the backend so later requests do not need raw credentials again.
- Require the returned connection session on parse-related requests now, even before the full downstream import flow exists.

## Non-goals

- Building a frontend or browser UI in this repository
- Persisting connection state in a database
- Completing the final Satzwerk import request in this slice
- Introducing long-lived user accounts or login

## Recommended approach

Use a session-backed connection API.

The backend validates the chosen base URL, accepts one of the supported credential flows, and mints a short-lived signed connection session token. Later requests pass that token instead of resending the credential. This keeps the implementation small, avoids a new persistence dependency, and fits the acceptance criteria.

## Components

### ConnectionController

Add a new controller responsible for:

- confirming or validating a base URL
- creating a PAT-backed connection session
- starting the hosted partner-grant flow
- handling the hosted callback

### ConnectionService

Add a service responsible for:

- validating and normalizing the Satzwerk base URL
- validating credential-mode-specific inputs
- minting and verifying short-lived connection sessions
- translating connection failures into explicit application errors

### ConnectionSessionCodec

Add a focused helper for encoding and decoding a signed session payload. The payload should carry:

- normalized base URL
- credential mode (`pat` or `partner-grant`)
- sealed credential material needed for later backend-to-Satzwerk calls
- session creation time
- session expiry time
- minimal connection metadata needed by later requests

No raw PAT should be returned to the client after session creation. The backend may keep credential material only inside the signed session token, only in the minimum form needed for later requests, and only for the short session lifetime.

### WorkoutController update

Extend the existing parse endpoint so it requires a connection session token on parse-related requests. For this slice, the token is verified before parsing proceeds. A valid token proves that connection setup already happened.

## API shape

The exact route names may follow repository conventions, but the design assumes four backend actions:

1. `POST /api/connection/base-url/confirm`
   - input: candidate base URL
   - output: normalized base URL or validation error
2. `POST /api/connection/pat`
   - input: normalized base URL and PAT
   - output: short-lived connection session token and connection metadata
3. `POST /api/connection/partner-grant/start`
   - input: normalized base URL and optional client return location
   - output: redirect target or grant-start payload
4. `GET /api/connection/partner-grant/callback`
   - input: provider callback parameters
   - output: short-lived connection session token and connection metadata

The parse endpoint should then require the connection session token in a request header. A dedicated header keeps the boundary explicit and avoids mixing session state into the uploaded file payload.

## Request flow

### PAT flow

1. Client confirms a base URL.
2. Client submits the base URL and PAT.
3. Backend validates the request and mints a short-lived connection session token.
4. Client sends that token on later parse-related requests.

### Hosted partner-grant flow

1. Client confirms a base URL.
2. Client asks the backend to start the hosted flow.
3. Backend returns the grant-start information.
4. Hosted grant returns to this backend callback.
5. Backend validates the callback and mints a short-lived connection session token.
6. Client uses that token on later parse-related requests.

## Error handling

Use explicit client-facing failures. Do not silently fall back.

- Invalid or disallowed base URL: `400 Bad Request`
- Missing credential input for the chosen mode: `400 Bad Request`
- Missing, malformed, or expired connection session: `400 Bad Request`
- Partner-grant callback failure: `400 Bad Request` with a clear reason
- Unsupported credential mode: `400 Bad Request`

Error responses should use the repository's current convention: plain-text error messages with `400 Bad Request`.

## Security constraints

- Keep connection sessions short-lived.
- Do not store long-lived connection state on the server for this slice.
- Do not echo raw PAT values back to the client.
- Sign session payloads so clients cannot alter credential mode or base URL.
- Validate callback inputs before minting a session.

## Testing

Add controller and service tests for:

- valid base-URL confirmation
- invalid base-URL rejection
- PAT session creation success
- PAT request validation failures
- partner-grant start success
- partner-grant callback success and failure
- connection-session verification success
- expired or malformed connection-session rejection
- parse endpoint rejection when the connection session is missing or invalid
- parse endpoint success when the connection session is valid and the workbook is valid

## Implementation notes

- Keep parsing logic in `WorkoutParserService`.
- Keep HTTP concerns in controllers.
- Put connection-session logic in a separate service/helper instead of growing `WorkoutController`.
- Prefer request and response DTOs over loosely structured maps.

## Open decisions resolved in this design

- The backend owns the connection flow.
- The backend returns a short-lived connection session token.
- The hosted partner-grant path starts and completes in this repository.
- Parse-related requests require the connection session token now, even before final import submission exists.
