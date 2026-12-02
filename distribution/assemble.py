from pathlib import Path
import hashlib,json,zipfile
root=Path(__file__).parent
package=json.loads((root/'package.json').read_text());manifest=json.loads((root/'update.json').read_text())
parts=sorted(root.glob('apk.part[0-9][0-9][0-9][0-9]'))
assert len(parts)==package['partCount'],'Incomplete APK transfer'
archive=Path('cockpit-release.zip')
with archive.open('wb') as out:
 for part in parts:out.write(part.read_bytes())
assert hashlib.sha256(archive.read_bytes()).hexdigest()==package['zipSha256'],'Archive checksum mismatch'
with zipfile.ZipFile(archive) as z:
 assert z.namelist()==['JHONDRIVER-0.9.10.apk']
 Path('JHONDRIVER-0.9.10.apk').write_bytes(z.read('JHONDRIVER-0.9.10.apk'))
assert hashlib.sha256(Path('JHONDRIVER-0.9.10.apk').read_bytes()).hexdigest()==manifest['sha256'],'APK checksum mismatch'
assert manifest['packageName']=='br.com.calculacorrida' and manifest['versionCode']==39 and manifest['versionName']=='0.9.10'
print('Exact signed APK and updater metadata verified.')
