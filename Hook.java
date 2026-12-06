package com.example.rdump;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;

public class Hook implements IXposedHookLoadPackage {
    static final String PKG = "com.reddit.frontpage";
    static final Object LOCK = new Object();
    static volatile Context ctx;
    static volatile boolean activityLogged = false;

    public void handleLoadPackage(final XC_LoadPackage.LoadPackageParam lp) {
        if (!PKG.equals(lp.packageName)) return;
        XposedBridge.log("RDump: loaded in " + lp.processName);
        out("diag.txt", "handleLoadPackage process=" + lp.processName + "\n");

        try {
            XposedHelpers.findAndHookMethod(Application.class, "attach", Context.class,
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam p) {
                            ctx = (Context) p.args[0];
                            out("diag.txt", "Application.attach OK\n");
                            checkClasses(lp.classLoader);
                        }
                    });
        } catch (Throwable t) {
            XposedBridge.log("RDump attach FAIL " + t);
        }

        try {
            XposedHelpers.findAndHookMethod(Activity.class, "onResume", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    if (activityLogged) return;
                    activityLogged = true;
                    out("diag.txt", "Activity.onResume " + p.thisObject.getClass().getName() + "\n");
                    checkClasses(lp.classLoader);
                }
            });
        } catch (Throwable t) {
            XposedBridge.log("RDump activity FAIL " + t);
        }

        hookOkHttp(lp.classLoader);
    }

    static void checkClasses(ClassLoader cl) {
        String[] names = {
                "okhttp3.internal.connection.RealCall",
                "okhttp3.RealCall",
                "okhttp3.OkHttpClient",
                "okhttp3.Response",
                "okhttp3.Request",
                "org.chromium.net.CronetEngine",
                "com.apollographql.apollo3.ApolloClient"
        };
        StringBuilder sb = new StringBuilder("classes:");
        for (String n : names) {
            sb.append(' ').append(n).append('=')
                    .append(XposedHelpers.findClassIfExists(n, cl) != null ? "YES" : "no");
        }
        out("diag.txt", sb.append('\n').toString());
    }

    static void hookOkHttp(ClassLoader cl) {
        String[] classes = {"okhttp3.internal.connection.RealCall", "okhttp3.RealCall"};
        String[] methods = {"getResponseWithInterceptorChain$okhttp", "getResponseWithInterceptorChain"};
        int hooked = 0;
        for (String cn : classes) {
            Class<?> c = XposedHelpers.findClassIfExists(cn, cl);
            if (c == null) continue;
            for (String mn : methods) {
                try {
                    XposedBridge.hookAllMethods(c, mn, new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam p) {
                            try {
                                Object res = p.getResult();
                                if (res == null) return;
                                Object req = XposedHelpers.callMethod(res, "request");
                                String url = String.valueOf(XposedHelpers.callMethod(req, "url"));
                                out("urls.txt", url + "\n");
                                if (!url.contains("gql")) return;
                                Object body = XposedHelpers.callMethod(res, "peekBody", 10L * 1024 * 1024);
                                String s = (String) XposedHelpers.callMethod(body, "string");
                                s = s.replace("\r", "").replace("\n", "");
                                out("postList.txt", "{\"url\":\"" + url.replace("\"", "%22") + "\",\"data\":" + s + "}\n");
                            } catch (Throwable t) {
                                out("diag.txt", "hook error: " + t + "\n");
                            }
                        }
                    });
                    hooked++;
                } catch (Throwable ignored) { }
            }
        }
        XposedBridge.log("RDump: okhttp hooks=" + hooked);
        out("diag.txt", "okhttp hooks=" + hooked + "\n");
    }

    static Context getCtx() {
        Context c = ctx;
        if (c != null) return c;
        try {
            return android.app.AndroidAppHelper.currentApplication();
        } catch (Throwable t) {
            return null;
        }
    }

    // Ghi vao /sdcard/postData neu duoc, khong thi vao thu muc rieng cua app
    static void out(String name, String line) {
        synchronized (LOCK) {
            try {
                File d = new File("/sdcard/postData");
                d.mkdirs();
                append(new File(d, name), line);
                return;
            } catch (Throwable ignored) { }
            try {
                Context c = getCtx();
                if (c == null) return;
                File base = c.getExternalFilesDir(null);
                if (base == null) base = c.getExternalCacheDir();
                if (base == null) return;
                File d = new File(base, "postData");
                d.mkdirs();
                append(new File(d, name), line);
            } catch (Throwable t) {
                XposedBridge.log("RDump write FAIL " + t);
            }
        }
    }

    static void append(File f, String line) throws Exception {
        try (Writer w = new OutputStreamWriter(new FileOutputStream(f, true), "UTF-8")) {
            w.write(line);
        }
    }
}
