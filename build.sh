#!/data/data/com.termux/files/usr/bin/bash
set -e

SRC_DIR="$(cd "$(dirname "$0")" && pwd)"
WORK_DIR="$HOME/.price_wrap_build_work"
OUT_DIR="$SRC_DIR/apk_output"

# ── Keystore release (dibuat otomatis bila belum ada) ──
# PENTING: simpan file keystore ini. APK update harus memakai kunci yang sama.
KEYSTORE_DIR="$SRC_DIR/keystore"
KEYSTORE_FILE="$KEYSTORE_DIR/release.keystore"
KEY_ALIAS="pricewrap"
STORE_PASS="pricewrap2026"
KEY_PASS="pricewrap2026"
KEY_DNAME="CN=Daftar Harga URL, OU=Daftar Harga, O=Daftar Harga, L=Jakarta, ST=DKI Jakarta, C=ID"

# Opsi: jalankan "bash build.sh clean" untuk build bersih dari nol
if [ "$1" = "clean" ]; then
    echo "==> Menghapus cache build lama di $WORK_DIR..."
    rm -rf "$WORK_DIR"
fi

if [ ! -f "$KEYSTORE_FILE" ]; then
    echo "==> Membuat keystore release baru..."
    mkdir -p "$KEYSTORE_DIR"
    keytool -genkeypair -v \
        -keystore "$KEYSTORE_FILE" \
        -alias "$KEY_ALIAS" \
        -keyalg RSA -keysize 2048 -validity 10000 \
        -storepass "$STORE_PASS" -keypass "$KEY_PASS" \
        -dname "$KEY_DNAME"
fi

mkdir -p "$WORK_DIR"

echo "==> Menyinkronkan perubahan file ke $WORK_DIR..."
if command -v rsync >/dev/null 2>&1; then
    rsync -a --delete \
        --exclude='.git/' \
        --exclude='PRICE-FIX/' \
        --exclude='build/' \
        --exclude='app/build/' \
        --exclude='.gradle/' \
        --exclude='apk_output/' \
        "$SRC_DIR/" "$WORK_DIR/"
else
    # Fallback jika rsync belum terpasang (install: pkg install rsync)
    rm -rf "$WORK_DIR"
    mkdir -p "$WORK_DIR"
    ( cd "$SRC_DIR" && tar \
        --exclude='./PRICE-FIX' \
        --exclude='./apk_output' \
        --exclude='./.gradle' \
        --exclude='./build' \
        --exclude='./app/build' \
        -cf - . ) | ( cd "$WORK_DIR" && tar -xf - )
fi

cd "$WORK_DIR"
chmod +x gradlew

# Android SDK (Termux): buat local.properties bila belum ada.
if [ ! -f local.properties ] && [ -n "$ANDROID_HOME" ]; then
    echo "sdk.dir=$ANDROID_HOME" > local.properties
fi

echo "==> Menjalankan Gradle assembleRelease (Inkremental)..."
./gradlew assembleRelease --no-daemon

echo "==> Menyalin hasil APK ke $OUT_DIR..."
mkdir -p "$OUT_DIR"
find "$WORK_DIR/app/build/outputs/apk/release" -name "*.apk" \
    -exec cp -v {} "$OUT_DIR/daftar-harga-url-release.apk" \;

echo "==> Selesai! File APK tersimpan di: $OUT_DIR/daftar-harga-url-release.apk"
echo "    Keystore : $KEYSTORE_FILE (alias: $KEY_ALIAS, password: $STORE_PASS)"
