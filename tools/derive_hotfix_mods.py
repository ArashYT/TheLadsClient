"""Derive the 26.4.1 client mod lockfile from the 26.4 one.

26.4.1 runs the 26.4 Core jar and the same mod list; only the pins differ, because the launcher
accepts a pin only when its Modrinth release lists the profile's Minecraft version.
Each mod keeps its 26.4 pin when that release also lists 26.4.1, else takes the newest Fabric
release that does. Run after every change to game-mods/26.4/client-mods.json:
    python tools/derive_hotfix_mods.py          (report only)
    python tools/derive_hotfix_mods.py --write
"""
import json
import pathlib
import sys
import urllib.parse
import urllib.request

BASE, HOTFIX = '26.4', '26.4.1'
MODS = pathlib.Path(__file__).resolve().parents[1] / 'TheLadsLauncher/game-mods'


def get(url):
    request = urllib.request.Request(url, headers={'User-Agent': 'modpack-resolver/1.0'})
    with urllib.request.urlopen(request, timeout=30) as response:
        return json.load(response)


def main():
    manifest = json.loads((MODS / BASE / 'client-mods.json').read_text(encoding='utf-8'))
    target = MODS / HOTFIX / 'client-mods.json'
    earlier = json.loads(target.read_text(encoding='utf-8')) if target.exists() else {'mods': [], 'published': {}}
    published = {mod: list(hashes) for mod, hashes in (manifest.get('published') or {}).items()}
    for mod, hashes in (earlier.get('published') or {}).items():
        published.setdefault(mod, [])
        published[mod] += [h for h in hashes if h not in published[mod]]

    def remember(mod, sha):
        published.setdefault(mod, [])
        if sha not in published[mod]:
            published[mod].append(sha)

    query = urllib.parse.urlencode({'game_versions': json.dumps([HOTFIX]), 'loaders': '["fabric"]'})
    missing = []
    for entry in manifest['mods']:
        releases = get(f"https://api.modrinth.com/v2/project/{entry['projectId']}/version?{query}")
        release = next((r for r in releases if r['id'] == entry['versionId']), releases[0] if releases else None)
        if release is None:
            missing.append(entry['modId'])
            continue
        if release['id'] != entry['versionId']:
            remember(entry['modId'], entry['sha512'])  # a 26.4 jar in a 26.4.1 folder is ours to replace
            file = next((f for f in release['files'] if f['primary']), release['files'][0])
            entry.update(versionId=release['id'], version=release['version_number'], fileName=file['filename'],
                         url=file['url'], sha512=file['hashes']['sha512'], size=file['size'])
            print(f"{entry['modId']}: {entry['fileName']} ({release['version_type']}, {release['date_published'][:10]})")
    for old in earlier['mods']:  # the pin this run replaces stays replaceable
        new = next((e for e in manifest['mods'] if e['modId'] == old['modId']), None)
        if new and new['sha512'] != old['sha512']:
            remember(old['modId'], old['sha512'])
    if missing:
        sys.exit('No Fabric release for ' + HOTFIX + ': ' + ', '.join(missing))
    manifest['minecraftVersion'] = HOTFIX
    manifest['published'] = published
    text = json.dumps(manifest, indent=2, ensure_ascii=False) + '\n'
    changed = not target.exists() or json.loads(target.read_text(encoding='utf-8')) != manifest
    print(f"{len(manifest['mods'])} mods; {'changed' if changed else 'unchanged'}")
    if '--write' in sys.argv and changed:
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(text, encoding='utf-8', newline='\n')
        print('wrote', target)


if __name__ == '__main__':
    main()
