#!/usr/bin/env bash
# Installe tout ce dont Baymax a besoin et qui n'est pas sur Maven Central :
#   1. les jars Java de sherpa-onnx (API + bibliothèques natives) dans ~/.m2
#   2. les modèles : VAD (Silero), débruiteur (GTCRN), reconnaissance vocale (Parakeet v3),
#      voix (Supertonic 3)
#      Les deux modèles sont multilingues : français, anglais et bien d'autres.
#
# Usage : ./scripts/setup.sh
# Relancer le script est sans danger : ce qui est déjà présent est ignoré.
set -euo pipefail

SHERPA_VERSION="2.0.4"
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
MODELS_DIR="${BAYMAX_MODELS_DIR:-$ROOT/models}"
M2="${MAVEN_REPO:-$HOME/.m2/repository}"
RELEASES="https://github.com/k2-fsa/sherpa-onnx/releases/download"

case "$(uname -s)-$(uname -m)" in
  Linux-x86_64)            PLATFORM="linux-x64" ;;
  Linux-aarch64)           PLATFORM="linux-aarch64" ;;
  Darwin-arm64)            PLATFORM="osx-aarch64" ;;
  MINGW*|MSYS*|CYGWIN*)    PLATFORM="win-x64" ;;
  *) echo "Plateforme non supportée : $(uname -s)-$(uname -m)" >&2; exit 1 ;;
esac

# --- 1. Jars sherpa-onnx dans le dépôt Maven local --------------------------
install_jar() {
  local artifact="$1" url="$2"
  local dir="$M2/com/k2fsa/sherpa/onnx/$artifact/$SHERPA_VERSION"
  local jar="$dir/$artifact-$SHERPA_VERSION.jar"
  if [[ -f "$jar" ]]; then echo "✓ $artifact déjà installé"; return; fi
  echo "↓ $artifact $SHERPA_VERSION"
  mkdir -p "$dir"
  curl -fL --progress-bar -o "$jar.part" "$url" && mv "$jar.part" "$jar"
  cat > "$dir/$artifact-$SHERPA_VERSION.pom" <<EOF
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0">
  <modelVersion>4.0.0</modelVersion>
  <groupId>com.k2fsa.sherpa.onnx</groupId>
  <artifactId>$artifact</artifactId>
  <version>$SHERPA_VERSION</version>
</project>
EOF
}

install_jar "sherpa-onnx-jvm" \
  "$RELEASES/v$SHERPA_VERSION/sherpa-onnx-jvm-$SHERPA_VERSION.jar"
install_jar "sherpa-onnx-native-lib-$PLATFORM" \
  "$RELEASES/v$SHERPA_VERSION/sherpa-onnx-native-lib-$PLATFORM-$SHERPA_VERSION.jar"

# --- 2. Modèles ---------------------------------------------------------------
mkdir -p "$MODELS_DIR"

fetch_archive() {
  local name="$1" tag="$2"
  if [[ -d "$MODELS_DIR/$name" ]]; then echo "✓ $name déjà présent"; return; fi
  echo "↓ $name"
  local tmp; tmp="$(mktemp -d)"
  curl -fL --progress-bar -o "$tmp/$name.tar.bz2" "$RELEASES/$tag/$name.tar.bz2"
  tar -xjf "$tmp/$name.tar.bz2" -C "$tmp"
  mv "$tmp/$name" "$MODELS_DIR/$name"
  rm -rf "$tmp"
}

if [[ -f "$MODELS_DIR/silero_vad.onnx" ]]; then
  echo "✓ silero_vad.onnx déjà présent"
else
  echo "↓ silero_vad.onnx"
  curl -fL --progress-bar -o "$MODELS_DIR/silero_vad.onnx" "$RELEASES/asr-models/silero_vad.onnx"
fi

if [[ -f "$MODELS_DIR/gtcrn_simple.onnx" ]]; then
  echo "✓ gtcrn_simple.onnx déjà présent"
else
  echo "↓ gtcrn_simple.onnx (débruiteur)"
  curl -fL --progress-bar -o "$MODELS_DIR/gtcrn_simple.onnx" "$RELEASES/speech-enhancement-models/gtcrn_simple.onnx"
fi

fetch_archive "sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8" "asr-models"
fetch_archive "sherpa-onnx-supertonic-3-tts-int8-2026-05-11" "tts-models"

echo
echo "Installation terminée. Modèles dans : $MODELS_DIR"
du -sh "$MODELS_DIR"/* 2>/dev/null | sed 's/^/  /'
