"""Verify the assembled iPhone package, including the actual home screen icon."""
import pathlib, plistlib, subprocess, sys, tempfile, zipfile, re

with zipfile.ZipFile(sys.argv[1]) as ipa, tempfile.TemporaryDirectory() as tmp:
    names = ipa.namelist()
    info, = [n for n in names if re.fullmatch(r'Payload/[^/]+\.app/Info.plist', n)]
    root = info[:-10]
    p = plistlib.loads(ipa.read(info))
    for k, expected in [('CFBundleDisplayName', 'Onde Orbite'), ('CFBundleIdentifier', 'fr.onde.player.orbite')]:
        if p[k] != expected:
            sys.exit(f'Unexpected {k} = {p[k]}')
    for art in ('orbite', 'orbite_bubbles', 'orbite_gims'):
        if not any(n.startswith(root) and n.endswith('/drawable/'+art+'.png') for n in names):
            sys.exit('Missing '+art)
    primary = p['CFBundleIcons']['CFBundlePrimaryIcon']['CFBundleIconFiles']
    icon = next(n for n in names if any(n == root+i+'@2x.png' for i in primary))
    path = pathlib.Path(tmp)/'icon.png'
    path.write_bytes(ipa.read(icon))
    # sips decodes Apple's optimized PNG format and scales to one average pixel.
    bmp = path.with_suffix('.bmp')
    subprocess.run(['sips','-z','1','1','-s','format','bmp',str(path),'--out',str(bmp)],check=True)
    data = bmp.read_bytes()
    offset = int.from_bytes(data[10:14],'little')
    b,g,r = data[offset:offset+3]
    if b < 145 or b < r+25:
        sys.exit(f'Expected blue Orbite icon, found RGB {r} {g} {b}')
    print('Onde Orbite verified',icon,r,g,b)
