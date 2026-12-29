import zipfile,pathlib
root=pathlib.Path('.')
with zipfile.ZipFile('outputs/unsigned.apk','w') as out:
 with zipfile.ZipFile('outputs/base.apk') as base:
  for item in base.infolist():
   # Uncompressed audio is required by AssetManager.openFd / SoundPool.
   out.writestr(item.filename,base.read(item.filename),compress_type=zipfile.ZIP_STORED if item.filename.endswith('.wav') else item.compress_type)
 for p in pathlib.Path('outputs/dex').glob('*.dex'):out.write(p,p.name,compress_type=zipfile.ZIP_DEFLATED)
 for p in pathlib.Path('lib').rglob('*.so'):out.write(p,str(p),compress_type=zipfile.ZIP_STORED)
