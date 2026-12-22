---
name: android-intent-security
description: Audits, detects, and remediates Android Intent and component security
  vulnerabilities. Use this skill when auditing component configurations in AndroidManifest.xml
  (activities, services, receivers) or source code handling incoming Intents (getIntent,
  getParcelableExtra, PendingIntent) to prevent Intent Redirection and unauthorized access.
license: Complete terms in LICENSE.txt
metadata:
  author: Google LLC (tailored for TotalCheck)
  last-updated: '2026-12-16'
  keywords:
  - recipe
  - Android
  - Security
  - Intent
  - Redirection
  - PendingIntent
  - BroadcastReceiver
  - onNewIntent
  - IntentSanitizer
  - Vulnerability
---

> **TotalCheck 專案適用邊界（強制優先遵守）**
> - **核心受稽核元件清單**：`MainActivity`（launcher）、`SnoozeOverlayActivity`（`singleInstance`、`exported="false"` + `onNewIntent` `sessionId` 重置）、`ReminderBroadcastReceiver`（`exported="false"`）、`ReminderBootReceiver`（僅接收系統 Protected Broadcasts）、`TotalCheckWidgetReceiver` / `TotalCheckCounterWidgetReceiver`（`AppWidgetProvider`）、`TotalCheckWidgetViewsService`（API 26–30 `RemoteViewsService`，須具 `BIND_REMOTEVIEWS` 權限）、以及 SAF `DocumentUriReader`（強制 `2 MB` 上限）。
> - **專案專屬契約**：
>   - `ADR-013`:通知啟動 `SnoozeOverlayActivity` 須以 `PendingIntent.getActivity` 搭配 `ComponentName.createRelative(context.packageName, SnoozeOverlayContract.ACTIVITY_CLASS_NAME)` 與 `PendingIntent.FLAG_IMMUTABLE` 直啟,嚴禁經由 BroadcastReceiver Trampoline.
>   - `PendingIntent` `RequestCode`：一律採無重疊位元位移編碼（`(kind shl 24) or (id.toInt() and 0xFFFFFF)`）。
>   - 本專案無自訂 `ContentProvider` 與跨 App AIDL `Service`，無須引入對應樣板。

This skill provides guidelines and patterns to secure Android components
(Activities, Services, Broadcast Receivers) and handle Intents safely,
preventing privilege escalation and unauthorized access.

## Glossary

- **Intent:** An asynchronous messaging object used to request an action from another app component.
- **Exported component:** A component (`android:exported="true"`) accessible to other apps on the device.
- **Sticky intent:** A broadcast intent that remains in the system cache after it's sent, allowing any app to retrieve its contents.
- **Signature permission:** A permission whose protection level is set to `signature`, granted only to apps signed with the same developer key.
- **onNewIntent:** An activity lifecycle callback invoked when an activity is launched with `singleTop` / `singleTask` / `singleInstance` and is already running.
- **PendingIntent:** A token granted to a foreign application (for example, system services like `AlarmManager`, `NotificationManager`, or `AppWidgetManager`) allowing it to execute a predefined Intent with the creator's permissions.
- **Mutable PendingIntent:** A PendingIntent that allows the receiving application to modify its underlying Intent parameters.
- **IntentSanitizer:** A utility class in AndroidX Core used to build a safe, sanitized copy of an incoming Intent by filtering out unauthorized components, actions, or extras.
- **Intent redirection (forwarding):** A vulnerability where an application receives an intent from an untrusted source and uses it to launch a private, non-exported component.

## Prerequisites

- The agent **MUST** understand the lifecycle and security implications of `onCreate`, `onNewIntent`, and `singleTop` / `singleInstance` launch modes.
- The agent **MUST** verify `<activity>`, `<service>`, and `<receiver>` tags in `AndroidManifest.xml`, including `android:exported` and `android:permission` attributes.

## Limitations

- This skill focuses on local inter-component and inter-app communication security on the Android platform.
- This skill **doesn't** cover network security, TLS configuration, or general runtime permission request flows.

## Setup and dependencies

- **Android SDK:** TotalCheck targets `minSdk 26` / `targetSdk 36`.
- **AndroidX Core Library:** `androidx.core:core` 1.9.0+ is already included for `IntentSanitizer` and `IntentCompat`.

