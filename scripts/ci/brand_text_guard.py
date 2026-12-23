#!/usr/bin/env python3
"""Fails when the upstream brand word "Flow" shows up in user-visible text.

Scans, case-sensitively for the whole word "Flow":
  * string literals in Kotlin sources (test source sets are skipped; comments are not text),
  * Android XML resources and manifests (XML comments stripped),
  * bundled assets, store metadata, docs, and .github templates.
Kotlin's own Flow API (StateFlow, flowOf, Flow<T>, `: Flow`, `.flow`, "Flow emissions"…) is
ignored by heuristics. Intentional keeps (GPL credit, legacy folder names, history) live in
scripts/ci/brand-allowlist.txt as `<path regex> :: <line regex>` (line regex `*` = whole file).
"""
import os
import re
import subprocess
import sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
ALLOWLIST = os.path.join(ROOT, "scripts", "ci", "brand-allowlist.txt")
WORD = re.compile(r"(?<![A-Za-z0-9_])Flow(?![A-Za-z0-9_])")
# Kotlin coroutines Flow API and prose about it.
KOTLIN_FLOW = re.compile(
    r"\bFlow\s*<|\bFlow\s+(emissions?|lifecycle|collectors?|operators?|chains?)\b|\b(cold|hot|Room|Kotlin)\s+Flow\b"
)
SKIP_FILES = {"License", "LICENSE", "NOTICE.md", "scripts/ci/brand-allowlist.txt", "scripts/ci/brand_text_guard.py"}
TEXT_EXT = {".md", ".txt", ".yml", ".yaml", ".html", ".js", ".json", ".xml", ".css"}
KOTLIN_STRING = re.compile(r'"""(.*?)"""|"((?:[^"\\\n]|\\.)*)"', re.S)


def tracked_files():
    out = subprocess.run(["git", "ls-files"], cwd=ROOT, capture_output=True, text=True, check=True).stdout
    return [p for p in out.splitlines() if p]


def in_scope(path):
    if path in SKIP_FILES or "/build/" in path or "node_modules/" in path or path.endswith("package-lock.json"):
        return False
    if re.search(r"/src/(test|androidTest)[A-Za-z]*/", path):
        return False
    if path.endswith(".kt"):
        return True
    ext = os.path.splitext(path)[1]
    if ext not in TEXT_EXT:
        return False
    if "/" not in path:  # README, CONTRIBUTING, AGENTS, privacy, SECURITY, release notes…
        return ext in {".md", ".txt"}
    return bool(re.match(r"(docs|fastlane|\.github|admin-web/(app|src|components|public)|tools/workshop/src)/", path)) or bool(
        re.search(r"/src/[A-Za-z]+/(res/|assets/|AndroidManifest\.xml)", path)
    )


def load_allowlist():
    rules = []
    with open(ALLOWLIST, encoding="utf-8") as f:
        for raw in f:
            line = raw.strip()
            if not line or line.startswith("#"):
                continue
            path_re, _, line_re = line.partition(" :: ")
            rules.append((re.compile(path_re.strip()), None if line_re.strip() == "*" else re.compile(line_re.strip())))
    return rules


def allowed(rules, path, text):
    return any(p.search(path) and (l is None or l.search(text)) for p, l in rules)


def kotlin_hits(source):
    """(line number, literal) for every string literal naming the brand; comments are blanked first."""
    blanked = re.sub(r"/\*.*?\*/", lambda m: re.sub(r"[^\n]", " ", m.group(0)), source, flags=re.S)
    blanked = re.sub(r'(^|[^:"])//[^\n]*', lambda m: m.group(1), blanked)
    for m in KOTLIN_STRING.finditer(blanked):
        literal = m.group(1) if m.group(1) is not None else m.group(2)
        if WORD.search(literal):
            yield blanked.count("\n", 0, m.start()) + 1, literal


def text_hits(path, source):
    if path.endswith(".xml") or path.endswith(".html"):
        source = re.sub(r"<!--.*?-->", lambda m: re.sub(r"[^\n]", " ", m.group(0)), source, flags=re.S)
    for number, line in enumerate(source.splitlines(), 1):
        if WORD.search(line):
            yield number, line.strip()


def main():
    rules = load_allowlist()
    failures = []
    for path in tracked_files():
        if not in_scope(path):
            continue
        try:
            with open(os.path.join(ROOT, path), encoding="utf-8") as f:
                source = f.read()
        except (UnicodeDecodeError, FileNotFoundError):
            continue
        hits = kotlin_hits(source) if path.endswith(".kt") else text_hits(path, source)
        for number, text in hits:
            if KOTLIN_FLOW.search(text) and not WORD.search(KOTLIN_FLOW.sub("", text)):
                continue
            if allowed(rules, path, text):
                continue
            failures.append(f"{path}:{number}: {text[:160]}")
    if failures:
        print("brand text: FAILED (add an intentional keep to scripts/ci/brand-allowlist.txt)")
        print("\n".join(failures))
        return 1
    print("brand text: ok")
    return 0


if __name__ == "__main__":
    sys.exit(main())
