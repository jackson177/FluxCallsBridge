package app.flux.callsbridge;

import android.app.Notification;
import android.app.PendingIntent;
import android.telecom.Connection;
import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * LSPosed hook for WhatsApp, Telegram, and Instagram:
 *  - Suppresses Notification.Builder.setFullScreenIntent(...) for incoming call alerts
 *    so the 3rd-party app cannot hijack the screen while keeping its notification and
 *    Answer/Decline/Mute PendingIntents intact for Flux Phone's AppAlerts/AppPanel.
 *  - Suppresses duplicate Connection.onShowIncomingCallUi() calls for self-managed VoIP.
 *  - Never touches audio focus, microphone, Telecom routing, or call encryption.
 */
public final class BridgeHook implements IXposedHookLoadPackage {
  private static final String TAG = "FluxCallsBridge";

  private static final Set<String> TARGETS =
      new HashSet<>(
          Arrays.asList(
              "com.whatsapp",
              "com.whatsapp.w4b",
              "com.wupp.app",
              "org.telegram.messenger",
              "org.telegram.messenger.web",
              "org.thunderdog.challegram",
              "com.exteragram.messenger",
              "com.instagram.android",
              "com.instagram.lite"));

  @Override
  public void handleLoadPackage(final XC_LoadPackage.LoadPackageParam lpparam) {
    if (lpparam == null || lpparam.packageName == null || !TARGETS.contains(lpparam.packageName)) {
      return;
    }

    final String pkg = lpparam.packageName;
    XposedBridge.log(TAG + ": attached to " + pkg);

    // 1. Suppress full-screen incoming call intents while preserving notification + action buttons.
    try {
      XposedHelpers.findAndHookMethod(
          Notification.Builder.class,
          "setFullScreenIntent",
          PendingIntent.class,
          boolean.class,
          new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
              Object intent = param.args[0];
              if (intent != null) {
                param.args[0] = null;
                param.args[1] = Boolean.FALSE;
                XposedBridge.log(TAG + ": suppressed fullScreenIntent in " + pkg);
              }
            }
          });
    } catch (Throwable t) {
      XposedBridge.log(TAG + ": failed hooking setFullScreenIntent in " + pkg + ": " + t);
    }

    // 2. Suppress self-managed Telecom incoming call UI triggers (keeps audio/mic untouched).
    try {
      XposedHelpers.findAndHookMethod(
          Connection.class,
          "onShowIncomingCallUi",
          new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
              param.setResult(null);
              XposedBridge.log(TAG + ": suppressed Connection.onShowIncomingCallUi in " + pkg);
            }
          });
    } catch (Throwable t) {
      XposedBridge.log(TAG + ": failed hooking onShowIncomingCallUi in " + pkg + ": " + t);
    }
  }
}
