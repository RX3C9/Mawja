#!/usr/bin/env bash
# Keeps the upstream "Flow" brand out of Mawja (GPL credit lives in LICENSE/NOTICE/About):
#  1. no Flow-branded Kotlin declaration or file comes back;
#  2. no user-visible text says "Flow" (string literals, resources, assets, docs, store text),
#     except the intentional keeps in scripts/ci/brand-allowlist.txt.
set -u
cd "$(dirname "$0")/../.."
bad=$(grep -rnE '\b(class|object|interface|fun|val|var|typealias)\s+Flow[A-Z][A-Za-z0-9_]*' --include=*.kt app downloader admin downloader-api 2>/dev/null | grep -vE 'FlowRow|FlowColumn' )
files=$(find app downloader admin downloader-api -name 'Flow*.kt' -not -path '*/build/*' 2>/dev/null)
if [ -n "$bad$files" ]; then echo "brand: FAILED"; echo "$bad"; echo "$files"; exit 1; fi
echo "brand: ok"
python3 scripts/ci/brand_text_guard.py || exit 1
