# Build an automation app that works with HC Webhook

This guide is for developers of Tasker-like apps (automation, routines, smart-home or
shortcut apps). It shows how to let your users start an HC Webhook sync, limited to the
data types they choose.

The calling app gets no data back. HC Webhook sends the data to the webhooks that the user
set up. Your app cannot change settings or turn on a data type. One trigger is accepted per
minute for each request, with a cap of 10 triggers a minute in total. The user can block other
apps in **Settings → Automation → Let other apps start a sync**. Each trigger shows in
**Logs → Automation**, with the raw extras that started it.
Package name: `com.hcwebhook.app` (a debug build ends with `.debug`).

Pick one of three ways. The simplest one for the user is a **saved automation**.

## Saved automations (simplest)

The user makes a named automation in **Automation → New automation**. It holds the data types,
the webhooks and the time range. Your app only sends the name:

```kotlin
context.sendBroadcast(
    Intent("com.hcwebhook.app.ACTION_SYNC")
        .setPackage("com.hcwebhook.app")
        .putExtra("automation", "Heart to Grafana")   // not case-sensitive
)
```

- `automation` replaces all other extras. The settings of the automation are used.
- An unknown name is ignored.
- Time ranges `Today` and `Yesterday` are read when the sync runs, so a daily automation stays current.
- Way A (the plugin) shows the saved automations as a list. The user picks one, so nobody types a name.
- The Automation screen shows the ready adb command for each automation.

Pick one of two ways when you do not use a saved automation.

| | Way A: plugin host | Way B: own screen |
| --- | --- | --- |
| Type picker | HC Webhook shows its own | You build it |
| Type names | You never see them | You use the list below |
| Work for you | Medium | Small |
| Also works with other Locale plugins | Yes | No |

## Way A: host the plugin (Locale format)

HC Webhook is a Locale action plugin. If your app is already a Locale/Tasker plugin host,
nothing new is needed. If not, do these four steps.

**1. Declare package visibility** (Android 11 and newer), in your manifest:

```xml
<queries>
    <intent><action android:name="com.twofortyfouram.locale.intent.action.EDIT_SETTING" /></intent>
    <intent><action android:name="com.twofortyfouram.locale.intent.action.FIRE_SETTING" /></intent>
</queries>
```

**2. Find the plugins** and show them to the user:

```kotlin
val edit = Intent("com.twofortyfouram.locale.intent.action.EDIT_SETTING")
val plugins = packageManager.queryIntentActivities(edit, 0)   // HC Webhook is one of them
```

**3. Open the setup screen** of the plugin the user chose. Wait for the result:

```kotlin
val intent = Intent("com.twofortyfouram.locale.intent.action.EDIT_SETTING")
    .setComponent(ComponentName(info.activityInfo.packageName, info.activityInfo.name))
// To edit an action that exists, send the saved bundle back:
savedBundle?.let { intent.putExtra("com.twofortyfouram.locale.intent.extra.BUNDLE", it) }
launcher.launch(intent)   // ActivityResultContracts.StartActivityForResult
```

When the result is `RESULT_OK`, read two extras from the result intent:

| Extra | Type | What to do |
| --- | --- | --- |
| `com.twofortyfouram.locale.intent.extra.BUNDLE` | `Bundle` | Save it exactly as it is. Do not read or change it. |
| `com.twofortyfouram.locale.intent.extra.BLURB` | `String` | Show it under the action, for example "Sleep, Heart Rate". |

When the result is `RESULT_CANCELED`, discard the change.

**4. Run the action** when your trigger fires. Send the saved bundle back:

```kotlin
val fire = Intent("com.twofortyfouram.locale.intent.action.FIRE_SETTING")
    .setComponent(ComponentName("com.hcwebhook.app", "com.hcwebhook.app.TaskerFireReceiver"))
    .putExtra("com.twofortyfouram.locale.intent.extra.BUNDLE", savedBundle)
context.sendBroadcast(fire)
```

To find the receiver class from the plugin you chose, use
`packageManager.queryBroadcastReceivers(Intent(FIRE_SETTING).setPackage(pkg), 0)`.

## Way B: own screen and a plain broadcast

Show your own list of data types. When your trigger fires, send one broadcast:

```kotlin
context.sendBroadcast(
    Intent("com.hcwebhook.app.ACTION_SYNC")
        .setPackage("com.hcwebhook.app")          // required
        .putExtra("types", "steps,heart_rate")    // optional
        .putExtra("days", 7)                      // optional: last 7 days
)
```

- `webhooks`: optional comma list. A name matches the webhook name. A webhook with no name matches its host (`example.com`) or its full URL. Names are not case-sensitive. If you leave it out, all enabled webhooks get the data. A name that matches no enabled webhook cancels the sync. A sync for only some webhooks does not move the sync position, so the other webhooks still get their data later.
- `types`: comma list of names from the list below. If you leave it out, all types that the
  user enabled in HC Webhook sync.
