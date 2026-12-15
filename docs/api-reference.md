# API Reference

Integrations and automations can rely on these specs (kept in sync with the app code).

## Webhook payload

JSON `POST` body and optional **Protobuf / gRPC** delivery (`HealthWebhook.Deliver`).

- Full field tables, units, and examples: [webhook.md](webhook.md)
- Schema: [`proto/hcwebhook/v1/health_payload.proto`](../proto/hcwebhook/v1/health_payload.proto)
- Example receivers: [`server/example/`](../server/example/)

The JSON body is one object: always `timestamp` (when the payload was built) and
`app_version`, plus optional snake_case arrays per data type (each key omitted if
there are no records in that batch). Background sync reads a rolling 48-hour window
and, by default, only sends records new since the last successful sync per type
(the first run has no prior watermark).

Delivery is `POST` with `Content-Type: application/json; charset=utf-8` by default.
Per webhook you can switch to Protobuf / gRPC. Delivery includes short retry
handling (up to 3 attempts with exponential backoff); if it still fails, data is
retried on the next successful sync trigger (manual, interval, or scheduled).

## Local HTTP server

`GET` endpoints (`/`, `/latest`, `/ping`), query parameters, listen binding, and
default port **8787**. Returns the same JSON schema as the webhook payload.

- Details and pull-vs-sync semantics: [local-http.md](local-http.md)

## Start a sync from another app

Any app can start a sync, and can limit it to some data types. Data goes only to the
webhooks that the user set up. The caller cannot change settings, turn on a type, or
read data. One trigger is accepted per minute. The user can turn this off in
**Automation → Allow other apps**.

**Broadcast intent**

| Field | Value |
| --- | --- |
| Action | `com.hcwebhook.app.ACTION_SYNC` |
| Package | `com.hcwebhook.app` (required; Android drops the broadcast without it) |
| Extra `types` | optional string, comma list of type names. Missing: all enabled types |
| Extra `days` | optional, last N days (1 to 365). Int or string |
| Extra `start` | optional, ISO-8601 instant, `YYYY-MM-DD` or epoch ms. Wins over `days` |
| Extra `end` | optional, needs `start`. Missing: now. A date means the end of that day |

```kotlin
context.sendBroadcast(
    Intent("com.hcwebhook.app.ACTION_SYNC")
        .setPackage("com.hcwebhook.app")
        .putExtra("types", "steps,heart_rate")
)
```

```sh
adb shell am broadcast -a com.hcwebhook.app.ACTION_SYNC -p com.hcwebhook.app --es types steps,heart_rate
```

Rules: names are not case-sensitive, and `-` or a space works like `_`. A type the user did
not enable in the app is never synced. Unknown names are ignored. If no name is known, the
whole intent is ignored. A range (`days`, or `start` and `end`) reads the whole window and
does not move the sync position; a bad range value ignores the intent. The app gives no result back; read the delivery on your webhook.

**Tasker plugin (Locale format).** Apps that support Locale/Tasker action plugins show
HC Webhook as an action with a type picker. Setup action
`com.twofortyfouram.locale.intent.action.EDIT_SETTING`, fire action
`com.twofortyfouram.locale.intent.action.FIRE_SETTING`, bundle key
`com.hcwebhook.app.extra.TYPES` (string, same format as `types`). Range keys, all strings: `com.hcwebhook.app.extra.DAYS`,
`com.hcwebhook.app.extra.START`, `com.hcwebhook.app.extra.END`. The picker has three modes:
since last sync, last days, dates.

Building an automation app? See the guide "Build an automation app that works with HC Webhook" (automation-apps.md).

**Type names.** These names are stable. They are never renamed or removed without a
migration, and a unit test guards the list.

`steps`, `sleep`, `heart_rate`, `heart_rate_variability`, `distance`, `active_calories`,
`total_calories`, `weight`, `height`, `blood_pressure`, `blood_glucose`, `oxygen_saturation`,
`body_temperature`, `skin_temperature`, `respiratory_rate`, `resting_heart_rate`, `exercise`,
`hydration`, `nutrition`, `basal_metabolic_rate`, `body_fat`, `lean_body_mass`,
`body_water_mass`, `vo2_max`, `bone_mass`, `menstruation_flow`, `menstruation_period`,
`intermenstrual_bleeding`, `ovulation_test`, `cervical_mucus`, `sexual_activity`,
`basal_body_temperature`, `mindfulness`.

## gRPC example servers

Docker one-liner, Python / TypeScript / Go / PHP receivers, metadata auth
(`x-api-key`), and TLS notes: [`server/example/README.md`](../server/example/README.md)
