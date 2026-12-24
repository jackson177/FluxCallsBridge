package de.robv.android.xposed;

public abstract class XC_MethodHook {
  public static final class MethodHookParam {
    public Object thisObject;
    public Object[] args;

    public void setResult(Object result) {}
  }

  protected void beforeHookedMethod(MethodHookParam param) throws Throwable {}

  protected void afterHookedMethod(MethodHookParam param) throws Throwable {}
}