*** ** * ** ***

## Intent security logic and decisions

### 1. Intent routing comparison

| Intent Delivery Method | Scope | Recommended Use Case |
|---|---|---|
| Explicit Intent (Internal) | App Private | Launching internal activities (`SnoozeOverlayActivity`), alarm receivers, and widget commands |
| Implicit Intent | System Wide | Opening Android system settings or SAF document picker (`ACTION_OPEN_DOCUMENT` / `ACTION_CREATE_DOCUMENT`) |
| Local Broadcasts (`LocalBroadcastManager`, DEPRECATED) | App Private | **Deprecated**: Use Kotlin `Flow` / `StateFlow` instead |
| System Broadcasts | System Wide | Receiving Protected Broadcasts (`BOOT_COMPLETED`, `TIMEZONE_CHANGED`, `TIME_SET`, `MY_PACKAGE_REPLACED`, `SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED`) |

### 2. PendingIntent mutability flag options

| Flag Name | Mutability | Recommended Use Case |
|---|---|---|
| `PendingIntent.FLAG_IMMUTABLE` | Immutable | **Default for all TotalCheck PendingIntents** (alarms, notifications, snooze overlay, widget buttons) |
| `PendingIntent.FLAG_MUTABLE` | Mutable | Only when system must fill in extras (e.g., `RemoteViews` collection fill-in template — **MUST** pin explicit target component on the base `Intent`) |

### 3. Intent handling and redirection logic

```text
IF (the component receives a nested Intent as an extra) {
  IF (AndroidX Core 1.9.0+ is available) {
    MUST construct an IntentSanitizer with an explicit allowlist of components, actions, data, and extras.
    MUST call sanitizeByThrowing() or sanitizeByFiltering() before launching.
  } ELSE {
    MUST reject or strip URI permission grant flags
      (FLAG_GRANT_READ_URI_PERMISSION, FLAG_GRANT_WRITE_URI_PERMISSION,
       FLAG_GRANT_PERSISTABLE_URI_PERMISSION, FLAG_GRANT_PREFIX_URI_PERMISSION).
    MUST resolve the target component using resolveActivity() and verify
      that both packageName and className match an explicit allowlist.
  }
  NEVER launch the nested Intent directly without validation.
}

IF (the component handles broadcasts) {
  MUST rely on the system's Protected Broadcast mechanism for system events.
  MUST set android:exported="false" for internal receivers (e.g. ReminderBroadcastReceiver).
  MUST verify action allowlist inside onReceive() for exported receivers (ReminderBootReceiver, AppWidgetProviders).
  MUST use ContextCompat.RECEIVER_NOT_EXPORTED for dynamic receivers.
  IF (using ContextCompat.registerReceiver with RECEIVER_NOT_EXPORTED AND minSdk < 33) {
    MUST verify that ${applicationId}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION
      is properly handled by AndroidX Core manifest merger.
  }
}
```

### 4. PendingIntent security logic

```text
IF (a PendingIntent is created for delivery to AlarmManager / NotificationManager / AppWidgetManager) {
  MUST use PendingIntent.FLAG_IMMUTABLE by default.
  MUST set an explicit ComponentName or class on the base Intent.
  IF (a PendingIntent must be mutable, e.g. RemoteViews ListView template) {
    MUST set the explicit target component on the base Intent.
    NEVER create an implicit, mutable PendingIntent.
  }
}
```

*** ** * ** ***

## Code and configuration patterns

### 1. Safe intent redirection (manual verification)

```kotlin
fun safeIntentRedirectionManual() {
    val nestedIntent = IntentCompat.getParcelableExtra(intent, "EXTRA_NESTED_INTENT", Intent::class.java)
    if (nestedIntent != null) {
        val hasUriPermissionGrants = (
            nestedIntent.flags and (
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
                )
            ) != 0
        if (hasUriPermissionGrants) {
            throw SecurityException("Nested intent contains forbidden URI permission grant flags!")
        }

        nestedIntent.selector = null

        val target = nestedIntent.resolveActivity(packageManager)
        if (target != null &&
            target.packageName == packageName &&
            target.className == TargetActivity::class.java.name
        ) {
            nestedIntent.component = target
            startActivity(nestedIntent)
        } else {
            throw SecurityException("Invalid or disallowed redirect target: $target")
        }
    }
}
```

