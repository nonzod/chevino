#!/usr/bin/env sh
# Scarica llama.cpp (motore del modello AI locale) al commit con cui Chevino è stato provato.
set -eu
COMMIT=7f6ead10de4fdc3ddd5028db4de6d1dd3d8694b2
DIR="$(cd "$(dirname "$0")/.." && pwd)/third_party/llama.cpp"
if [ -d "$DIR/.git" ] && [ "$(git -C "$DIR" rev-parse HEAD)" = "$COMMIT" ]; then
  echo "llama.cpp già presente ($COMMIT)"; exit 0
fi
mkdir -p "$DIR"
git -C "$DIR" init -q
git -C "$DIR" fetch -q --depth 1 https://github.com/ggml-org/llama.cpp "$COMMIT"
git -C "$DIR" checkout -q FETCH_HEAD
echo "llama.cpp $COMMIT in $DIR"
