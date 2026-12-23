package com.price.wrap;

import android.util.Base64;
import android.webkit.JavascriptInterface;

/**
 * Jembatan JavaScript ↔ Android untuk wrapper URL Daftar Harga.
 * Dipanggil dari web app sebagai window.AndroidDownloader.<method>().
 *
 * Semua aksi hanya dilayani bila halaman aktif berasal dari host aplikasi.
 */
public class WebAppBridge {

    private final MainActivity activity;

    WebAppBridge(MainActivity activity) {
        this.activity = activity;
    }

    private boolean trusted() {
        return activity.isTrustedPage();
    }

    private static byte[] decode(String base64) {
        if (base64 == null || base64.isEmpty()) return null;
        try {
            return Base64.decode(base64, Base64.DEFAULT);
        } catch (Exception e) {
            return null;
        }
    }

    private static String mimeOrDefault(String mime) {
        return (mime == null || mime.trim().isEmpty())
                ? "application/octet-stream"
                : mime;
    }

    /** Share file (PNG/PDF hasil export) ke aplikasi lain, mis. WhatsApp. */
    @JavascriptInterface
    public void shareBase64File(String base64, String filename, String mime, String title) {
        if (!trusted()) return;
        byte[] data = decode(base64);
        if (data == null) return;
        activity.shareFile(data, filename, mimeOrDefault(mime), title);
    }

    /** Simpan file (PNG/PDF hasil export) ke folder Downloads. */
    @JavascriptInterface
    public void downloadBase64File(String base64, String filename, String mime) {
        if (!trusted()) return;
        byte[] data = decode(base64);
        if (data == null) return;
        activity.requestSaveDownload(data, filename, mimeOrDefault(mime));
    }

    /** Salin teks ke clipboard (dipakai halaman kalkulator). */
    @JavascriptInterface
    public void copyToClipboard(String text) {
        if (!trusted()) return;
        activity.copyText(text == null ? "" : text);
    }

    /** Buka dialog fitur update aplikasi (coming soon). */
    @JavascriptInterface
    public void openUpdate() {
        if (!trusted()) return;
        activity.showUpdateDialog();
    }

    /** Versi aplikasi native, untuk ditampilkan di menu. */
    @JavascriptInterface
    public String getVersionName() {
        if (!trusted()) return "1.0.0";
        return activity.getVersionName();
    }
}
