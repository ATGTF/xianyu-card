package com.example.xianyucard;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.os.Bundle;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

public class MainActivity extends Activity {
    private WebView webView;
    private static final int REQ_STORAGE = 1003;
    private String pendingBase64;
    private String pendingFileName;

    // 存相册桥：JS 把卡片 canvas 的 PNG base64 传过来，原生写进系统相册
    private void saveImageToGallery(final String base64, final String fileName) {
        new Thread(new Runnable() {
            @Override public void run() {
                boolean ok = false;
                String msg;
                try {
                    byte[] data = android.util.Base64.decode(base64, android.util.Base64.DEFAULT);
                    if (android.os.Build.VERSION.SDK_INT >= 29) {
                        android.content.ContentValues values = new android.content.ContentValues();
                        values.put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, fileName);
                        values.put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/png");
                        values.put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "Pictures/闲鱼拯救卡");
                        android.net.Uri uri = getContentResolver().insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
                        if (uri != null) {
                            java.io.OutputStream os = getContentResolver().openOutputStream(uri);
                            os.write(data);
                            os.flush();
                            os.close();
                            ok = true;
                            msg = "已保存到相册";
                        } else {
                            msg = "保存失败：无法创建文件";
                        }
                    } else {
                        java.io.File dir = new java.io.File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_PICTURES), "闲鱼拯救卡");
                        if (!dir.exists()) dir.mkdirs();
                        java.io.File file = new java.io.File(dir, fileName);
                        java.io.FileOutputStream fos = new java.io.FileOutputStream(file);
                        fos.write(data);
                        fos.flush();
                        fos.close();
                        sendBroadcast(new android.content.Intent(android.content.Intent.ACTION_MEDIA_SCANNER_SCAN_FILE, android.net.Uri.fromFile(file)));
                        ok = true;
                        msg = "已保存到相册";
                    }
                } catch (Exception e) {
                    msg = "保存失败：" + e.getMessage();
                }
                final boolean fOk = ok;
                final String fMsg = msg;
                webView.post(new Runnable() {
                    @Override public void run() {
                        webView.evaluateJavascript("window.__onGallerySaved && window.__onGallerySaved(" + fOk + ", " + org.json.JSONObject.quote(fMsg) + ")", null);
                    }
                });
            }
        }).start();
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        webView = new WebView(this);
        webView.addJavascriptInterface(new Object() {
            @android.webkit.JavascriptInterface
            public void saveImage(final String base64, final String fileName) {
                // 安卓 9 及以下存相册要存储权限，没给就先申请，通过后再补存
                if (android.os.Build.VERSION.SDK_INT < 29 &&
                        checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    pendingBase64 = base64;
                    pendingFileName = fileName;
                    requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_STORAGE);
                    return;
                }
                saveImageToGallery(base64, fileName);
            }
        }, "AndroidGallery");
        // 文本存储桥：localStorage 写盘是异步的，划掉后台可能丢最新修改；
        // 改走 SharedPreferences，save() 用 commit() 立即写盘，杀进程也不丢
        webView.addJavascriptInterface(new Object() {
            @android.webkit.JavascriptInterface
            public String load() {
                try {
                    android.content.SharedPreferences prefs = getSharedPreferences("xianyu_card", MODE_PRIVATE);
                    if (!prefs.contains("top") && !prefs.contains("bottom") && !prefs.contains("colors")) return null;
                    org.json.JSONObject obj = new org.json.JSONObject();
                    obj.put("top", prefs.getString("top", ""));
                    obj.put("bottom", prefs.getString("bottom", ""));
                    obj.put("topEdited", prefs.getBoolean("topEdited", false));
                    obj.put("randomOn", prefs.getBoolean("randomOn", false));
                    String colors = prefs.getString("colors", null);
                    if (colors != null) obj.put("colors", new org.json.JSONObject(colors));
                    return obj.toString();
                } catch (Exception e) {
                    return null;
                }
            }

            @android.webkit.JavascriptInterface
            public void save(String top, String bottom, String colors, boolean topEdited, boolean randomOn) {
                try {
                    android.content.SharedPreferences.Editor ed = getSharedPreferences("xianyu_card", MODE_PRIVATE).edit();
                    ed.putString("top", top == null ? "" : top);
                    ed.putString("bottom", bottom == null ? "" : bottom);
                    ed.putBoolean("topEdited", topEdited);
                    ed.putBoolean("randomOn", randomOn);
                    if (colors != null) ed.putString("colors", colors);
                    ed.commit();
                } catch (Exception ignored) {}
            }
        }, "XianyuStore");
        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setUseWideViewPort(true);
        s.setTextZoom(100);
        s.setSupportZoom(false);
        webView.setWebViewClient(new WebViewClient());
        // 状态栏跟背景一致（借用 AI 聚合聊群的底色 #1a1a2e），图标用浅色
        try {
            getWindow().setStatusBarColor(android.graphics.Color.parseColor("#1a1a2e"));
            getWindow().getDecorView().setSystemUiVisibility(0);
        } catch (Exception ignored) {}
        setContentView(webView);
        webView.loadUrl("file:///android_asset/xianyu-card.html");
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_STORAGE && pendingBase64 != null) {
            if (grantResults.length > 0 && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                saveImageToGallery(pendingBase64, pendingFileName);
            } else {
                webView.post(new Runnable() {
                    @Override public void run() {
                        webView.evaluateJavascript("window.__onGallerySaved && window.__onGallerySaved(false, " + org.json.JSONObject.quote("保存失败：未授予存储权限") + ")", null);
                    }
                });
            }
            pendingBase64 = null;
            pendingFileName = null;
        }
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        if (webView != null) webView.destroy();
        super.onDestroy();
    }
}
