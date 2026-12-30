# Private pilot: session continuity before connecting a real owner

Candidate on top of 0.16 adaptive16-fix1, not a deployed backend or distributed APK.

- The existing 24-hour opaque bearer lifetime and server revocation remain unchanged. A new authenticated session-status endpoint returns only a randomly generated stable account alias and seconds remaining. It requires a live token, assigned route, and (for the private PC pilot) the exact authenticated owner at the private proxy. No provider call or user identifier is included.
- The configured Android build verifies the saved credential at foreground entry and after a failed conversation. Expired/revoked, private access denied, and unreachable service are different states. When the configured service cannot verify identity, the previous account transcript is locked; device-only tasks and reminders remain separate. The app does not reuse it as AI context until the same verified account signs in again.
- History is encrypted and scoped to service origin + opaque verified account alias, not a bearer that changes each login. Different aliases do not open the previous record. A legacy record can be migrated only after verifying its existing live token; no attempt is made to associate an expired legacy credential with an arbitrary account. Explicit sign-out removes the account's local transcript; renewing/reconnecting does not. An already open verified screen may remain visible until expiry, foreground recheck or a failed request; this is not remote device-wipe functionality.
- Operator installs this candidate's backend and configured APK together. Do not add a public host, extend token lifetime, publish an APK containing an owner hostname, or claim PC access. The owner still authorizes real provider login separately.

Tests:
- Python HTTP fake clock: same alias after expiry and fresh token, distinct account separation, revoked/expired bearers rejected, identity status does not consult a model; private owner middleware rejects missing/forged proxy identity.
- JVM: strict metadata parser and namespace separation, status classification.
- CI Android instrumentation (synthetic authenticated response, no real provider/PC): visible lock on offline and timed expiry, fresh token same account restores actual encrypted UI history, different account cannot see it, local task/alarm retained. This is independent of the HTTP test and does not prove a physical-device login or real Tailscale handshake.
