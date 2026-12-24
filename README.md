# Flux Calls Bridge (LSPosed Module)

Suppresses WhatsApp, Telegram, and Instagram's full-screen incoming call UI so **Flux Phone** displays its own clean MD3E call screen while keeping each app's native VoIP audio, encryption, and microphone 100% untouched.

## What it hooks
- `Notification.Builder.setFullScreenIntent(PendingIntent, boolean)` — clears the full-screen hijack intent while keeping the notification and its Answer/Decline/Mute `PendingIntent` actions intact for Flux Phone.
- `android.telecom.Connection.onShowIncomingCallUi()` — suppresses duplicate self-managed incoming call UI triggers.

## Install
1. Build or download `FluxCallsBridge-1.0.0.apk` from GitHub Actions.
2. Install the APK and enable **Flux Calls Bridge** in **LSPosed Manager**.
3. Verify the auto-selected scope includes WhatsApp, Telegram, and Instagram (and their variants).
4. Force-stop WhatsApp / Telegram / Instagram (or reboot).
5. Ensure **Flux Phone → Menu → 3rd party calls** has your desired apps toggled ON and **Notification Access** is granted to **Flux Connect**.
