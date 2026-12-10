#!/usr/bin/env python3
"""Release notes from CHANGELOG.md.

The app's update dialog shows what is new in each release. It reads the notes from the
GitHub release body, between the two marker comments written here.

  release_notes.py body VERSION REPO   prints the release body for VERSION
  release_notes.py check VERSION       fails when CHANGELOG.md has no notes for VERSION
"""
import re
import sys
from pathlib import Path

CHANGELOG = Path(__file__).resolve().parents[2] / "CHANGELOG.md"
START = "<!-- release-notes -->"
END = "<!-- /release-notes -->"
# "[1.5.0]: https://..." link definitions at the end of the file are not notes.
LINK_DEFINITION = re.compile(r"^\[[^\]]+\]:\s*\S+")
HEADING = re.compile(r"^##\s+\[?([^\]\s]+)\]?")


def section(text: str, version: str) -> str:
    """The lines under "## [VERSION]" up to the next "## " heading, trimmed; "" if missing."""
    lines = None
    for line in text.splitlines():
        if line.startswith("## "):
            if lines is not None:
                break
            match = HEADING.match(line)
            if match and match.group(1) == version:
                lines = []
            continue
        if lines is not None and not LINK_DEFINITION.match(line):
            lines.append(line.rstrip())
    if not lines:
        return ""
    while lines and not lines[0].strip():
        lines.pop(0)
    while lines and not lines[-1].strip():
        lines.pop()
    return "\n".join(lines)


def body(version: str, repo: str) -> str:
    notes = section(CHANGELOG.read_text(encoding="utf-8"), version)
    changelog = f"https://github.com/{repo}/blob/main/CHANGELOG.md"
    parts = [
        "Download **N-Music.apk** below and install it (Android 8.0 or newer). "
        "Your playlists, lyrics and settings are kept.",
        "",
    ]
    if notes:
        parts += [f"## What's new in {version}", "", START, notes, END, ""]
    parts.append(f"Full history: [changelog]({changelog})")
    return "\n".join(parts) + "\n"


def main(args: list[str]) -> int:
    if len(args) == 3 and args[0] == "body":
        sys.stdout.write(body(args[1], args[2]))
        return 0
    if len(args) == 2 and args[0] == "check":
        version = args[1]
        if section(CHANGELOG.read_text(encoding="utf-8"), version):
            print(f"CHANGELOG.md has notes for {version}")
            return 0
        print(
            f"::error file=CHANGELOG.md::Add a '## [{version}]' section to CHANGELOG.md. "
            "The app's update dialog shows it as the release notes."
        )
        return 1
    print(__doc__.strip(), file=sys.stderr)
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
