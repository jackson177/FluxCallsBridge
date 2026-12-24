package app.flux.callsbridge;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.telecom.Connection;
import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * LSPosed hook for WhatsApp, Telegram, and Instagram:
 *  1. Suppresses incoming call fullScreenIntent AND downgrades call notifications
 *     (even when unlocked) while preserving Answer/Decline/Mute PendingIntents for Flux Phone.
 *  2. Suppresses duplicate Connection.onShowIncomingCallUi() calls for self-managed VoIP.
 *  3. Detects outgoing & in-conversation call UI launches (via startActivity AND Activity.onResume)
 *     and redirects cleanly to Flux Phone's AppPanel while keeping VoIP audio/mic untouched.
 *  4. Uses safe minimal hooks for Exteragram so its built-in Plugin Engine never triggers Safe Mode.
 */
public final class BridgeHook implements IXposedHookLoadPackage {
  private static final String TAG = "FluxCallsBridge";
  private static final String FLUX_PKG = "app.flux.phone";
  private static final String FLUX_APP_PANEL = "app.flux.phone.AppPanel";
  private static final long REDIRECT_COOLDOWN_MS = 2200L;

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

  private static long lastRedirectMs = 0L;
  private static final Handler MAIN = new Handler(Looper.getMainLooper());

  @Override
  public void handleLoadPackage(final XC_LoadPackage.LoadPackageParam lpparam) {
    if (lpparam == null || lpparam.packageName == null || !TARGETS.contains(lpparam.packageName)) {
      return;
    }

    final String pkg = lpparam.packageName;
    final boolean isExteragram = "com.exteragram.messenger".equals(pkg);
    XposedBridge.log(TAG + ": attached to " + pkg + (isExteragram ? " (safe plugin mode)" : ""));

    // 1. Suppress full-screen incoming call intents while preserving notification + actions.
    try {
      XposedHelpers.findAndHookMethod(
          Notification.Builder.class,
          "setFullScreenIntent",
          PendingIntent.class,
          boolean.class,
          new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
              try {
                if (param.args != null && param.args.length >= 2 && param.args[0] != null) {
                  param.args[0] = null;
                  param.args[1] = Boolean.FALSE;
                  XposedBridge.log(TAG + ": suppressed fullScreenIntent in " + pkg);
                }
              } catch (Throwable ignored) {
              }
            }
          });
    } catch (Throwable t) {
      XposedBridge.log(TAG + ": failed hooking setFullScreenIntent in " + pkg + ": " + t);
    }

    // 2. Downgrade call notifications even when screen is unlocked (keeps actions for Flux Phone).
    XC_MethodHook notifyHook =
        new XC_MethodHook() {
          @Override
          protected void beforeHookedMethod(MethodHookParam param) {
            try {
              if (param.args == null) return;
              Notification n = null;
              for (int i = 0; i < param.args.length; i++) {
                if (param.args[i] instanceof Notification) {
                  n = (Notification) param.args[i];
                  break;
                }
              }
              if (n == null || !isCallNotification(n)) return;

              n.fullScreenIntent = null;
              n.priority = Notification.PRIORITY_MIN;
              n.defaults = 0;
              n.sound = null;
              n.vibrate = null;
              n.flags &= ~(Notification.FLAG_INSISTENT | 0x80);
              XposedBridge.log(TAG + ": silenced/downgraded call notification in " + pkg);
            } catch (Throwable ignored) {
            }
          }
        };

    try {
      XposedHelpers.findAndHookMethod(
          NotificationManager.class,
          "notify",
          String.class,
          int.class,
          Notification.class,
          notifyHook);
    } catch (Throwable t) {
      XposedBridge.log(TAG + ": failed hooking notify(tag,id,n) in " + pkg + ": " + t);
    }
    try {
      XposedHelpers.findAndHookMethod(
          NotificationManager.class, "notify", int.class, Notification.class, notifyHook);
    } catch (Throwable t) {
      XposedBridge.log(TAG + ": failed hooking notify(id,n) in " + pkg + ": " + t);
    }

    // Exteragram runs its own Python/Plugin engine that triggers Safe Mode if global
    // Activity/ContextWrapper/Connection hooks are injected. Keep Exteragram on the safe hooks above.
    if (isExteragram) {
      return;
    }

    // 3. Suppress self-managed Telecom incoming call UI triggers (keeps audio/mic untouched).
    try {
      XposedHelpers.findAndHookMethod(
          Connection.class,
          "onShowIncomingCallUi",
          new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
              try {
                param.setResult(null);
                XposedBridge.log(TAG + ": suppressed Connection.onShowIncomingCallUi in " + pkg);
              } catch (Throwable ignored) {
              }
            }
          });
    } catch (Throwable t) {
      XposedBridge.log(TAG + ": failed hooking onShowIncomingCallUi in " + pkg + ": " + t);
    }

    // 4. Redirect to Flux Phone when any call Activity is launched (including from inside chats).
    XC_MethodHook startHook =
        new XC_MethodHook() {
          @Override
          protected void afterHookedMethod(MethodHookParam param) {
            try {
              if (!(param.thisObject instanceof Context)) return;
              if (param.args == null || param.args.length == 0 || !(param.args[0] instanceof Intent)) {
                return;
              }
              Intent intent = (Intent) param.args[0];
              if (!isCallActivityIntent(intent)) return;
              scheduleRedirect(((Context) param.thisObject).getApplicationContext(), pkg);
            } catch (Throwable ignored) {
            }
          }
        };

    try {
      XposedHelpers.findAndHookMethod(
          ContextWrapper.class, "startActivity", Intent.class, startHook);
    } catch (Throwable t) {
      XposedBridge.log(TAG + ": failed hooking ContextWrapper.startActivity in " + pkg + ": " + t);
    }
    try {
      XposedHelpers.findAndHookMethod(
          Activity.class, "startActivity", Intent.class, Bundle.class, startHook);
    } catch (Throwable t) {
      XposedBridge.log(TAG + ": failed hooking Activity.startActivity in " + pkg + ": " + t);
    }
    try {
      XposedHelpers.findAndHookMethod(
          Activity.class, "startActivityForResult", Intent.class, int.class, Bundle.class, startHook);
    } catch (Throwable t) {
      XposedBridge.log(TAG + ": failed hooking startActivityForResult in " + pkg + ": " + t);
    }

    // 5. Also catch Instagram / WhatsApp / Telegram calls started via PendingIntent or in-chat fragments.
    try {
      XposedHelpers.findAndHookMethod(
          Activity.class,
          "onResume",
          new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
              try {
                if (!(param.thisObject instanceof Activity)) return;
                Activity act = (Activity) param.thisObject;
                String cls = act.getClass().getName();
                if (!isCallClassName(cls)) return;
                scheduleRedirect(act.getApplicationContext(), pkg);
              } catch (Throwable ignored) {
              }
            }
          });
    } catch (Throwable t) {
      XposedBridge.log(TAG + ": failed hooking Activity.onResume in " + pkg + ": " + t);
    }
  }

  private static void scheduleRedirect(final Context ctx, final String pkg) {
    if (ctx == null) return;
    long now = SystemClock.uptimeMillis();
    if (now - lastRedirectMs < REDIRECT_COOLDOWN_MS) return;
    lastRedirectMs = now;
    MAIN.postDelayed(() -> redirectToFluxPhone(ctx, pkg), 180L);
  }

  private static boolean isCallNotification(Notification n) {
    if (Notification.CATEGORY_CALL.equals(n.category)) return true;
    if (n.fullScreenIntent != null) return true;
    if (n.extras != null) {
      if (n.extras.containsKey("android.callType")
          || n.extras.containsKey("android.callPerson")
          || n.extras.containsKey("android.answerIntent")) {
        return true;
      }
    }
    return false;
  }

  private static boolean isCallClassName(String cls) {
    if (cls == null) return false;
    String lower = cls.toLowerCase(Locale.ROOT);
    return lower.contains("voipactivity")
        || lower.contains("callactivity")
        || lower.contains("rtccallactivity")
        || lower.contains("rtccallintenthandleractivity")
        || lower.contains("igcallactivity")
        || lower.contains("groupcallactivity")
        || (lower.contains(".rtc.") && lower.contains("call"));
  }

  private static boolean isCallActivityIntent(Intent intent) {
    if (intent == null) return false;
    ComponentName cn = intent.getComponent();
    if (cn != null && isCallClassName(cn.getClassName())) return true;
    String action = intent.getAction();
    if (action != null) {
      String la = action.toLowerCase(Locale.ROOT);
      if (la.contains("rtc_call") || la.contains("voip_call") || la.contains("call_activity")) {
        return true;
      }
    }
    return false;
  }

  private static void redirectToFluxPhone(Context ctx, String sourcePkg) {
    try {
      Intent flux = new Intent();
      flux.setComponent(new ComponentName(FLUX_PKG, FLUX_APP_PANEL));
      flux.putExtra("source_pkg", sourcePkg);
      flux.addFlags(
          Intent.FLAG_ACTIVITY_NEW_TASK
              | Intent.FLAG_ACTIVITY_SINGLE_TOP
              | Intent.FLAG_ACTIVITY_CLEAR_TOP);
      ctx.startActivity(flux);
      XposedBridge.log(TAG + ": redirected call from " + sourcePkg + " to Flux Phone");
    } catch (Throwable t) {
      XposedBridge.log(TAG + ": redirect failed: " + t);
    }
  }
}
