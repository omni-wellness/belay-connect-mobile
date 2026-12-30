# Verification record

## 0.3.0 QR pairing · December 30, 2026 UTC

The signed [0.3.0 build](https://github.com/omni-wellness/belay-connect-mobile/tree/083fc3e9b8e356f65eecfb5697688d83236bc370) updated the existing Home shortcut on a Samsung SM-X520 running Android 16. The original signing identity and tablet control permission were preserved. A dedicated synthetic Provider signed in through the public dashboard and opened a fresh Belay session in each browser.

| Production browser | Belay session, My account | Omni Capture, Practice default |
|---|---|---|
| Google Chrome | Matched, linked and disconnected | Matched, linked and disconnected |
| Mozilla Firefox | Matched, linked and disconnected | Matched, linked and disconnected |

Each pass used a new QR image rendered by the tablet, transferred by USB to the photo picker. The confirmation characters matched before approval. The tablet and a separate signed readback agreed on the connection. After disconnection, the test workspace closed and an independent readback found zero linked test tablets. Routines stayed off. No text or call was initiated.

In DEV the session scanner also decoded the tablet image from a controlled video stream. Physical camera optics remain untested. The tablet test used a temporary observer signed for the test device. After removing it, Android showed the control service as enabled but disconnected. Reinstalling the same signed APK restored the connection. A normal launch from Home and the USB readiness check both passed.

## 0.3 QR pairing · local integration · December 29, 2026 UTC

On a dedicated Samsung SM-X520, the debug app displayed a QR code. An Android test read the rendered code image into a signed local Belay session through the photo picker. The tablet confirmed the matching synthetic account. The signed session read back the same link and disconnected. This tests image decoding, not a physical camera. The temporary test build and USB forwarding were removed.

A separate signed API scenario exercised Capture, both scopes, role refusal, wrong practice, malformed and expired codes, replacement, replay after a lost reply and disconnection. Typed pairing passed alongside QR on the local release build. Neither test started a call or sent a text.

To reproduce the tablet portion with a disposable local Belay environment, use `./gradlew -PtabletQrTest=true assembleMobileDebug assembleMobileDebugAndroidTest`. Install the two test APKs on a dedicated device and use the QR integration scenario's temporary loopback connection. Remove both packages and the forwarding rule afterward. The standard release has no loopback mode.

## 0.2.1 reopening the app · December 29, 2026 UTC

On a Samsung SM-X520 running Android 16, the signed update installed over 0.2.0 with the same signing certificate and permissions. The Home icon, accessibility access and existing synthetic USB setup survived the update.

After switching to Home, tapping the Belay card in Recent apps returned to **Ready for a request**. Swiping away the card removed the Android task. Tapping the Home icon then created a new task and returned to the same ready screen. The secure window flag remained active. An incomplete synthetic pairing code cleared when returning from Recent apps. No pairing request, hosted routine, message or call was submitted.

## 0.2 hosted production · December 29, 2026 UTC

A synthetic Provider signed in through the public dashboard and opened Belay in Google Chrome. Belay saved the supplied [Samsung Phone search workflow](adapter/tablet-author/SKILL.md#synthetic-search-example) paused for review. A clinic-owned Samsung SM-X520 on Android 16, running the signed 0.2.0 build, linked to **My account**, disconnected, then linked as the **Practice default**. Each link was verified independently.

The reviewer approved one routine with three changing fields. A second signed Ask queued two different synthetic names, fictional numbers and messages. The tester closed the workspace and confirmed it was closed before enabling routine pickup on the tablet. The tablet remained online. Both items finished without a further approval or a model call during replay. An independent Android observer matched all six values in order in the search box.

After reopening Belay, the tester verified the unchanged approval and two completed runs. Repeating the first event ID left the count at two. The tester revoked the grant, removed the routine, disconnected the tablet and removed the observer.

This test covered the production service using synthetic data only. It used a supplied workflow and preselected inputs. No message was sent, no call was made, and no patient record was used. Live replies, delivery, and Spruce conversation handling remain unverified.

## 0.2 hosted DEV · December 29, 2026 UTC

A signed synthetic Provider session in hosted DEV asked Belay to propose the supplied [search workflow](adapter/tablet-author/SKILL.md#synthetic-search-example). The live model saved one paused routine. In Google Chrome the reviewer paired a Samsung SM-X520 running the signed 0.2.0 release on Android 16, reviewed all three changing fields and approved once. Routines were enabled once on the device.

The signed owner API supplied two synthetic cases and repeated each request with its original event ID. The hosted worker dispatched exactly two runs over HTTPS. Neither replay invoked a model or asked for approval. A separate Android observer saw the two names, two fictional phone numbers and two messages in order in Samsung Phone’s search field. The workflow cleared the field between values. Both receipts reported that the app opened. The observer supplied the independent evidence of the typed values.

The test revoked the grant, deleted the test routine, disconnected the tablet and removed the observer. This check covered on-arrival execution with a supplied workflow and synthetic inputs. It did not exercise patient selection, a conversation, Spruce, delivery, a call, a chart change or production. Send and Call stayed untouched.

## 0.2 local hosted routines · December 29, 2026 UTC

A dedicated Samsung SM-X520 running Android 16 was connected through the real Accessibility service. The debug build used a temporary USB loopback route to the local Belay API. The browser ran the built Hub against the API, PostgreSQL, the normal worker and the pinned Hermes client. All identities and inputs were synthetic. The model responses were scripted.

- An Ask proposed a Calculator check. A signed manager opened Automations, generated a pairing code, linked the Android app, reviewed the definition and approved a single schedule. An altered fingerprint, another owner, an already redeemed code and a stale approval were refused.
- On two distinct due occurrences the Android app opened Calculator, found the formula control and returned to Belay Connect Mobile independently. A separate observer checked both foreground changes and the formula control. Neither occurrence created a model orchestration or required an approval tap. The harness advanced the due times.
- The manager paused, resumed, revoked and disconnected the tablet. The ordinary resume path refused the revoked version. A separate run with a declared device transport fixture covered competing pickup, duplicate receipts and revocation during work.
- In a separate native Ask, the real sandbox ran the tablet command to propose and list a paused routine. The server returned only a summary. The public mobile build and service each have a bounded two-occurrence protocol model. The mobile model explored 13,330 states and the hosted model explored 107.
- Spruce reached its account screen. No provider account, live conversation, call, delivery, appointment change or patient data was used. The optional post-submit readback has not been validated in a messaging app. A successful app launch does not establish an ability to reach a contact.

These local checks used a disposable stack. The hosted checks above cover production HTTPS and enrollment. They leave live clinical decision-making untested. The release build has no loopback option. It declares only the Internet permission. The user also has to enable Accessibility in Android settings.

## 0.1 USB preview


December 29, 2026 UTC · Android 16 · Samsung SM-X520 · synthetic tablet-demo practice · local USB

The signed mobile 0.1.0 preview was installed on a physical tablet. The independent APK readback matched SHA-256 `33cd175b877aa5184496c7f858f772eaefef44a872b7a14a0afda3aedc327599`. No direct SMS or call permissions were declared.

| Check | Result |
|---|---|
| Hermes plugin | Discovered the plugin in a disposable profile, serialized the three tool schemas, saved the examples twice with stable hashes and refused an unassigned run. |
| Physical controller | Used Android instrumentation and UiAutomation temporarily. Pairing, wrong-key refusal, Stop before Clock, duplicate Stop and restart readback passed. Calculator reached the foreground and its formula control was observed. |
| Phone | The local Hermes tool loaded a saved version. Samsung Phone showed the exact fictional number. A separate UI observation confirmed it and cleared the field. Replays reused the receipt and changed inputs conflicted. |
| Recurring task | The same workflow loaded as a pinned Belay WorkflowSkill in an isolated profile. Hermes created, paused, resumed and ran a script-only job with a fresh fictional number. Independent readback and cleanup passed. A repeated run produced no new action or notification. The job and profile were removed. This exercised the scheduler runner directly, without waiting for a wall-clock tick. |
| Messages | Google Messages reached Sign In. The controller stopped and another observation confirmed the button. No message was typed into a signed-in conversation or sent. |
| Reply decisions | The Android parser and matching code processed synthetic ordered observations with 1, 2, earlier replies, duplicates, conflicting answers, unexpected text and a different yes/no mapping. This is logic coverage only. Spruce was absent. Its selectors require mapping on an authorized test account. |
| Limits | Android Accessibility was disabled during the test. The temporary screen transport exercised the same runner and real apps, without the normal service overlay. No real call, contact, message, delivery, patient write or appointment update. No live model judgment, hosted Ask, production deployment or browser certification. |

The authoring and dispatch choices were scripted. The SDK used the actual Hermes registry, Responses adapter and tool handler at `ea0c2b820bd30bace020a3791d8aef0b44002e0d`. The workflow snapshot came from Belay workspace source `41542d6efdb89551e3a979f81e1fad62f6125afb`. No private Belay runtime files are bundled here.

## Reproduce

Use the [build prerequisites](README.md), a dedicated synthetic test profile, no paired messaging account, a blank Samsung dial pad and one USB tablet. Use the same signing key for the app and instrumentation. Keep all link files outside the checkout. On a fresh development device install both debug APKs. For a release target build and sign both for the matching variant. The test leaves the app installed. Remove only the temporary test package you installed.

```sh
./gradlew assembleMobileRelease lintMobileRelease assembleMobileDebugAndroidTest
python3 -m unittest discover -q
(cd formal && java -jar "$TLA_JAR" Tablet)
# In the Hermes environment, with this checkout and the Belay workflow_skills module on PYTHONPATH
python3 qa/plugin.py
python3 qa/usb.py /private/test/profile/link.json
```

[Physical scenario](src/androidTestMobile/kotlin/dev/freedive/TabletJourney.kt) · [Host scenario](qa/usb.py) · [Script-only job](qa/cron_trial.py) · [Protocol and modeling limits](PROTOCOL.md)

Two early test failures mattered. Android's text index missed web-based buttons, so the independent observer now traverses the visible controls. A staff disposition could advance before host readback. Preparation and submission now have distinct outcomes. The final replay checks the durable observation after a restart. Release lint passed with warnings. The original Freedive smoke suite passed 115 checks. The two-request TLC run explored 1,550 distinct states without a violation.
