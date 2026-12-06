package tap;

import android.app.AndroidAppHelper;
import android.content.Context;
import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import java.io.File;
import java.io.FileWriter;

public class Hook implements IXposedHookLoadPackage {
  public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lp) {
    if (!lp.packageName.equals("com.reddit.frontpage")) return;
    try {
      Class<?> chain = XposedHelpers.findClass(
          "okhttp3.internal.http.RealInterceptorChain", lp.classLoader);
      XposedBridge.hookAllMethods(chain, "proceed", new XC_MethodHook() {
        @Override
        protected void afterHookedMethod(MethodHookParam p) {
          try {
            if (p.args.length != 1 || p.getResult() == null) return;
            String url = String.valueOf(XposedHelpers.callMethod(p.args[0], "url"));
            if (!url.contains("gql") && !url.contains("oauth.reddit.com")) return;
            Object peek = XposedHelpers.callMethod(p.getResult(), "peekBody", 10L * 1024 * 1024);
            String body = (String) XposedHelpers.callMethod(peek, "string");
            Context ctx = AndroidAppHelper.currentApplication();
            File f = new File(ctx.getExternalFilesDir(null), "raw.jsonl");
            try (FileWriter w = new FileWriter(f, true)) {
              w.write(body.replace("\n", " ") + "\n");
            }
          } catch (Throwable t) {
            XposedBridge.log("RedditTap: " + t);
          }
        }
      });
      XposedBridge.log("RedditTap: hook OK");
    } catch (Throwable t) {
      XposedBridge.log("RedditTap: khong tim thay class: " + t);
    }
  }
}
