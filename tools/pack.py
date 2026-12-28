"""Face pachetul .mrpack. Folosire: python3 -I tools/pack.py tools/moduri.json <jar client> <iesire>"""
import json, sys, zipfile
idx, jar, out = sys.argv[1:4]
keep = ('fabric-api-', 'sodium-', 'lithium-', 'ferritecore-', 'entityculling-', 'immediatelyfast-', 'dynamic-fps-', 'viafabricplus-')
files = [f for f in json.load(open(idx)) if f['path'].split('/')[-1].lower().startswith(keep)]
assert len(files) == len(keep), [f['path'] for f in files]
v = jar.rsplit('-', 1)[1][:-4]
index = {'formatVersion': 1, 'game': 'minecraft', 'versionId': v, 'name': 'MayaCraft Client',
         'summary': 'Client MayaCraft cu optimizari. Nu este un produs oficial Minecraft.',
         'files': files, 'dependencies': {'minecraft': '1.21.11', 'fabric-loader': '0.20.1'}}
with zipfile.ZipFile(out, 'w', zipfile.ZIP_DEFLATED) as z:
    z.writestr('modrinth.index.json', json.dumps(index, indent=2))
    z.write(jar, 'overrides/mods/' + jar.rsplit('/', 1)[-1])
print(out, [f['path'] for f in files])
