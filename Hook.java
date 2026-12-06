package com.example.rdump;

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
    static final Object LOCK = new Object();
    static final String PKG = "com.reddit.frontpage";

    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lp) {
        if (!PKG.equals(lp.packageName)) return;
        try {
            Class<?> c = XposedHelpers.findClass(
                    "okhttp3.internal.connection.RealCall", lp.classLoader);
            XposedBridge.hookAllMethods(c, "getResponseWithInterceptorChain$okhttp",
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam p) {
                            try {
                                Object res = p.getResult();
                                if (res == null) return;
                                Object req = XposedHelpers.callMethod(res, "request");
                                String url = String.valueOf(XposedHelpers.callMethod(req, "url"));
                                if (!url.contains("gql")) return;
                                Object body = XposedHelpers.callMethod(res, "peekBody", 10L * 1024 * 1024);
                                String s = (String) XposedHelpers.callMethod(body, "string");
                                s = s.replace("\r", "").replace("\n", "");
                                write("{\"url\":\"" + url.replace("\"", "%22") + "\",\"data\":" + s + "}\n");
                            } catch (Throwable t) {
                                XposedBridge.log("RDump err: " + t);
                            }
                        }
                    });
            XposedBridge.log("RDump: hook OK");
        } catch (Throwable t) {
            XposedBridge.log("RDump: hook FAIL " + t);
        }
    }

    static void write(String line) {
        synchronized (LOCK) {
            // Uu tien /sdcard/postData/postList.txt
            try {
                File d = new File("/sdcard/postData");
                d.mkdirs();
                append(new File(d, "postList.txt"), line);
                return;
            } catch (Throwable ignored) { }
            // Du phong: thu muc rieng cua app (khong can quyen)
            try {
                File base = android.app.AndroidAppHelper.currentApplication().getExternalFilesDir(null);
                File d = new File(base, "postData");
                d.mkdirs();
                append(new File(d, "postList.txt"), line);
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
