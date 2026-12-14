# Sharing an app's data with widgets

An Android app can hand Omalauncher's widgets a summary of its own data, so a
widget shows it without the app's server, an API key or Linux. A widget reads
it with `source x = android.app("com.example.app")` (owl 29, see
`app/src/main/assets/widgets/docs/android.md`). This page is for the app's side:
what it has to offer for that to work.

The app decides what it shares, in a JSON document of its own design, and which
launchers may read it. Nothing is shared until the user allows it in the app.

## The contract (version 1)

1. **A provider** in the app's manifest, exported, with the authority
   `<applicationId>.omalauncher`:

   ```xml
   <provider
       android:name=".LauncherDataProvider"
       android:authorities="${applicationId}.omalauncher"
       android:exported="true" />
   ```

   The app also needs a launcher icon (an activity with `MAIN` and
   `LAUNCHER`): Omalauncher sees the apps it can launch, and Android hides the
   rest from it, provider and all.

   It needs no permission of its own. It decides who reads it in `call`, by
   `callingPackage`, which Android checks against the caller's uid.

2. **`call(method = "read")`** answers with a `Bundle`:

   | key | type | |
   |---|---|---|
   | `contract` | Int | `1` |
   | `status` | String | `ok`, `ask` or `locked` |
   | `json` | String | the data, with `ok`: a JSON object, at most 256 KB |
   | `updated` | Long | when the data was last brought up to date, epoch milliseconds; optional |
   | `allow` | String | a link the widget may open (`url(...)`) to where the user allows it, like `myapp://open/settings`; optional |

   - `ask`: this caller isn't allowed yet. The app should remember that it
     asked, so its settings can offer it by name (see below), and leave out
     `json`.
   - `locked`: the app's own lock is on, so it shares no figures. Leave out `json`.
   - Answer quickly from what's already on the phone: `call` runs on a binder
     thread while a widget waits. Never fetch from the network in it.

   The launcher passes `contract = 1` in the extras. An app that someday
   changes the contract keeps answering version 1 the same way.

3. **Changes**: after its data changes, and when the user allows or stops
   allowing a launcher or locks the app, the app calls

   ```kotlin
   context.contentResolver.notifyChange(Uri.parse("content://${context.packageName}.omalauncher/data"), null)
   ```

   Widgets showing it read it again at once. Without this they still read it
   every 5 minutes while on screen, and whenever they come into view.

## What the widget gets

`android.app("com.example.app")` is

```
{installed, shares, status, data, updated, allow, name}
```

- `installed`: whether the app is on the phone. `name` is its label.
- `shares`: whether it offers the provider above.
- `status`: the provider's `ok`, `ask` or `locked`; `missing` when it isn't
  installed or doesn't share; `error` when it failed to answer (a crash, a
  timeout, JSON that doesn't parse).
- `data`: the parsed JSON with `ok`, else null.
- `updated`: Unix seconds, or null.
- `allow`: the provider's link, or null.

## Allowing a launcher

Keep the list of allowed packages in the app's own storage, empty at first.
When a package not on it calls, answer `ask` and remember it as having asked.
The app's settings list the apps that asked with a switch each, named by
`PackageManager.getApplicationLabel` (a caller that used your provider is
visible to your app). Switching one on or off calls `notifyChange` as above.

Centsible does this in Settings → Widgets & tiles; see its
`app/src/main/kotlin/app/centsible/glance/LauncherDataProvider.kt`.
Jokarz Timeclock does it in Settings ▸ Launchers, and also shares links that
clock in and out without opening the app; see its `docs/OMALAUNCHER.md` and
`examples/jokarz-timeclock.owl` here.

## A minimal provider

```kotlin
class LauncherDataProvider : ContentProvider() {
    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method != "read") return null
        val context = context ?: return null
        val caller = callingPackage ?: return null
        val access = LauncherAccess(context) // your allow list, in SharedPreferences
        val out = Bundle().apply {
            putInt("contract", 1)
            putString("allow", "myapp://open/settings")
        }
        if (!access.allowed(caller)) {
            access.asked(caller)
            return out.apply { putString("status", "ask") }
        }
        if (appLocked(context)) return out.apply { putString("status", "locked") }
        val json = summaryJson(context) // what's on the phone already
        return out.apply {
            putString("status", "ok")
            putString("json", json)
            putLong("updated", lastUpdated(context))
        }
    }

    // A call-only provider: no rows.
    override fun query(uri: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
}
```

Document the JSON the app shares (its field names and units) somewhere widget
writers will find it, and only ever add to it: widgets on people's phones read
the fields as they are.
