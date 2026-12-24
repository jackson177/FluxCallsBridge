# Flux Calls Bridge (LSPosed Module)

Suppresses WhatsApp, Telegram, and Instagram's incoming/heads-up/full-screen call UI (even when unlocked) and redirects outgoing calls to **Flux Phone**, while keeping each app's native VoIP audio, encryption, and microphone 100% untouched.

## What it hooks
- `Notification.Builder.setFullScreenIntent(PendingIntent, boolean)` — clears the full-screen hijack intent while keeping Answer/Decline/Mute `PendingIntent` actions intact for Flux Phone.
- `NotificationManager.notify(...)` — detects call notifications (`CATEGORY_CALL`, `fullScreenIntent`, or `CallStyle` extras), clears sound/vibrate/insistent/high-priority flags, and downgrades priority to `PRIORITY_MIN` so no heads-up banner appears even when unlocked (while Flux Phone's `AppAlerts` still receives the call and actions).
- `android.telecom.Connection.onShowIncomingCallUi()` — suppresses duplicate self-managed incoming call UI triggers.
- `ContextWrapper.startActivity` / `Activity.startActivity` — detects outgoing/active call screens (`VoipActivity`, `VoIPActivity`, `CallActivity`, `RtcCallActivity`, `IgCallActivity`) and redirects cleanly to **Flux Phone**'s `AppPanel` while leaving the call's audio running in the background.

## Install
1. Push this repo to `https://github.com/jackson177/FluxCallsBridge` and download `FluxCallsBridge-1.0.0.apk` from GitHub Actions.
2. Install the APK and enable **Flux Calls Bridge** in **LSPosed Manager**.
3. Verify the auto-selected scope includes WhatsApp, Telegram, and Instagram (and their variants).
4. Force-stop WhatsApp / Telegram / Instagram (or reboot).
5. Ensure **Flux Phone → Menu → 3rd party calls** has your desired apps toggled ON and **Notification Access** is granted to **Flux Connect**.
