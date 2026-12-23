package com.price.wrap;

import android.Manifest;
import android.animation.Animator;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Wrapper URL native untuk Daftar Harga (https://daftar-hargaa.pages.dev).
 *
 * WebView memuat situs langsung dari URL (tanpa aset lokal), dengan jembatan
 * JavaScript "AndroidDownloader" untuk simpan file, share WhatsApp,
 * clipboard, tombol back, dan update aplikasi (coming soon).
 */
public class MainActivity extends Activity {

    static final String APP_HOST = "daftar-hargaa.pages.dev";
    static final String START_URL = "https://" + APP_HOST;

    private static final int REQ_WRITE_STORAGE = 1001;

    /* Sumber update: GitHub Releases repo harga. */
    private static final String REPO_SLUG = "syd2045/price-list";
    private static final String RELEASES_PAGE = "https://github.com/" + REPO_SLUG + "/releases";
    private static final String LATEST_RELEASE_API =
            "https://api.github.com/repos/" + REPO_SLUG + "/releases/latest";

    private WebView webView;
    private ProgressBar progressBar;
    private WebAppBridge bridge;
    private String shellJs = "";
    /** URL terakhir, di-cache dari UI thread agar aman dibaca thread bridge. */
    private volatile String currentUrl = START_URL;

    /* Splash native saat pertama membuka / memuat ulang. */
    private FrameLayout rootLayout;
    private View splashView;
    private long splashShownAt;
    private final List<Animator> splashAnimators = new ArrayList<>();

    private static final class PendingDownload {
        final byte[] data;
        final String filename;
        final String mime;

        PendingDownload(byte[] data, String filename, String mime) {
            this.data = data;
            this.filename = filename;
            this.mime = mime;
        }
    }

    private PendingDownload pendingDownload;

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /* ─────────────────────────── SPLASH ─────────────────────────── */

    private void showSplash() {
        if (rootLayout == null || splashView != null) return;
        View splash = createSplashView();
        splashView = splash;
        rootLayout.addView(splash, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        splashShownAt = SystemClock.elapsedRealtime();
    }

    private void hideSplash() {
        final View splash = splashView;
        if (splash == null) return;
        splashView = null;

        long elapsed = SystemClock.elapsedRealtime() - splashShownAt;
        // Tahan sebentar agar tidak kedip, tapi jangan bikin terasa lambat.
        long delay = Math.max(0, 350 - elapsed);
        splash.postDelayed(() -> splash.animate()
                .alpha(0f)
                .setDuration(380)
                .withEndAction(() -> {
                    for (Animator animator : splashAnimators) animator.cancel();
                    splashAnimators.clear();
                    if (rootLayout != null) rootLayout.removeView(splash);
                })
                .start(), delay);
    }

    /** Splash branded: gradient aurora, blob dekoratif, logo, dan dot animasi. */
    private View createSplashView() {
        FrameLayout container = new FrameLayout(this);
        container.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0xFFDCE3F2, 0xFFE9D5FF, 0xFFFCE7F3, 0xFFCFFAFE}));
        container.setClickable(true); // tahan sentuhan selama splash tampil

        addBlob(container, 230, 0xFF6366F1, 0.20f, Gravity.TOP | Gravity.END, 70, -80);
        addBlob(container, 170, 0xFFEC4899, 0.16f, Gravity.BOTTOM | Gravity.START, -50, 40);
        addBlob(container, 120, 0xFF06B6D4, 0.18f, Gravity.BOTTOM | Gravity.END, -20, -110);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        FrameLayout.LayoutParams contentParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        contentParams.gravity = Gravity.CENTER;
        contentParams.leftMargin = dp(28);
        contentParams.rightMargin = dp(28);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(0xD9FFFFFF);
        cardBg.setCornerRadius(dp(30));
        cardBg.setStroke(dp(1), 0x80FFFFFF);
        card.setBackground(cardBg);
        card.setPadding(dp(30), dp(30), dp(30), dp(26));
        card.setElevation(dp(10));

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.mipmap.ic_launcher);
        card.addView(logo, new LinearLayout.LayoutParams(dp(88), dp(88)));

        TextView title = new TextView(this);
        title.setText("Daftar Harga");
        title.setTextSize(25);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(0xFF1B2340);
        title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleParams.topMargin = dp(14);
        card.addView(title, titleParams);

        TextView subtitle = new TextView(this);
        subtitle.setText("Inventory WebApp");
        subtitle.setTextSize(13);
        subtitle.setTextColor(0xFF6B7494);
        subtitle.setGravity(Gravity.CENTER);
        card.addView(subtitle, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout dots = new LinearLayout(this);
        dots.setOrientation(LinearLayout.HORIZONTAL);
        dots.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams dotsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dotsParams.topMargin = dp(20);
        for (int i = 0; i < 3; i++) {
            View dot = new View(this);
            GradientDrawable dotBg = new GradientDrawable();
            dotBg.setShape(GradientDrawable.OVAL);
            dotBg.setColor(0xFF4F46E5);
            dot.setBackground(dotBg);
            LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(dp(8), dp(8));
            dotParams.setMargins(dp(4), 0, dp(4), 0);
            dots.addView(dot, dotParams);
            pulseDot(dot, i);
        }
        card.addView(dots, dotsParams);

        TextView hint = new TextView(this);
        hint.setText("Menyiapkan data harga…");
        hint.setTextSize(11);
        hint.setLetterSpacing(0.03f);
        hint.setTextColor(0xFF8A93B5);
        hint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hintParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hintParams.topMargin = dp(10);
        card.addView(hint, hintParams);

        content.addView(card, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        container.addView(content, contentParams);
        return container;
    }

    private void addBlob(FrameLayout parent, int sizeDp, int color, float alpha,
                         int gravity, int dx, int dy) {
        View blob = new View(this);
        GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.OVAL);
        shape.setColor(color);
        blob.setBackground(shape);
        blob.setAlpha(alpha);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(dp(sizeDp), dp(sizeDp));
        params.gravity = gravity;
        parent.addView(blob, params);
        blob.setTranslationX(dp(dx));
        blob.setTranslationY(dp(dy));
    }

    private void pulseDot(View dot, int index) {
        ObjectAnimator animator = ObjectAnimator.ofPropertyValuesHolder(
                dot,
                PropertyValuesHolder.ofFloat(View.ALPHA, 1f, 0.3f),
                PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 0.65f),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 0.65f)
        );
        animator.setDuration(650 + index * 170L);
        animator.setRepeatCount(ObjectAnimator.INFINITE);
        animator.setRepeatMode(ObjectAnimator.REVERSE);
        animator.setInterpolator(new AccelerateDecelerateInterpolator());
        animator.start();
        splashAnimators.add(animator);
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        FrameLayout root = new FrameLayout(this);
        rootLayout = root;
        webView = new WebView(this);
        root.addView(webView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        FrameLayout.LayoutParams progressParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(3));
        progressParams.gravity = Gravity.TOP;
        root.addView(progressBar, progressParams);

        setContentView(root);
        showSplash();

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setMediaPlaybackRequiresUserGesture(true);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);

        if ((getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            WebView.setWebContentsDebuggingEnabled(true);
        }

        shellJs = readAssetText("shell.js");

        bridge = new WebAppBridge(this);
        webView.addJavascriptInterface(bridge, "AndroidDownloader");

        webView.setWebViewClient(new AppWebViewClient());
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                progressBar.setProgress(newProgress);
                progressBar.setVisibility(newProgress >= 100 ? ProgressBar.GONE : ProgressBar.VISIBLE);
            }
        });

        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState);
        } else {
            webView.loadUrl(START_URL);
        }
    }

    /* ─────────────────────────── WEBVIEW CLIENT ─────────────────────────── */

    /** Patch early: paksa fetch API harga melewati cache WebView. */
    private static final String EARLY_PRICE_PATCH =
            "(function(){if(window.__androidPriceFetchPatched)return;window.__androidPriceFetchPatched=true;" +
            "try{var _f=window.fetch.bind(window);window.fetch=function(i,n){" +
            "try{var u=typeof i==='string'?i:(i&&i.url)||'';" +
            "if(/gold-api\\.com|open\\.er-api\\.com|coingecko\\.com|pax-gold|exchangerate/i.test(u)){" +
            "var o=Object.assign({},n||{});o.cache='no-store';return _f(i,o);}}catch(e){}return _f(i,n);};}catch(e){}})();";

    private final class AppWebViewClient extends WebViewClient {

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            Uri uri = request.getUrl();
            if (uri == null) return true;
            if (APP_HOST.equals(uri.getHost())) return false;

            String scheme = uri.getScheme();
            if ("http".equals(scheme) || "https".equals(scheme)) {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, uri));
                } catch (Exception ignored) { }
            }
            return true;
        }

        @Override
        public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
            super.onPageStarted(view, url, favicon);
            currentUrl = url;
            // Injeksi sedini mungkin agar request harga pertama tidak kena cache.
            if (isTrustedUrl(url)) {
                view.evaluateJavascript(EARLY_PRICE_PATCH, null);
            }
        }

        @Override
        public android.webkit.WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
            Uri uri = request.getUrl();
            if (uri != null && isPriceApiHost(uri.getHost())
                    && "GET".equalsIgnoreCase(request.getMethod())) {
                android.webkit.WebResourceResponse fresh = fetchNoCache(request);
                if (fresh != null) return fresh;
            }
            return super.shouldInterceptRequest(view, request);
        }

        @Override
        public void onPageCommitVisible(WebView view, String url) {
            super.onPageCommitVisible(view, url);
            hideSplash();
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            super.onPageFinished(view, url);
            currentUrl = url;
            hideSplash();
            if (!shellJs.isEmpty() && isTrustedUrl(url)) {
                view.evaluateJavascript(shellJs, null);
            }
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
            super.onReceivedError(view, request, error);
            if (request.isForMainFrame()) {
                hideSplash();
                progressBar.setVisibility(ProgressBar.GONE);
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle("Gagal memuat halaman")
                        .setMessage("Periksa koneksi internet Anda lalu coba lagi.")
                        .setPositiveButton("Coba Lagi", (dialog, which) -> {
                            showSplash();
                            webView.reload();
                        })
                        .setNegativeButton("Tutup", null)
                        .show();
            }
        }
    }

    /** Hanya halaman dari host aplikasi yang boleh memakai jembatan native. */
    boolean isTrustedPage() {
        String url = currentUrl;
        if (url == null) return false;
        return isTrustedUrl(url);
    }

    private static boolean isTrustedUrl(String url) {
        try {
            Uri uri = Uri.parse(url);
            return APP_HOST.equals(uri.getHost());
        } catch (Exception e) {
            return false;
        }
    }

    /** Host API harga yang harus selalu fresh (bukan cache WebView). */
    private static boolean isPriceApiHost(String host) {
        if (host == null) return false;
        String h = host.toLowerCase();
        return h.equals("api.gold-api.com")
                || h.equals("open.er-api.com")
                || h.equals("api.coingecko.com")
                || h.equals("www.coingecko.com")
                || h.endsWith(".coingecko.com");
    }

    /**
     * Ambil ulang request API harga tanpa cache agar nilai selalu sinkron
     * dengan web asli. Mengembalikan null bila gagal (fallback ke default).
     */
    private android.webkit.WebResourceResponse fetchNoCache(WebResourceRequest request) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(request.getUrl().toString()).openConnection();
            connection.setInstanceFollowRedirects(true);
            connection.setConnectTimeout(10_000);
            connection.setReadTimeout(15_000);
            connection.setUseCaches(false);
            connection.setRequestProperty("Cache-Control", "no-cache, no-store, max-age=0");
            connection.setRequestProperty("Pragma", "no-cache");
            for (java.util.Map.Entry<String, String> header : request.getRequestHeaders().entrySet()) {
                String key = header.getKey();
                if (key == null) continue;
                String lower = key.toLowerCase();
                // Jangan forward header hop-by-hop / encoding yang bisa bikin body tak cocok.
                if ("if-none-match".equals(lower) || "if-modified-since".equals(lower)
                        || "cache-control".equals(lower) || "pragma".equals(lower)
                        || "accept-encoding".equals(lower) || "host".equals(lower)) continue;
                connection.setRequestProperty(key, header.getValue());
            }

            int code = connection.getResponseCode();
            String reason = connection.getResponseMessage();
            if (reason == null || reason.isEmpty()) reason = code >= 400 ? "Error" : "OK";
            String mime = connection.getContentType();
            String encoding = connection.getContentEncoding();
            if (mime != null && mime.contains(";")) {
                String[] parts = mime.split(";", 2);
                mime = parts[0].trim();
                if ((encoding == null || encoding.isEmpty()) && parts.length > 1) {
                    String lower = parts[1].toLowerCase();
                    int idx = lower.indexOf("charset=");
                    if (idx >= 0) {
                        encoding = parts[1].substring(idx + 8).trim().replace("\"", "");
                    }
                }
            }
            if (mime == null || mime.isEmpty()) mime = "application/json";
            if (encoding == null || encoding.isEmpty()) encoding = "UTF-8";

            java.io.InputStream body = (code >= 400 ? connection.getErrorStream() : connection.getInputStream());
            if (body == null) body = new java.io.ByteArrayInputStream(new byte[0]);
            java.util.Map<String, String> headers = new java.util.HashMap<>();
            for (java.util.Map.Entry<String, java.util.List<String>> entry : connection.getHeaderFields().entrySet()) {
                if (entry.getKey() == null || entry.getValue() == null || entry.getValue().isEmpty()) continue;
                String lower = entry.getKey().toLowerCase();
                if ("content-encoding".equals(lower) || "transfer-encoding".equals(lower)
                        || "content-length".equals(lower) || "connection".equals(lower)) continue;
                headers.put(entry.getKey(), entry.getValue().get(0));
            }
            headers.put("Cache-Control", "no-store");

            return new android.webkit.WebResourceResponse(mime, encoding, code, reason, headers, body);
        } catch (Exception e) {
            if (connection != null) connection.disconnect();
            return null;
        }
    }

    private String readAssetText(String name) {
        try (InputStream is = getAssets().open(name)) {
            byte[] buf = new byte[8192];
            StringBuilder sb = new StringBuilder();
            int n;
            while ((n = is.read(buf)) > 0) {
                sb.append(new String(buf, 0, n, StandardCharsets.UTF_8));
            }
            return sb.toString();
        } catch (IOException e) {
            return "";
        }
    }

    /* ─────────────────────────── BACK HANDLING ─────────────────────────── */

    @Override
    public void onBackPressed() {
        if (webView == null) {
            super.onBackPressed();
            return;
        }
        webView.evaluateJavascript(
                "(function(){try{return window.__nativeBack?window.__nativeBack():'exit';}catch(e){return 'exit';}})()",
                value -> {
                    String result = value == null ? "" : value.replace("\"", "");
                    if ("back".equals(result)) return;
                    if (webView.canGoBack()) {
                        webView.goBack();
                    } else {
                        finish();
                    }
                });
    }

    /* ─────────────────────────── NATIVE ACTIONS ─────────────────────────── */

    /** Simpan file hasil export ke folder Downloads (dipanggil dari bridge). */
    void requestSaveDownload(final byte[] data, final String filename, final String mime) {
        if (data == null) return;
        runOnUiThread(() -> {
            if (Build.VERSION.SDK_INT >= 29
                    || checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        == PackageManager.PERMISSION_GRANTED) {
                saveDownload(data, filename, mime);
            } else {
                pendingDownload = new PendingDownload(data, filename, mime);
                requestPermissions(
                        new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE},
                        REQ_WRITE_STORAGE);
            }
        });
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_WRITE_STORAGE) return;
        PendingDownload pending = pendingDownload;
        pendingDownload = null;
        if (pending == null) return;
        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            saveDownload(pending.data, pending.filename, pending.mime);
        } else {
            Toast.makeText(this, "Izin penyimpanan ditolak", Toast.LENGTH_SHORT).show();
        }
    }

    private void saveDownload(final byte[] data, final String filename, final String mime) {
        new Thread(() -> {
            String message;
            try {
                if (Build.VERSION.SDK_INT >= 29) {
                    ContentValues values = new ContentValues();
                    values.put(MediaStore.Downloads.DISPLAY_NAME, filename);
                    values.put(MediaStore.Downloads.MIME_TYPE, mime);
                    values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                    values.put(MediaStore.Downloads.IS_PENDING, 1);

                    ContentResolver resolver = getContentResolver();
                    Uri item = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                    if (item == null) throw new IOException("Gagal membuat file di Downloads");

                    try (OutputStream os = resolver.openOutputStream(item)) {
                        if (os == null) throw new IOException("Gagal membuka file");
                        os.write(data);
                    }

                    values.clear();
                    values.put(MediaStore.Downloads.IS_PENDING, 0);
                    resolver.update(item, values, null, null);
                    message = "File disimpan: Download/" + filename;
                } else {
                    File dir = Environment.getExternalStoragePublicDirectory(
                            Environment.DIRECTORY_DOWNLOADS);
                    if (!dir.exists() && !dir.mkdirs()) {
                        throw new IOException("Folder Downloads tidak bisa dibuat");
                    }
                    File out = uniqueFile(dir, filename);
                    try (FileOutputStream fos = new FileOutputStream(out)) {
                        fos.write(data);
                    }
                    message = "File disimpan: " + out.getAbsolutePath();
                }
            } catch (Exception e) {
                message = "Gagal menyimpan file: " + e.getMessage();
            }
            final String msg = message;
            runOnUiThread(() -> Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show());
        }).start();
    }

    private static File uniqueFile(File dir, String filename) {
        File file = new File(dir, filename);
        if (!file.exists()) return file;
        String base = filename;
        String ext = "";
        int dot = filename.lastIndexOf('.');
        if (dot > 0) {
            base = filename.substring(0, dot);
            ext = filename.substring(dot);
        }
        int i = 1;
        while (file.exists()) {
            file = new File(dir, base + "-" + i + ext);
            i++;
        }
        return file;
    }

    /** Bagikan file (PNG/PDF) lewat chooser Android, mis. ke WhatsApp. */
    void shareFile(final byte[] data, final String filename, final String mime, final String title) {
        if (data == null) return;
        new Thread(() -> {
            try {
                File dir = new File(getCacheDir(), "shared");
                if (!dir.exists() && !dir.mkdirs()) throw new IOException("Cache tidak bisa dibuat");
                File file = new File(dir, sanitizeFilename(filename));
                try (FileOutputStream fos = new FileOutputStream(file)) {
                    fos.write(data);
                }
                Uri uri = FileProvider.getUriForFile(
                        MainActivity.this,
                        getPackageName() + ".fileprovider",
                        file);

                Intent send = new Intent(Intent.ACTION_SEND);
                send.setType(mime == null || mime.isEmpty() ? "application/octet-stream" : mime);
                send.putExtra(Intent.EXTRA_STREAM, uri);
                send.setClipData(ClipData.newRawUri("", uri));
                if (title != null && !title.isEmpty()) {
                    send.putExtra(Intent.EXTRA_TITLE, title);
                    send.putExtra(Intent.EXTRA_TEXT, title);
                }
                send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

                Intent chooser = Intent.createChooser(send, title == null || title.isEmpty()
                        ? "Bagikan file" : title);
                chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                final byte[] fallbackData = data;
                final String fallbackName = filename;
                final String fallbackMime = mime;
                runOnUiThread(() -> {
                    try {
                        startActivity(chooser);
                    } catch (Exception e) {
                        // Tidak ada app penerima: simpan saja ke Downloads.
                        saveDownload(fallbackData, fallbackName, fallbackMime);
                        Toast.makeText(MainActivity.this,
                                "Share gagal, file disimpan ke Downloads",
                                Toast.LENGTH_SHORT).show();
                    }
                });
            } catch (Exception e) {
                final String msg = "Gagal membagikan file: " + e.getMessage();
                runOnUiThread(() -> Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    private static String sanitizeFilename(String name) {
        String clean = name == null ? "file" : name.replaceAll("[\\\\/:*?\"<>|]", "_");
        if (clean.trim().isEmpty()) clean = "file";
        return clean;
    }

    void copyText(final String text) {
        runOnUiThread(() -> {
            try {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("Daftar Harga", text));
                    Toast.makeText(this, "Teks disalin", Toast.LENGTH_SHORT).show();
                }
            } catch (Exception ignored) { }
        });
    }

    /** Cek update dari GitHub Release tag repo price-list. */
    void showUpdateDialog() {
        final AlertDialog checking = new AlertDialog.Builder(this)
                .setTitle("Update Aplikasi")
                .setMessage("Memeriksa versi terbaru…")
                .setNegativeButton("Tutup", null)
                .create();
        checking.show();

        new Thread(() -> {
            try {
                JSONObject release = fetchJson(LATEST_RELEASE_API);
                final String tag = release.optString("tag_name", "");
                final String notes = release.optString("body", "");
                final String pageUrl = release.optString("html_url", RELEASES_PAGE);

                String apkUrl = null;
                JSONArray assets = release.optJSONArray("assets");
                if (assets != null) {
                    for (int i = 0; i < assets.length(); i++) {
                        JSONObject asset = assets.optJSONObject(i);
                        if (asset == null) continue;
                        String assetName = asset.optString("name", "");
                        if (assetName.toLowerCase().endsWith(".apk")) {
                            apkUrl = asset.optString("browser_download_url", null);
                            break;
                        }
                    }
                }
                final String downloadUrl = apkUrl;
                final boolean newer = compareVersions(tag, getVersionName()) > 0;

                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    checking.dismiss();
                    if (!newer) {
                        new AlertDialog.Builder(this)
                                .setTitle("Update Aplikasi")
                                .setMessage("Aplikasi sudah versi terbaru (" + getVersionName() + ").")
                                .setPositiveButton("OK", null)
                                .show();
                        return;
                    }
                    String message = (notes.isEmpty() ? "Versi baru tersedia." : notes)
                            + "\n\nVersi terpasang: " + getVersionName()
                            + "\nVersi terbaru: " + tag;
                    new AlertDialog.Builder(this)
                            .setTitle("Update tersedia: " + tag)
                            .setMessage(message)
                            .setPositiveButton(
                                    downloadUrl != null ? "Unduh & Pasang" : "Buka GitHub",
                                    (dialog, which) -> {
                                        if (downloadUrl != null) {
                                            downloadAndInstallUpdate(downloadUrl, tag);
                                        } else {
                                            openUrl(pageUrl);
                                        }
                                    })
                            .setNeutralButton("Halaman Release", (dialog, which) -> openUrl(pageUrl))
                            .setNegativeButton("Nanti", null)
                            .show();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    checking.dismiss();
                    new AlertDialog.Builder(this)
                            .setTitle("Gagal Cek Update")
                            .setMessage("Tidak bisa menghubungi GitHub Releases."
                                    + (e.getMessage() == null ? "" : "\n" + e.getMessage()))
                            .setPositiveButton("Buka GitHub", (dialog, which) -> openUrl(RELEASES_PAGE))
                            .setNegativeButton("Tutup", null)
                            .show();
                });
            }
        }).start();
    }

    private JSONObject fetchJson(String url) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(15_000);
        connection.setReadTimeout(15_000);
        connection.setRequestProperty("Accept", "application/vnd.github+json");
        connection.setRequestProperty("User-Agent", "DaftarHarga-Android");
        try {
            int code = connection.getResponseCode();
            if (code != 200) throw new IOException("HTTP " + code);
            StringBuilder sb = new StringBuilder();
            try (InputStream in = connection.getInputStream()) {
                byte[] buffer = new byte[8192];
                int n;
                while ((n = in.read(buffer)) > 0) {
                    sb.append(new String(buffer, 0, n, StandardCharsets.UTF_8));
                }
            }
            return new JSONObject(sb.toString());
        } finally {
            connection.disconnect();
        }
    }

    private static int compareVersions(String a, String b) {
        int[] pa = versionParts(a);
        int[] pb = versionParts(b);
        for (int i = 0; i < pa.length; i++) {
            if (pa[i] != pb[i]) return Integer.compare(pa[i], pb[i]);
        }
        return 0;
    }

    private static int[] versionParts(String version) {
        int[] parts = new int[]{0, 0, 0};
        try {
            String clean = version == null ? "" : version.replaceAll("[^0-9.]", "");
            String[] split = clean.split("\\.");
            for (int i = 0; i < parts.length && i < split.length; i++) {
                if (!split[i].isEmpty()) parts[i] = Integer.parseInt(split[i]);
            }
        } catch (Exception ignored) { }
        return parts;
    }

    private void downloadAndInstallUpdate(String url, String tag) {
        final ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        FrameLayout holder = new FrameLayout(this);
        int pad = dp(20);
        holder.setPadding(pad, pad, pad, pad);
        holder.addView(bar, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Mengunduh update…")
                .setView(holder)
                .setCancelable(false)
                .create();
        dialog.show();

        new Thread(() -> {
            try {
                HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
                connection.setInstanceFollowRedirects(true);
                connection.setConnectTimeout(15_000);
                connection.setReadTimeout(30_000);
                connection.setRequestProperty("User-Agent", "DaftarHarga-Android");
                int total = connection.getContentLength();

                File dir = new File(getCacheDir(), "update");
                if (!dir.exists() && !dir.mkdirs()) throw new IOException("Folder update gagal dibuat");
                File apk = new File(dir, "daftar-harga-"
                        + tag.replaceAll("[^0-9A-Za-z._-]", "_") + ".apk");

                try (InputStream in = connection.getInputStream();
                     OutputStream out = new FileOutputStream(apk)) {
                    byte[] buffer = new byte[8192];
                    long done = 0;
                    int n;
                    while ((n = in.read(buffer)) > 0) {
                        out.write(buffer, 0, n);
                        done += n;
                        if (total > 0) {
                            final int percent = (int) (done * 100 / total);
                            runOnUiThread(() -> bar.setProgress(percent));
                        }
                    }
                }

                runOnUiThread(() -> {
                    dialog.dismiss();
                    installApk(apk);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    dialog.dismiss();
                    Toast.makeText(MainActivity.this,
                            "Gagal mengunduh update: " + e.getMessage(),
                            Toast.LENGTH_LONG).show();
                    openUrl(RELEASES_PAGE);
                });
            }
        }).start();
    }

    private void installApk(File apk) {
        if (isFinishing() || isDestroyed()) return;
        if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            Toast.makeText(this,
                    "Izinkan pemasangan aplikasi dari sumber ini terlebih dahulu",
                    Toast.LENGTH_LONG).show();
            try {
                startActivity(new Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception ignored) { }
            return;
        }
        try {
            Uri uri = FileProvider.getUriForFile(
                    this, getPackageName() + ".fileprovider", apk);
            Intent intent = new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                            | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this,
                    "Gagal membuka installer: " + e.getMessage(),
                    Toast.LENGTH_LONG).show();
            openUrl(RELEASES_PAGE);
        }
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Toast.makeText(this, "Tidak bisa membuka browser", Toast.LENGTH_SHORT).show();
        }
    }

    String getVersionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "1.0.0";
        }
    }

    /* ─────────────────────────── LIFECYCLE ─────────────────────────── */

    @Override
    protected void onPause() {
        if (webView != null) webView.onPause();
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) webView.onResume();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (webView != null) webView.saveState(outState);
    }

    @Override
    protected void onDestroy() {
        if (webView != null) {
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
}
