# Belay Connect Mobile

Teach Belay a task once, then run its saved steps on a clinic-owned Android tablet. The model can write the workflow. The tablet opens the app, uses its visible controls and checks the result. A routine can repeat those steps with fresh inputs without invoking a model.

**Experimental USB preview for synthetic data.** A person reviews each new assignment on the tablet. This build does not connect to hosted Ask Belay. It includes a local Hermes plugin, a Belay workflow skill importer and a script-only routine. [What was tested](VERIFICATION.md) · [How it works](PROTOCOL.md) · [Authoring guide](adapter/tablet-author/SKILL.md)

## One version, many requests

The [Phone workflow](workflows/prepare-call.json) uses a number supplied for that run. It opens Samsung Phone, checks that the keypad is empty, presses the keys and verifies the displayed number. It leaves Call untouched. The [Messages example](workflows/prepare-text.json) stops if sign-in is required. The mobile build uses Android Accessibility for computer use. It requests no direct SMS, telephone, microphone, screenshot or internet access. Neither app needs an API integration.

The [reply example](workflows/read-reply.json) keeps the choices in the workflow. For example, a clinic might ask for **1 to confirm** or **2 to cancel**. The workflow checks the clinic line and conversation, finds the exact outgoing reminder and classifies a single visible reply after it. It can return a confirmation request, cancellation request, opt-out request, no visible response or a need for review. It cannot change an appointment. A downstream owner must verify the correct appointment and authorization before any action.

**Spruce is an example, not a verified integration.** Its sample selectors are placeholders. Use a dedicated test account and replace them with observed IDs. Never assume that a button exists, a thread is complete, a message arrived or a reply uniquely identifies a visit. Names, numbers, message text and credentials do not belong in saved workflows.

## Try it on a dedicated tablet

Use Android 13 or later, a trusted USB computer with Android platform tools, JDK 17, SDK Platform 36, Build Tools 36.0.0 and Python 3.10+. Use one test tablet and one isolated host profile. USB debugging grants the host broad device access.

1. Run `./gradlew installMobileDebug` for a new development installation. An existing APK signed by a different key requires its own update key. Do not uninstall to get around a signing mismatch.
2. Open **Belay Connect Mobile**. Read the Android Accessibility disclosure. If you agree, enable the service under **Installed apps**. Return to the app. Keep it visible and unlocked for review.
3. Authorize the USB computer on the tablet. From this checkout run the following. Tap **Connect** for the correct practice, then check the link.

```sh
python3 -m adapter.mobile pair --practice tablet-demo
python3 -m adapter.mobile check
```

Save a workflow and try an app launch. Use a fresh request ID for each independently authorized task. Keep the exact same ID and inputs for a repeat observation of that task.

```sh
version=$(python3 -m adapter.mobile save < workflows/calculator.json)
request=$(python3 -c 'import uuid; print(uuid.uuid4().hex)')
assignment=$(printf '{"practice":"tablet-demo","request_id":"%s","version":"%s","values":{}}' "$request" "$version")
printf '%s' "$assignment" | python3 -m adapter.mobile run
```

Tap **Run once**. The tablet should show Calculator. Use the same assignment with `status` for a receipt or `stop` to cancel. Review any partial input before continuing. For a separate dispatch and readback use `submit`, then `status`. To revoke the connection, return to the app, finish any outcome review and tap **Disconnect**. Disable the Accessibility service and revoke USB trust when finished.

## Teach Hermes and run routines

From the checkout, with `HERMES_HOME` pointing to a new, dedicated local profile, copy the plugin and routine into that profile. These commands assume the profile has no existing mobile installation.

```sh
mkdir -p "$HERMES_HOME/plugins" "$HERMES_HOME/scripts" "$HERMES_HOME/mobile"
cp -R adapter "$HERMES_HOME/plugins/belay-mobile"
cp -R adapter "$HERMES_HOME/scripts/adapter"
cp routines/tablet.py "$HERMES_HOME/scripts/tablet.py"
hermes plugins enable belay-mobile
python3 -m adapter.mobile --link "$HERMES_HOME/mobile/link.json" pair --practice tablet-demo
```

Use one link location per device. If you already paired via the CLI, move its private link and workflows to the profile together instead of pairing twice. Keep the profile private. The default CLI link is `~/.config/belay-connect-mobile/link.json`.

- Load `belay-mobile:tablet-author` with `skill_view`. The `tablet_save` tool checks the definition and returns its content hash. To discover controls, supply an approved inspection ending in `{"op":"inspect"}`, run it once, then call `tablet_controls`. This returns app-defined IDs and kinds only.
- For an interactive run the trusted local host supplies `mobile/assigned.json` in the profile. It contains the four fields in the example above and must be owner-only (0600). `delegate_tablet` takes no model arguments. Use an isolated profile for each owner and do not allow a model terminal access to that profile or ADB.
- For an approved routine the trusted host supplies `mobile/tablet.json` using the same format. Replace the file atomically when a new assignment is ready. No assignment means no work. Register the existing script with Hermes cron using `no_agent=True`, for example `hermes cron create "every 15m" --no-agent --script tablet.py --deliver local --name tablet`. Use the ordinary pause, resume and removal controls. A repeated ID cannot start a second action. An unchanged result is quiet. Check the receipt after a lost reply.
- In Belay, load an owner-scoped `WorkflowSkill` snapshot through [from_skill](adapter/workflows.py) with its expected key, revision and digest. Use [MobileTools](adapter/mobile.py) as a local execution owner. Hosted practice scheduling and delivery require a reviewed transport and an approved production binding. This repository does not grant a model access to a clinic device over the internet.

[Security](.github/SECURITY.md) · [Physical test](qa/usb.py) · [Formal model](formal/Tablet.tla)

## License and origin

This is Omni Wellness’s independent fork of [Freedive](https://github.com/LarryWg/freedive/tree/231a5fb9155ac2b49ae3afd0502310d77be811e8). It reuses Freedive’s app directory, exact target resolution and one-use launch preview. Its original builds and [upstream guide](FREEDIVE.md) remain in the repository.

Omni Wellness changes use [PolyForm Noncommercial 1.0.0](LICENSE.md), the same terms as Belay Connect. The source is public. Commercial use of these changes needs a separate license. Original Freedive code retains [Larry Wang’s MIT license](LICENSE.freedive). See [NOTICE](NOTICE).
