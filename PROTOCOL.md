# Tablet workflow contract

## Owners

Hermes can propose a data-only workflow. Signed-in staff can link their own account tablet. A practice manager can also link the practice default and approve unattended routines in their own signed session. The existing Automations worker owns recurrence. The Android device owns its foreground, control checks and local receipt. The USB adapter is a separate option for interactive tasks and local testing. It requires per-request review and is unavailable while a hosted link exists.

## QR pairing

The unlinked tablet generates a random 32-byte proof and a five-minute expiry. It displays only `belay-tablet:1:<Unix expiry>:<SHA-256 of qr:expiry:proof>` with lowercase hexadecimal proof and digest. The code contains no endpoint, account, device credential or instructions. The release uses the production API for QR. Debug uses DEV, with loopback reserved for the dedicated test variant.

| State | Writer, guard and effect |
|---|---|
| Showing | The foreground app presents the challenge and checks for a matching request. Cancel, leaving the screen before confirmation or expiry drops the proof. |
| Pending | A signed Capture or Belay user requests an account link, or a manager requests a practice link. The service reserves the unlinked slot for at most five minutes. An identical retry returns the same reservation. Replacement changes its identity. |
| Reviewing | Only a matching proof reveals the practice, owner, scope and reservation to the tablet. The person checks the displayed details and matching suffix. A scan alone grants no access. |
| Confirming | The app stores consent for that exact reservation before submitting the proof. The service rechecks eligibility, identity and expiry before first redemption. A changed or expired request cannot link. |
| Linked | The app saves the returned credential and clears the proof. A lost reply can be recovered for the same proof and reservation on reopen. A disconnected device cannot recover its old link. Routine pickup stays disabled until enabled separately. |

[TabletQr](formal/TabletQr.tla) checks one challenge, two reservations, both scopes, one expiry, cancellation and eventual readback under fair expiry and readback. Networking, scanner accuracy, credential storage and authorization decisions require separate integration checks.

## Hosted routines

A person requests a one-use code for their selected connection in Automations. Redemption replaces the short-lived code with a random device credential. The server keeps credential hashes. The app stores its credential in app-private preferences. Backups are disabled. The release app permits only the Belay production and development API origins and refuses redirects. A debug-only build can reach a disposable loopback API through USB. Pairing permits pickup only after a person enables routines on the tablet.

The account connection belongs to one person in one practice. The shared connection belongs to the practice. Managers can approve their own routines on it. The shared tablet receives one job at a time across managers. Each owner sees only their own routines. A new routine offers the shared tablet first when both are available. The manager can select their personal tablet instead before approval.

An approval pins the owner, organization, device, connection type, routine, timing, fixed inputs, typed variable fields and canonical workflow together. The owner reviews the current revision. Ordinary update calls cannot replace an approved tablet program. Pausing preserves the approval and cancels waiting items. Revocation, deletion and disconnection stop future dispatch and cancel outstanding work. Disconnecting a shared tablet affects every manager’s routines on it. A job never switches to a different tablet automatically. Reconnection creates a new device identity and requires fresh approval.

| Stage | Owner and transition |
|---|---|
| Proposed | A signed, attended Ask or automation proposal saves a paused routine. A stale review or different owner cannot approve it. |
| Approved | The manager accepts the displayed version once. The worker checks current entitlement and the grant when due. Missed days do not produce a backlog of sends. |
| Awaiting | The signed owner supplies one complete set of variable values for an approved routine. Its event ID identifies that item across repeats. Reusing the ID with different data fails. Items are taken in arrival order, with up to 100 outstanding per routine. |
| Ready | One durable scheduled occurrence. An offline tablet misses the work after the pickup window. |
| Issued | The device polls over HTTPS. The service commits one ticket and clears the pending values from the run before returning data. Fixed inputs stay on the approved workflow. A repeat poll cannot take the same work. |
| Acting | The device records the id before launch and rechecks the grant online before launch and each effectful step. A keypad sequence is one step. Stop, changed controls and loss of access interrupt work. A press already authorized can race a later revocation. |
| Closed | The device reports a short result. Duplicate receipts are quiet. A lost receipt can be reported again without repeating the action. An expired issued task pauses the schedule for reconciliation. An unissued task can expire without an effect. |

The hosted service receives no screen images or thread contents from this channel. Workflow authors must still protect the supplied inputs and the viewer that displays them. A code or credential cannot be used as an Ask token. Losing the link on the device while offline requires unlinking it in Automations too.

## How to author

Use the [tablet-author skill](adapter/tablet-author/SKILL.md). The Python adapter validates the workflow and stores canonical UTF-8 JSON by SHA-256. An edit creates a different version. The version is neither a credential nor a grant. The host verifies the stored bytes before dispatch. Use a separate private directory for each practice and owner, and a unique request ID per intended effect across the entire practice.

