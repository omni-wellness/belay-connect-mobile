# Tablet workflow contract

## Owners

Hermes authors reusable data. The local host binds one practice, a stable request ID, an immutable workflow version and fresh typed inputs. The tablet owns admission, the approval, screen observations and the receipt. A person controls the tablet. The existing Hermes scheduler owns cadence and pause or resume. A workflow is independent of the schedule. Running a scheduled job requires the same review as running an interactive job.

Belay’s published app workflows can supply reviewed inputs. A staff app must still use its normal signed Ask action. A scheduled app read grants no right to message anyone. This local adapter does not register a new effect in the hosted recipe catalog or change server permissions. A hosted integration must bind the existing approved actor, scope, version, expiry, contact policy, control mode, once key, Stop and durable receipt to the authorized device. Do not expose ADB to a cloud agent.

## How to author

Use the [tablet-author skill](adapter/tablet-author/SKILL.md). The Python adapter validates the workflow and stores canonical UTF-8 JSON by SHA-256. An edit creates a different version. The version is neither a credential nor a grant. The host verifies the stored bytes before dispatch. Use a separate private directory for each practice and owner, and a unique request ID per intended effect across the entire practice.

Selector names and option labels belong to the workflow. Input values never become selectors. Step names describe device operations. A control must be visible, enabled, outside a password field, owned by the reviewed app and unique within the scanned window. Ambiguous or changed controls stop the run. The mobile flavor enables only the app families in [device policy](src/mobile/kotlin/dev/freedive/Routes.kt) and [Accessibility configuration](src/mobile/res/xml/mobile_access.xml). This boundary also applies to a saved workflow. An app outside that policy needs review before expanding access.

- For a test inspection, save a plan with `inputs: {}` and a final `{"op":"inspect"}`. Assign that version. Run it, then request `controls` with the same assignment. The transient inventory is limited to 120 distinct resource IDs and kinds. Web views and controls without useful IDs can be unreadable.
- Use `expect` for each verified destination, account and value that must remain present. It binds subsequent steps to that window and rechecks the evidence. A task can fill an empty, visible editor and read it back. A `keys` map can press individual buttons and verify each prefix. A fresh scan precedes each action. An app update or changed account can invalidate a workflow. Recheck it on synthetic data before enabling a new version.
- A `commit` must be last, following visible checks. It takes another look after a pause. An accepted click gives `submitted`. Presses cannot demonstrate external delivery or a conversation. Use an independent readback. The staff disposition is a separate observation. The authoring contract cannot infer the effect of arbitrary app controls. Treat **every** workflow that presses a control as potentially effectful, including navigation, and inspect its full definition before authorizing it. Keep drafts separate from approved versions.
- `match` considers only the currently visible ordered controls. Its anchor must be unique, the latest visible outgoing item, followed by exactly one matching inbound item. Earlier replies, ambiguous histories and extra text do not select a choice. The device returns an option index, decoded against the pinned choices. A new authorized observation needs its own ID. Never infer that a reply is absent from offscreen history. Validate sender, thread, chronology, eligibility, opt-outs and appointment uniqueness separately before acting. Do not turn an observed reply into an appointment mutation by itself.

## State and recovery

| State | Writer and guard | Effect and recovery |
|---|---|---|
| Unlinked or pairing | The USB host supplies a new private key and practice. Staff accept on the unlocked device. | One paired practice. Refuse a second pairing until disconnected. |
| Refused before entry | The provider checks the shell UID. The desk checks practice, key, request, foreground focus, busy state, service and exact target. | A refusal grants nothing. A missing receipt does not prove a prior effect absent. |
| Review | The desk saves the version and keyed input digest, together with an expired tombstone. | The actual offer is memory-only for 45 seconds. Stop, expiry, loss of focus or restart consumes it. A Stop arriving before a submission reserves the ID as stopped. |
| Working | Staff tap the current offer once. Freedive rechecks the launch target. The desk commits an unknown tombstone before opening the app. | The Android runner performs at most one step per scan within 30 seconds. Stop, lock, unexpected app or return interrupts preparation. Earlier input may remain. |
| Observed | The runner checks the foreground, values or reply, or reports an obstacle. | The status is durable. Control IDs remain in memory only until replaced, disconnected or restarted. |
| Submitted or uncertain | The final click is attempted once. Failure or a crash around that attempt can leave an unknown outcome. | Do not automatically resend. Check the destination independently. Stop cannot undo a prior action. A submitted task waits for a staff disposition on return. |
| Repeated request | Same ID and version with matching keyed input digest. | Return the current receipt. A mismatch conflicts. An interrupted host reads status using the original assignment. Disconnect removes the pairing, not prior effect tombstones. |

Read the [TLA+ model](formal/Tablet.tla) with [its bounds](formal/Tablet.cfg). Two IDs compete for one foreground owner. A finite abstraction collapses selectors and prefix steps into navigation, input and verification. Wrong credentials, unavailable targets and read-only duplicate attempts stutter. The model checks exclusive ownership, approval before action, Stop, at most one final submission per ID and eventual resolution under weak fairness of progress or timeout. It does not model Android rendering, key storage, the operating system, transport security, vendor delivery, external staff actions or schedule timing. The device also serializes staff follow-up, which the model permits to overlap a later task.

## Data boundaries

The USB computer is highly trusted. ADB can independently operate the tablet. Use a dedicated test device, a private computer and a locked-down profile. The model should have no terminal access to that computer. App installation alone does not establish trust in an operator, clinic, recipient or patient.

The adapter sends payloads over stdin. Only single-use random correlation tokens enter the provider URI. The tablet stores the local pairing key in application-private preferences, plus digests and closed outcomes. It does not write task text, screenshots or raw screen output to its ledger. The host assignment file, Android apps, keyboard and device may retain sensitive input. This build has no clinical security certification, MDM enrollment, central audit, signed server grants or retention policy. Uninstalling or clearing app data loses the replay ledger. Reconcile outstanding tasks before changing devices or wiping data.
