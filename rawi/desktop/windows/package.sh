#!/usr/bin/env bash
# Builds Rawi for Windows (x64) as one zip: Rawi.exe, a trimmed Java runtime for Windows, and the app jars.
# Runs on Linux. Needs: JDK 21 (jlink), mingw-w64 (x86_64-w64-mingw32-gcc and -windres), ImageMagick
# (convert), zip, curl, Python 3 with the zstandard module, and Tesseract's language files (apt packages
# tesseract-ocr-eng, -jpn, -jpn-vert, -kor, -chi-sim, -chi-sim-vert, -hin), which are copied in for text reading.
# Usage: desktop/windows/package.sh [output.zip]   (default: desktop/build/Rawi-Windows-<version>.zip)
set -euo pipefail

HERE=$(cd "$(dirname "$0")" && pwd)
ROOT=$(cd "$HERE/../.." && pwd)          # the rawi/ Gradle build
BUILD="$ROOT/desktop/build"
VERSION=$(sed -n 's/^version = "\(.*\)"$/\1/p' "$ROOT/desktop/build.gradle.kts")
OUT=${1:-$BUILD/Rawi-Windows-$VERSION.zip}

# Windows JDK with jmods (Azul Zulu build from conda-forge); cached, checked by hash.
JDK_URL=https://conda.anaconda.org/conda-forge/win-64/openjdk-21.0.9-hda6743d_0.conda
JDK_SHA256=45d3e8ecc2c8b32e4e2d0e544590c403835be233cf2f57f423157021c62c5f89
CACHE=${RAWI_WIN_CACHE:-$HOME/.cache/rawi-windows}
TESSDATA=${RAWI_TESSDATA:-/usr/share/tesseract-ocr/5/tessdata}
OCR_LANGS="eng jpn jpn_vert kor chi_sim chi_sim_vert hin"
MODULES=java.base,java.desktop,java.logging,java.net.http,java.sql,java.naming,java.management,jdk.management,java.xml,java.prefs,java.scripting,jdk.dynalink,jdk.crypto.ec,jdk.crypto.mscapi,jdk.unsupported,jdk.zipfs,jdk.charsets,jdk.localedata,jdk.accessibility

mkdir -p "$CACHE"
JDK="$CACHE/jdk-21.0.9"
if [ ! -d "$JDK/jmods" ]; then
    PKG="$CACHE/openjdk.conda"
    [ -f "$PKG" ] || curl -fL --retry 3 -o "$PKG" "$JDK_URL"
    echo "$JDK_SHA256  $PKG" | sha256sum -c -
    rm -rf "$CACHE/x" && mkdir -p "$CACHE/x"
    python3 -I - "$PKG" "$CACHE/x" <<'PY'
import io, sys, tarfile, zipfile, zstandard
pkg, dest = sys.argv[1], sys.argv[2]
with zipfile.ZipFile(pkg) as z:
    name = next(n for n in z.namelist() if n.startswith("pkg-") and n.endswith(".tar.zst"))
    with z.open(name) as f, zstandard.ZstdDecompressor().stream_reader(f) as r:
        tarfile.open(fileobj=r, mode="r|").extractall(dest, filter="data")
PY
    mv "$CACHE/x/Library/lib/jvm" "$JDK"
    rm -rf "$CACHE/x"
fi

echo "Building the app jars..."
(cd "$ROOT" && ./gradlew --max-workers=2 -q :desktop:stageWindows :desktop:stageWindowsOcr)

DIST="$BUILD/windows/Rawi"
rm -rf "$DIST" && mkdir -p "$DIST"
cp -r "$BUILD/windows/app" "$DIST/app"
cp -r "$BUILD/windows/ocr" "$DIST/ocr"
mkdir -p "$DIST/ocr/tessdata"
for lang in $OCR_LANGS; do cp "$TESSDATA/$lang.traineddata" "$DIST/ocr/tessdata/"; done

# The runtime must hold every module the app classes use; a missing one only fails on Windows, as
# NoClassDefFoundError. java.compiler (annotations) and java.instrument (a debug agent) are never loaded.
echo "Checking the runtime's modules..."
CLS="$BUILD/windows/jdeps"
rm -rf "$CLS" && mkdir -p "$CLS"
for jar in "$DIST"/app/*.jar; do (cd "$CLS" && unzip -qo "$jar"); done
rm -rf "$CLS/META-INF" && find "$CLS" -name module-info.class -delete
NEED=$(jdeps --ignore-missing-deps --print-module-deps -q "$CLS")
for m in ${NEED//,/ }; do
    case ",$MODULES,java.compiler,java.instrument," in
        *",$m,"*) ;;
        *) echo "The runtime is missing module $m: add it to MODULES"; exit 1 ;;
    esac
done
rm -rf "$CLS"

echo "Making the Java runtime..."
jlink --module-path "$JDK/jmods" --add-modules "$MODULES" \
    --strip-debug --no-header-files --no-man-pages --compress=zip-6 --output "$DIST/runtime"

echo "Making Rawi.exe..."
WORK="$BUILD/windows/launcher"
rm -rf "$WORK" && mkdir -p "$WORK"
convert "$ROOT/art/rawi-logo.png" -background none -define icon:auto-resize=256,128,64,48,32,16 "$WORK/rawi.ico"
cp "$HERE/rawi.rc" "$WORK/"
NUM=$(echo "${VERSION%%-*}.0.0.0" | cut -d. -f1-4 | tr . ,)  # Windows wants numbers only: 0.15-beta gives 0,15,0,0
x86_64-w64-mingw32-windres -DRAWI_VERSION="\\\"$VERSION\\\"" -DRAWI_VERSION_NUM="$NUM" "$WORK/rawi.rc" -O coff -o "$WORK/rawi.res"
x86_64-w64-mingw32-gcc -O2 -municode -mwindows -s -o "$DIST/Rawi.exe" "$HERE/launcher.c" "$WORK/rawi.res"

cat > "$DIST/README.txt" <<TXT
Rawi $VERSION for Windows (64-bit)

Open Rawi.exe. Keep the folder together: Rawi.exe needs the runtime and app folders next to it.
Your library and settings are saved in %APPDATA%\\Rawi.
Text reading uses Tesseract (Apache-2.0) with Leptonica (BSD-2-Clause) and tessdata_fast (Apache-2.0),
in the ocr folder.

"Windows protected your PC" / "Unknown publisher": Rawi isn't signed with a paid certificate yet.
To skip that warning, right-click the downloaded zip, choose Properties, tick Unblock, press OK,
then extract it. If you already extracted it, do the same on Rawi.exe. Or press More info > Run anyway.
TXT

rm -f "$OUT"
(cd "$BUILD/windows" && zip -qr9 "$OUT" Rawi)
echo "Done: $OUT ($(du -h "$OUT" | cut -f1))"