Selector names and option labels belong to the workflow. Input values never become selectors. Step names describe device operations. A control must be visible, enabled, outside a password field, owned by the reviewed app and unique within the scanned window. Ambiguous or changed controls stop the run. The mobile flavor enables only the app families in [device policy](src/mobile/kotlin/dev/freedive/Routes.kt) and [Accessibility configuration](src/mobile/res/xml/mobile_access.xml). This boundary also applies to a saved workflow. An app outside that policy needs review before expanding access.

- For a test inspection, save a plan with `inputs: {}` and a final `{"op":"inspect"}`. Assign that version. Run it, then request `controls` with the same assignment. The transient inventory is limited to 120 distinct resource IDs and kinds. Web views and controls without useful IDs can be unreadable.
- Use `expect` for each verified destination, account and value that must remain present. It binds subsequent steps to that window and rechecks the evidence. A task can fill an empty, visible editor and read it back. A `keys` map can press individual buttons and verify each prefix. A fresh scan precedes each action. An app update or changed account can invalidate a workflow. Recheck it on synthetic data before enabling a new version.
- A `commit` must be last, following visible checks. It takes another look after a pause. An accepted click gives `submitted` and pauses unattended replay until checked. To observe the result, an author may add `input` and `readback` to `commit`. The independent control must show one new matching value with the destination checks still intact. An existing copy blocks the press. A positive observation gives `submission_seen` and permits the next occurrence. Neither outcome proves delivery. Presses cannot demonstrate external delivery or a conversation. Use an independent readback. The staff disposition is a separate observation. The authoring contract cannot infer the effect of arbitrary app controls. Treat **every** workflow that presses a control as potentially effectful, including navigation, and inspect its full definition before authorizing it. Keep drafts separate from approved versions.
- `match` considers only the currently visible ordered controls. Its anchor must be unique, the latest visible outgoing item, followed by exactly one matching inbound item. Earlier replies, ambiguous histories and extra text do not select a choice. The device returns an option index, decoded against the pinned choices. A new authorized observation needs its own ID. Never infer that a reply is absent from offscreen history. Validate sender, thread, chronology, eligibility, opt-outs and appointment uniqueness separately before acting. Do not turn an observed reply into an appointment mutation by itself.

## USB state and recovery

| State | Writer and guard | Effect and recovery |
|---|---|---|
| Unlinked or pairing | The USB host supplies a new private key and practice. Staff accept on the unlocked device. | One paired practice. Refuse a second pairing until disconnected. |
| Refused before entry | The provider checks the shell UID. The desk checks practice, key, request, foreground focus, busy state, service and exact target. | A refusal grants nothing. A missing receipt does not prove a prior effect absent. |
| Review | The desk saves the version and keyed input digest, together with an expired tombstone. | The actual offer is memory-only for 45 seconds. Stop, expiry, loss of focus or restart consumes it. A Stop arriving before a submission reserves the ID as stopped. |
| Working | Staff tap the current offer once. Freedive rechecks the launch target. The desk commits an unknown tombstone before opening the app. | The Android runner performs at most one step per scan within 30 seconds. Stop, lock, unexpected app or return interrupts preparation. Earlier input may remain. |
| Observed | The runner checks the foreground, values or reply, or reports an obstacle. | The status is durable. Control IDs remain in memory only until replaced, disconnected or restarted. |
| Submitted or uncertain | The final click is attempted once. Failure or a crash around that attempt can leave an unknown outcome. | Do not automatically resend. Check the destination independently. Stop cannot undo a prior action. A submitted task waits for a staff disposition on return. |
| Repeated request | Same ID and version with matching keyed input digest. | Return the current receipt. A mismatch conflicts. An interrupted host reads status using the original assignment. Disconnect removes the pairing, not prior effect tombstones. |

Read the [TLA+ model](formal/Tablet.tla) with [its bounds](formal/Tablet.cfg). Two IDs compete for one foreground owner. A finite abstraction collapses selectors and prefix steps into navigation, input and verification. Wrong credentials, unavailable targets and read-only duplicate attempts stutter. The model checks exclusive ownership, approval before action, Stop, at most one final submission per ID and eventual resolution under weak fairness of progress or timeout. It does not model Android rendering, key storage, the operating system, transport security, vendor delivery, external staff actions or schedule timing. The hosted model represents the last grant check and press as a single step. The actual network and app introduce a small interval between them. The device also serializes staff follow-up, which the model permits to overlap a later task.

## Data boundaries

The USB computer is highly trusted. ADB can independently operate the tablet. Use a dedicated test device, a private computer and a locked-down profile. The model should have no terminal access to that computer. App installation alone does not establish trust in an operator, clinic, recipient or patient.

The adapter sends payloads over stdin. Only single-use random correlation tokens enter the provider URI. The tablet stores the local pairing key in application-private preferences, plus digests and closed outcomes. It does not write task text, screenshots or raw screen output to its ledger. The host assignment file, Android apps, keyboard and device may retain sensitive input. This build has no clinical security certification, MDM enrollment, central audit, signed server grants or retention policy. Uninstalling or clearing app data loses the replay ledger. Reconcile outstanding tasks before changing devices or wiping data.