- Names are not case-sensitive. `-` or a space works like `_`.
- A type that the user did not enable in HC Webhook is never synced.
- Unknown names are ignored. If no name is known, the whole intent is ignored.
- Without `setPackage`, Android drops the broadcast.

### Time range (optional)

Without a range, the sync sends only new data since the last sync. Use a range to backfill.

- `days`: last N days, 1 to 365.
- `start`: ISO-8601 instant, date (`2026-12-01`, local midnight) or epoch milliseconds.
- `end`: same formats. Needs `start`. Missing: now. A date means the end of that day.
- `range`: `today` or `yesterday`. The window is worked out when the sync runs. `days`, `start` and `end` win over `range`. Any other value ignores the whole intent.
- `start` wins over `days`. A bad value ignores the whole intent, so a typo never starts a full sync.
- A range sends the whole window each time and does not move the sync position. Do not use it
  for a routine run: the same data goes out again.
- Number extras can be int or string.

### Type names

These names are stable. HC Webhook never renames or removes one without a migration, and a
unit test guards the list. New types can appear in later versions.

`steps`, `sleep`, `heart_rate`, `heart_rate_variability`, `distance`, `active_calories`,
`total_calories`, `weight`, `height`, `blood_pressure`, `blood_glucose`, `oxygen_saturation`,
`body_temperature`, `skin_temperature`, `respiratory_rate`, `resting_heart_rate`, `exercise`,
`hydration`, `nutrition`, `basal_metabolic_rate`, `body_fat`, `lean_body_mass`,
`body_water_mass`, `vo2_max`, `bone_mass`, `menstruation_flow`, `menstruation_period`,
`intermenstrual_bleeding`, `ovulation_test`, `cervical_mucus`, `sexual_activity`,
`basal_body_temperature`, `mindfulness`.

## Good behavior in your app

- Do not trigger more than once per minute for the same request. Extra triggers are dropped without a message. The user can read the reason in **Logs → Automation**.
- Tell the user to enable the data types in HC Webhook first.
- Tell the user that Android battery limits can delay a broadcast on some phones.
- Android does not deliver a broadcast to an app that the user force-stopped. The user must open HC Webhook once to clear that state.
- Do not ask for health data. You do not receive any.

## Test it

```sh
adb shell am broadcast -a com.hcwebhook.app.ACTION_SYNC -p com.hcwebhook.app --es types steps
adb logcat -s SyncTriggerReceiver TaskerFireReceiver
```

Log lines: `Sync started`, `Automation started`, `Ignored: unknown automation, bad range, or under a
minute since the last trigger`, `Ignored: no known data type`, `Ignored: range must be today or
yesterday`, `Ignored: no enabled webhook matches`, `Ignored: other apps may not start syncs`.

## The automation log

**Logs → Automation** lists each trigger, newest first, up to 100. Each line shows the time, the
way it came (intent, plugin, tile, widget or app), the saved automation name, and the result
(`Success`, `No new data`, `Failed`, `Running` or `Ignored`). Tap a line for the reason, the
number of records and the **raw extras** that started it. The log stays on the device.

On Android 14 and newer, the log also shows which app sent the broadcast, but only when the
sender chose to share its identity (`BroadcastOptions.setShareIdentityEnabled(true)`). If your
app wants to appear in the log by name, set this option when you send.


## React to a sync result

Turn on **Send sync results to other apps** in Automation. After each sync, HC Webhook sends the broadcast
`com.hcwebhook.app.ACTION_SYNC_RESULT`. Any app can listen. It holds no health data and no URL.

Extras:
- `status`: `success`, `no_data` or `failed`.
- `source`: what started the sync, e.g. `auto`, `manual`, `intent`, `tile`, `widget`. (An intent from a plugin reports `intent`.)
- `items`: how many records went out. 0 for `failed` and `no_data`.
- `reason`: only for `failed`. The error class, e.g. `IOException`.

Tasker: Event, System, Intent Received. Action `com.hcwebhook.app.ACTION_SYNC_RESULT`. Add a condition on `%status`.
MacroDroid: Trigger, Device Events, Intent Received. Same action.

Your own app: register a receiver in code while your app runs.

```kotlin
val filter = IntentFilter("com.hcwebhook.app.ACTION_SYNC_RESULT")
ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
// in onReceive: intent.getStringExtra("status"), intent.getIntExtra("items", 0)
```

Android 8 and newer do not deliver a general broadcast to a receiver that is only in the manifest. Register the
receiver in code while your app runs, for example in a foreground service.
