# Belay Connect Mobile

Teach Belay a task once, then run its saved steps on a clinic-owned Android tablet. The model can write the workflow. The tablet opens the app, uses its visible controls and checks the result. A routine can repeat those steps with fresh inputs without invoking a model.

**Version 0.3.0 · experimental, synthetic data only.** Hosted routines use a paired clinic tablet and an approval in Belay Automations. USB sessions still preview each individual request. A matching Belay API, worker and workspace must be available for hosted use. [Test evidence](VERIFICATION.md) · [Protocol](PROTOCOL.md) · [Authoring](adapter/tablet-author/SKILL.md)

## Reopen the app

On a Samsung tablet, swipe up from Home to open Apps. Press and hold **Belay Connect Mobile**, then tap **Add to Home**. The icon stays on Home even after you swipe the app away.

If you switched apps, you can also tap **Belay Connect Mobile** in **Recent apps**. The preview hides the screen contents. If you were entering a pairing code, enter it again when you return.

## Link your tablet

Open **Belay Connect Mobile** and tap **Show QR code**. Keep the code on screen. It expires in five minutes.

- **Omni Capture** — Sign in to the correct practice, open Capture and tap **Scan tablet**. Take a photo of the code. Choose **Link to my account** or, for a shared clinic tablet, **Use as practice default → Link as practice default**.
- **An open Belay session** — Go to **Tools → Automations → Clinic tablet** and choose **My account** or **Practice default**. Select **Scan tablet** or **Choose photo**, then **Request tablet link**.

Check the practice, account, connection type and eight characters on the tablet against Omni. If they match, tap **Link tablet** and wait for Omni to confirm. Only a practice manager can set a shared default. Pairing leaves routines off.

If you switch away before confirming or the code expires, show a fresh code and scan again. For manual setup, enable control as described below, choose **Get pairing code** in Automations, enter it in the app and tap **Link clinic**. Keep codes out of chat.

## Approve a routine once

1. On the dedicated tablet, read the disclosure and enable Belay Connect Mobile in **Settings → Accessibility → Installed apps**.
2. Tap **Start routines** once. Keep the device secured, charged and unlocked with the app in front. This mode keeps the screen awake. It does not unlock the device, take over a different foreground app or run after force-stop.
3. Ask Belay to prepare a routine using a known set of controls. For example, “Every weekday at 8 AM Eastern, open Samsung Calculator on our clinic tablet and check that the formula box is visible.” The model can save a parameterized draft using `office tablet propose`. Saving leaves it paused.
4. In **Automations**, choose **Review tablet routine**. Verify the tablet, app, timing, exact steps, account and which fields can change on each run. Choose **Approve routine and start schedule**. The existing worker starts each due occurrence without calling a model or requiring a new tap.
5. Use **Pause** to suspend one schedule or **Revoke approval** to withdraw permission. **Pause routines** on the device suspends local pickup. **Stop Belay** interrupts current work. Inspect the destination before resuming an uncertain task. Disconnect in Automations when retiring a device.

Each account can have one private tablet. The practice can also have one shared tablet. When both are linked, a new routine offers the practice default first. A manager can choose the account tablet instead before approving. Each approval stays with that exact tablet. Disconnecting it pauses its routines and clears their approvals, including those another manager approved on a shared tablet. A replacement needs fresh approval. The other tablet keeps its own routines.

Unattended jobs can run with the staff workspace closed. The tablet needs a network connection and **Start routines** enabled. A routine can accept a new patient, number and message each time. The review lists these fields. Keep the clinic line fixed and include a step to verify it in the app. Changing the workflow, fixed values, timing or tablet requires a new approval.

For example, ask Belay to prepare a draft whenever a reminder arrives. Mark patient, phone and message as changing fields. Keep the sending account fixed. Each incoming reminder supplies its own values and a stable event ID. A retry with the same ID cannot create another run. Belay can process each item as it arrives or take one at each scheduled time. An empty queue skips the scheduled run. Pausing in Automations clears outstanding items. Inspect any uncertain result before resuming. Try the [synthetic search example](adapter/tablet-author/SKILL.md#synthetic-search-example) first.

## One version, many requests

The [Phone workflow](workflows/prepare-call.json) uses a number supplied for that run. It opens Samsung Phone, checks that the keypad is empty, presses the keys and verifies the displayed number. It leaves Call untouched. The [Messages example](workflows/prepare-text.json) stops if sign-in is required. The mobile build uses Android Accessibility for computer use. It uses the network to reach Belay. It requests no direct SMS, telephone, microphone or screenshot access. Neither app needs an API integration.

The [reply example](workflows/read-reply.json) keeps the choices in the workflow. For example, a clinic might ask for **1 to confirm** or **2 to cancel**. The workflow checks the clinic line and conversation, finds the exact outgoing reminder and classifies a single visible reply after it. It can return a confirmation request, cancellation request, opt-out request, no visible response or a need for review. It cannot change an appointment. A downstream owner must verify the correct appointment and authorization before any action.

**The Spruce example is unverified.** Its sample selectors are placeholders. Use a dedicated test account and replace them with observed IDs. Never assume that a button exists, a thread is complete, a message arrived or a reply uniquely identifies a visit. Names, numbers, message text and credentials do not belong in saved workflows.

## Develop locally over USB

Use Android 13 or later, a trusted USB computer with Android platform tools, JDK 17, SDK Platform 36, Build Tools 36.0.0 and Python 3.10+. Use one test tablet and one isolated host profile. USB debugging grants the host broad device access.

1. Use a device disconnected from hosted routines. Run `./gradlew installMobileDebug` for a new development installation. An existing APK signed by a different key requires its own update key. Do not uninstall to get around a signing mismatch.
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
- In Belay, load an owner-scoped `WorkflowSkill` snapshot through [from_skill](adapter/workflows.py) with its expected key, revision and digest. Use [MobileTools](adapter/mobile.py) as a local execution owner. The USB tools cannot redeem or reuse a hosted approval. The Android release uses the hosted channel directly over HTTPS.

[Security](.github/SECURITY.md) · [Physical test](qa/usb.py) · [Formal model](formal/Tablet.tla)

## License and origin

This is Omni Wellness’s independent fork of [Freedive](https://github.com/LarryWg/freedive/tree/231a5fb9155ac2b49ae3afd0502310d77be811e8). It reuses Freedive’s app directory, exact target resolution and one-use launch preview. Its original builds and [upstream guide](FREEDIVE.md) remain in the repository.

Omni Wellness changes use [PolyForm Noncommercial 1.0.0](LICENSE.md), the same terms as Belay Connect. The source is public. Commercial use of these changes needs a separate license. Original Freedive code retains [Larry Wang’s MIT license](LICENSE.freedive). See [NOTICE](NOTICE).
