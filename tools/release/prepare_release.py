#!/usr/bin/env python3
"""Prepares release assets (APK + update.json) for DeliveryRouteNavigator-Releases."""

from __future__ import annotations

import argparse
import hashlib
import json
import re
import shutil
import sys
from pathlib import Path

DEFAULT_RELEASE_REPO = "KnollFrank/DeliveryRouteNavigator-Releases"
DEFAULT_APK_ASSET_NAME = "DeliveryRouteNavigator.apk"


def parse_gradle_versions(build_gradle: Path) -> tuple[int, str, int]:
    content = build_gradle.read_text(encoding="utf-8")
    version_code_match = re.search(r"versionCode\s*=\s*(\d+)", content)
    version_name_match = re.search(r'versionName\s*=\s*"([^"]+)"', content)
    min_sdk_match = re.search(r"minSdk\s*=\s*(\d+)", content)
    if not version_code_match or not version_name_match:
        raise SystemExit(f"Could not extract versionCode/versionName from {build_gradle}")
    version_code = int(version_code_match.group(1))
    version_name = version_name_match.group(1)
    min_sdk = int(min_sdk_match.group(1)) if min_sdk_match else 26
    return version_code, version_name, min_sdk


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(65536), b""):
            digest.update(chunk)
    return digest.hexdigest()


def main() -> int:
    repo_root = Path(__file__).resolve().parents[2]
    default_apk = repo_root / "app" / "build" / "outputs" / "apk" / "release" / "app-release.apk"
    default_gradle = repo_root / "app" / "build.gradle.kts"

    parser = argparse.ArgumentParser(
        description="Package signed release APK and update.json for GitHub Releases."
    )
    parser.add_argument(
        "--apk",
        type=Path,
        default=default_apk,
        help=f"Path to signed release APK (default: {default_apk})",
    )
    parser.add_argument(
        "--repo",
        default=DEFAULT_RELEASE_REPO,
        help=f"GitHub release repository (default: {DEFAULT_RELEASE_REPO})",
    )
    parser.add_argument(
        "--tag",
        default=None,
        help="Git tag for the GitHub Release (default: v<versionName>)",
    )
    parser.add_argument(
        "--changelog",
        default="",
        help="Short release changelog shown in the in-app update dialog",
    )
    parser.add_argument(
        "--changelog-file",
        type=Path,
        default=None,
        help="Optional UTF-8 text file containing the release changelog",
    )
    parser.add_argument(
        "--out-dir",
        type=Path,
        default=None,
        help="Output directory for release assets (default: build/release-assets/<tag>)",
    )
    args = parser.parse_args()

    apk_path: Path = args.apk.resolve()
    if not apk_path.is_file():
        print(f"ERROR: APK not found: {apk_path}", file=sys.stderr)
        print("Run './gradlew assembleRelease' first.", file=sys.stderr)
        return 1

    version_code, version_name, min_sdk = parse_gradle_versions(default_gradle)
    tag = args.tag or f"v{version_name}"

    changelog = args.changelog.strip()
    if args.changelog_file is not None:
        changelog = args.changelog_file.read_text(encoding="utf-8").strip()

    out_dir: Path = args.out_dir or (repo_root / "build" / "release-assets" / tag)
    out_dir.mkdir(parents=True, exist_ok=True)

    target_apk = out_dir / DEFAULT_APK_ASSET_NAME
    shutil.copy2(apk_path, target_apk)

    apk_sha256 = sha256_file(target_apk)
    apk_size = target_apk.stat().st_size
    apk_url = f"https://github.com/{args.repo}/releases/download/{tag}/{DEFAULT_APK_ASSET_NAME}"

    metadata = {
        "versionCode": version_code,
        "versionName": version_name,
        "minSdk": min_sdk,
        "apkUrl": apk_url,
        "sha256": apk_sha256,
        "sizeBytes": apk_size,
        "changelog": changelog,
    }
    update_json_path = out_dir / "update.json"
    update_json_path.write_text(
        json.dumps(metadata, indent=2, ensure_ascii=False) + "\n",
        encoding="utf-8",
    )

    print("Release assets prepared:")
    print(f"  APK:         {target_apk} ({apk_size:,} bytes)")
    print(f"  SHA-256:     {apk_sha256}")
    print(f"  update.json: {update_json_path}")
    print()
    print("Upload via GitHub CLI:")
    print(
        f'  gh release create {tag} --repo {args.repo} '
        f'--title "Delivery Route Navigator {version_name}" '
        f'--notes "{changelog or f"Release {version_name}"}" '
        f'"{target_apk}" "{update_json_path}"'
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
