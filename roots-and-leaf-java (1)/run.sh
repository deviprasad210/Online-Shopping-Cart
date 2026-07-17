#!/bin/sh
# Roots & Leaf — run the Java backend.
# Works on macOS and Linux with just a Java Runtime (JRE) — no JDK,
# no javac, and no internet connection required.
set -e
cd "$(dirname "$0")"

if ! command -v java >/dev/null 2>&1; then
  echo "java not found. Install Java (JRE or JDK, 11 or newer) and try again."
  echo "  macOS:  brew install temurin"
  echo "  Linux:  sudo apt install default-jre   (Debian/Ubuntu)"
  echo "  or download an installer from https://adoptium.net"
  exit 1
fi

if [ -f out/Server.class ]; then
  # Precompiled classes are shipped in the download — just run them.
  echo "Starting server..."
  java -cp out Server "$@"
elif command -v javac >/dev/null 2>&1; then
  # No precompiled classes (e.g. you edited server/Server.java) but a
  # full JDK is available, so compile first.
  mkdir -p out
  javac -d out server/Server.java
  echo "Starting server..."
  java -cp out Server "$@"
else
  echo "out/Server.class is missing and javac isn't available to rebuild it."
  echo "Re-download the project (it ships precompiled), or install a JDK."
  exit 1
fi