### 2. Safe intent redirection using `IntentSanitizer`

```kotlin
fun safeIntentRedirectionSanitizer() {
    val sanitizer = IntentSanitizer.Builder()
        .allowComponent(ComponentName(this, TargetActivity::class.java))
        .allowAction(Intent.ACTION_VIEW)
        .allowExtra("checklist_id", Long::class.java) { it > 0L }
        .build()

    val safeIntent = try {
        val untrusted = IntentCompat.getParcelableExtra(intent, "EXTRA_NESTED_INTENT", Intent::class.java)
            ?: return
        sanitizer.sanitizeByThrowing(untrusted)
    } catch (_: SecurityException) {
        Log.w("SECURITY_ALERT", "Blocked non-allowlisted nested intent")
        return
    } catch (_: BadParcelableException) {
        Log.w("SECURITY_ALERT", "Malformed nested intent")
        return
    }

    startActivity(safeIntent)
}
```

### 3. Safe `onNewIntent` lifecycle verification (warm boot / `singleInstance` reentry)

Activities like `MainActivity` and `SnoozeOverlayActivity` that reuse an existing instance **MUST** update `intent = newIntent`, validate extras, and reset session state inside `onNewIntent`:

```kotlin
override fun onNewIntent(newIntent: Intent) {
    super.onNewIntent(newIntent)
    setIntent(newIntent)

    if (validateIntent(newIntent)) {
        processIntentPayload(newIntent)
    } else {
        Log.w("SECURITY_ALERT", "Received invalid or insecure intent during warm reentry")
    }
}
```

### 4. Secure `PendingIntent` creation

```kotlin
fun createSecurePendingIntent(context: Context, requestCode: Int, checklistId: Long): PendingIntent {
    val intent = Intent().apply {
        component = ComponentName.createRelative(
            context.packageName,
            ".ui.main.SnoozeOverlayActivity",
        )
        putExtra("extra_checklist_id", checklistId)
    }
    return PendingIntent.getActivity(
        context,
        requestCode,
        intent,
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
```

## Error handling

Handle component launch and intent parsing failures securely without crashing or leaking internal details:

```kotlin
fun safeIntentExtraParse(intent: Intent): Long? {
    return try {
        val checklistId = intent.getLongExtra("extra_checklist_id", -1L)
        checklistId.takeIf { it > 0L }
    } catch (e: BadParcelableException) {
        Log.w("SECURITY_ALERT", "Malformed intent extras", e)
        null
    }
}
```

## Reporting guidelines

When this skill is executed to audit or harden component/Intent security, provide a concise report covering:
1. **Security alignment area** (e.g., Manifest `exported` audit, `PendingIntent` immutability, `onNewIntent` validation).
2. **Impact and priority** (High / Medium / Low).
3. **Modified files & unified diff**.
4. **Verification steps** (`scripts/verify-guards.ps1` + `.\gradlew testDebugUnitTest`).

## Quality checklist

### NEVER

- **NEVER** launch a nested `Intent` received from an untrusted source without allowlist component verification and stripping `FLAG_GRANT_*_URI_PERMISSION` flags.
- **NEVER** use sticky broadcasts (`sendStickyBroadcast`).
- **NEVER** process incoming intents in `onNewIntent` without applying the same validation and state reset as `onCreate`.
- **NEVER** create an implicit, mutable `PendingIntent`.
- **NEVER** use `Binder.getCallingUid` inside `BroadcastReceiver.onReceive` to identify the broadcast sender.

### DO

- **MUST** explicitly set `android:exported="false"` for all internal activities, receivers, and services that do not need external invocation.
- **MUST** protect `RemoteViewsService` (`TotalCheckWidgetViewsService`) with `android:permission="android.permission.BIND_REMOTEVIEWS"`.
- **MUST** validate all incoming intent actions and extras gracefully (guard against missing, negative, or malformed values).
- **MUST** call `setIntent(newIntent)` inside `onNewIntent()` before processing payloads.
- **MUST** use `PendingIntent.FLAG_IMMUTABLE` by default and explicit `ComponentName` targets.
- **MUST** rely on system Protected Broadcasts for boot/time/timezone receivers and filter `intent.action` strictly in `onReceive`.
