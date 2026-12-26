#!/usr/bin/env python3
"""Publishes a maps_generator build version to the local Apache map server,
generates available_maps.json for UI filtering, and updates DeliveryRouteNavigator's
countries.json asset so version, byte size, and BLAKE3 hash match the served .mwm files.

Usage:
    python3 tools/map_server/publish_map_build.py /home/frankknoll/AndroidStudioProjects/maps_build/2026_12_26__01_18_42/261226
"""

import argparse
import json
import os
import sys
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[2]
DEFAULT_SERVER_ROOT = REPO_ROOT.parent / "maps_server"
DEFAULT_SDK_COUNTRIES = REPO_ROOT.parent / "DeliveryRouteNavigator-SDK" / "data" / "countries.json"
DEFAULT_APP_COUNTRIES = REPO_ROOT / "app" / "src" / "main" / "assets" / "countries.json"
WORLD_MAP_IDS = {"World", "WorldCoasts"}


def collect_leaf_entries(node: dict, out: dict[str, dict]) -> None:
    children = node.get("g")
    if children:
        for child in children:
            collect_leaf_entries(child, out)
    elif "id" in node and "s" in node:
        out[node["id"]] = node


def apply_leaf_updates(node: dict, updates: dict[str, dict], applied: set[str]) -> None:
    children = node.get("g")
    if children:
        for child in children:
            apply_leaf_updates(child, updates, applied)
        return

    country_id = node.get("id")
    if country_id in updates:
        src = updates[country_id]
        node["s"] = src["s"]
        if "h" in src:
            node["h"] = src["h"]
        else:
            node.pop("h", None)
        applied.add(country_id)


def collect_ancestors(node: dict, current_ancestors: list[str], out: dict[str, set[str]]) -> None:
    node_id = node.get("id")
    children = node.get("g")
    if children:
        next_ancestors = current_ancestors if node_id == "Countries" else [*current_ancestors, node_id]
        for child in children:
            collect_ancestors(child, next_ancestors, out)
    elif node_id:
        out.setdefault(node_id, set()).update(current_ancestors)


def build_available_maps_catalog(version: int, version_dir: Path, base_countries: dict) -> dict:
    ancestors_by_id: dict[str, set[str]] = {}
    collect_ancestors(base_countries, [], ancestors_by_id)

    entries = []
    for mwm_file in sorted(version_dir.glob("*.mwm")):
        country_id = mwm_file.stem
        if country_id in WORLD_MAP_IDS:
            continue
        resolved = mwm_file.resolve()
        if not resolved.is_file():
            continue
        entries.append(
            {
                "id": country_id,
                "ancestors": sorted(ancestors_by_id.get(country_id, set())),
                "size": resolved.stat().st_size,
            }
        )

    return {
        "version": version,
        "maps": entries,
    }


def main() -> int:
    parser = argparse.ArgumentParser(description="Publish generated OrganicMaps MWM files to local Apache server.")
    parser.add_argument(
        "build_version_dir",
        type=Path,
        help="Path to the generated version folder containing *.mwm and countries.json (e.g. .../maps_build/<run>/261226)",
    )
    parser.add_argument("--server-root", type=Path, default=DEFAULT_SERVER_ROOT)
    parser.add_argument("--sdk-countries", type=Path, default=DEFAULT_SDK_COUNTRIES)
    parser.add_argument("--app-countries", type=Path, default=DEFAULT_APP_COUNTRIES)
    args = parser.parse_args()

    build_dir = args.build_version_dir.resolve()
    gen_countries_path = build_dir / "countries.json"
    if not gen_countries_path.is_file():
        print(f"ERROR: {gen_countries_path} not found.", file=sys.stderr)
        return 1

    if not args.sdk_countries.is_file():
        print(f"ERROR: Base SDK countries.json not found at {args.sdk_countries}.", file=sys.stderr)
        return 1

    gen_countries = json.loads(gen_countries_path.read_text(encoding="utf-8"))
    version = gen_countries.get("v")
    if not isinstance(version, int):
        print(f"ERROR: Invalid version 'v' in {gen_countries_path}: {version!r}", file=sys.stderr)
        return 1

    leaf_updates: dict[str, dict] = {}
    collect_leaf_entries(gen_countries, leaf_updates)
    if not leaf_updates:
        print(f"ERROR: No map entries found in {gen_countries_path}.", file=sys.stderr)
        return 1

    base_countries = json.loads(args.sdk_countries.read_text(encoding="utf-8"))
    base_countries["v"] = version
    applied: set[str] = set()
    apply_leaf_updates(base_countries, leaf_updates, applied)

    missing = sorted(set(leaf_updates.keys()) - applied)
    if missing:
        print(f"WARNING: Generated countries not found in SDK countries.json: {missing}", file=sys.stderr)

    # Link all .mwm files into <server_root>/maps/<version>/
    target_version_dir = args.server_root / "maps" / str(version)
    target_version_dir.mkdir(parents=True, exist_ok=True)

    linked_mwms = []
    for mwm_file in sorted(build_dir.glob("*.mwm")):
        link_path = target_version_dir / mwm_file.name
        if link_path.is_symlink() or link_path.exists():
            link_path.unlink()
        link_path.symlink_to(mwm_file)
        linked_mwms.append(mwm_file.name)

    if not linked_mwms:
        print(f"ERROR: No .mwm files found in {build_dir}.", file=sys.stderr)
        return 1

    serialized_countries = json.dumps(base_countries, ensure_ascii=False, indent=1) + "\n"

    # Write merged countries.json to server and app assets
    server_countries_path = target_version_dir / "countries.json"
    server_countries_path.write_text(serialized_countries, encoding="utf-8")

    # Write available_maps.json catalog for custom-server UI filtering
    catalog = build_available_maps_catalog(version, target_version_dir, base_countries)
    serialized_catalog = json.dumps(catalog, ensure_ascii=False, indent=2) + "\n"
    version_catalog_path = target_version_dir / "available_maps.json"
    version_catalog_path.write_text(serialized_catalog, encoding="utf-8")
    root_catalog_path = args.server_root / "maps" / "available_maps.json"
    root_catalog_path.write_text(serialized_catalog, encoding="utf-8")

    data_version_path = args.server_root / "data_version.json"
    data_version_path.write_text(json.dumps([{"0": version}], indent=2) + "\n", encoding="utf-8")

    args.app_countries.parent.mkdir(parents=True, exist_ok=True)
    args.app_countries.write_text(serialized_countries, encoding="utf-8")

    # Ensure world-readable/traversable permissions for Apache (www-data)
    os.chmod(args.server_root, 0o755)
    os.chmod(args.server_root / "maps", 0o755)
    os.chmod(target_version_dir, 0o755)
    os.chmod(server_countries_path, 0o644)
    os.chmod(version_catalog_path, 0o644)
    os.chmod(root_catalog_path, 0o644)
    os.chmod(data_version_path, 0o644)

    print(f"Published version {version}:")
    for name in linked_mwms:
        print(f"  - {target_version_dir / name}")
    print(f"Updated countries ({len(applied)}): {sorted(applied)}")
    print(f"Wrote server catalog:        {version_catalog_path}")
    print(f"Wrote server countries.json: {server_countries_path}")
    print(f"Wrote app countries.json:    {args.app_countries}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
