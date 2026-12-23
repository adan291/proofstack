#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
case "$(uname -s)" in
  Linux) platform=Linux ;;
  Darwin) platform=macOS ;;
  *) exit 2 ;;
esac
work=$(mktemp -d)
app="$work/Proofstack"
mkdir -p "$app" target
jlink --add-modules java.base,java.desktop,java.logging,java.management,java.naming,java.net.http,java.sql,java.xml,jdk.crypto.ec,jdk.httpserver,jdk.unsupported,jdk.zipfs,jdk.localedata --no-header-files --no-man-pages --output "$app/runtime"
cp proofstack-cli/target/proofstack.jar LICENSE "$app/"
cp profiles/example/profile.yaml "$app/example.yaml"
cp docs/guia-versiones.md "$app/LEEME.md"
cp -R variants "$app/"
cat > "$app/proofstack" <<'SH'
#!/bin/sh
set -eu
root="$(cd "$(dirname "$0")" && pwd)"
exec "$root/runtime/bin/java" -jar "$root/proofstack.jar" "$@"
SH
cat > "$app/Demo.command" <<'SH'
#!/bin/sh
set -eu
root="$(cd "$(dirname "$0")" && pwd)"
dir="$HOME/Proofstack/demo"
mkdir -p "$dir"
if [ ! -e "$dir/profile.yaml" ]; then cp "$root/example.yaml" "$dir/profile.yaml"; fi
exec "$root/proofstack" studio "$dir/profile.yaml"
SH
chmod +x "$app/proofstack" "$app/Demo.command"
archive="target/Proofstack-$platform-$(uname -m).tar.gz"
tar -czf "$archive" -C "$work" Proofstack
testdir="$work/Install test"
mkdir "$testdir"
tar -xzf "$archive" -C "$testdir"
cd "$testdir"
unset JAVA_HOME
./Proofstack/proofstack --version
./Proofstack/proofstack build Proofstack/example.yaml --with-cv --project-pages --out demo
test -s demo/cv/cv.docx && test -s demo/index.html
