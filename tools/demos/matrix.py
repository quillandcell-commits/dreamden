"""One small legal dummy game for every file type 128-Bit Den opens, and for the variants different
tools make. Each shows its own label on screen. CC0. Usage: matrix.py <t0.elf> <out folder>"""
import os, shutil, struct, subprocess, sys, tempfile, zipfile, math
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import disc
SRC, OUT = sys.argv[1], sys.argv[2]
shutil.rmtree(OUT, ignore_errors=True); os.makedirs(OUT)
TMP = tempfile.mkdtemp(); MARK = b'128-BIT DEN TEST'; titles = []
def run(*a, cwd=None): subprocess.run(a, check=True, stdout=subprocess.DEVNULL, stderr=subprocess.PIPE, cwd=cwd)
def elf(label):
    d = open(SRC, 'rb').read(); assert d.count(MARK) == 1 and len(label) <= 16, label
    p = f'{TMP}/{len(os.listdir(TMP))}.elf'; open(p, 'wb').write(d.replace(MARK, label.encode().ljust(16))); return p
def tone(n): return b''.join(struct.pack('<hh', int(6000*math.sin(i*.06)), int(5000*math.sin(i*.045))) for i in range(n*588))
TONE = tone(300)
def w(p, b): os.makedirs(os.path.dirname(p), exist_ok=True); open(p, 'wb').write(b)
def add(t): titles.append(t); return t
def raw_tracks(label, d='1/1', secsize=2352):
    e = elf(label); prog = disc.objcopy(e); one = b'\0'*2048*300; three = disc.iso(prog, 45000, disc.ipbin(label, d, 'T-0009Q'), 300)
    return (disc.raw(one, 0), TONE, disc.raw(three, 45000)) if secsize == 2352 else (one, TONE, three)
def gdi(folder, label, name='disc.gdi', files=('track01.bin', 'track02.raw', 'track03.bin'), secsize=2352, d='1/1'):
    for f, b in zip(files, raw_tracks(label, d, secsize)): w(f'{folder}/{f}', b)
    q = (lambda f: f'"{f}"') if any(' ' in f for f in files) else (lambda f: f)
    open(f'{folder}/{name}', 'w', newline='').write('3\r\n' + ''.join(f'{i+1} {l} {c} {s} {q(f)} 0\r\n' for i, (f, l, c, s) in enumerate(zip(files, (0, 450, 45000), (4, 0, 4), (secsize, 2352, secsize)))))
    return f'{folder}/{name}'
def gdcue(folder, name, label, d='1/1'):
    n = [f'{name} (Track {k}).bin' for k in (1, 2, 3)]
    for f, b in zip(n, raw_tracks(label, d)): w(f'{folder}/{f}', b)
    open(f'{folder}/{name}.cue', 'w').write('REM SINGLE-DENSITY AREA\n' + ''.join((('REM HIGH-DENSITY AREA\n' if k == 2 else '') + f'FILE "{f}" BINARY\n  TRACK 0{k+1} {"AUDIO" if k == 1 else "MODE1/2352"}\n    INDEX 01 00:00:00\n') for k, f in enumerate(n)))
    return f'{folder}/{name}.cue'
def cdrcue(folder, name, label): disc.cue(folder, name, label, elf(label)); return f'{folder}/{name}.cue'
def chd(out, src, codec=None):
    os.makedirs(os.path.dirname(out), exist_ok=True); run('chdman', 'createcd', '-f', '-i', src, '-o', out, *(['-c', codec] if codec else [])); return out
def cdi(out, label, version=2, sec=2336, first='audio', dj4=False):
    """DiscJuggler image. version 2, 3 or 35; sec 2048, 2336 or 2352; first session 'audio' or 'data'."""
    img = disc.cdimg(elf(label), label); L = lambda v: struct.pack('<I', v); H = lambda v: struct.pack('<H', v); n = len(img)//2048
    if sec == 2336: d = b''.join(b'\0\0\x08\0\0\0\x08\0' + img[k:k+2048] + b'\0'*280 for k in range(0, len(img), 2048))
    elif sec == 2048: d = img
    else: d = disc.raw(img, disc.CDLBA)
    mark = b'\0\0\x01\0\0\0\xff\xff\xff\xff'; code = {2048: 0, 2336: 1, 2352: 2}
    def trk(mode, lba, length, s):
        t = (L(1) + b'\0'*8 if dj4 else L(0)) + mark*2 + b'\0'*4 + b'\1T' + b'\0'*19 + (L(0x80000000) + b'\0'*8 if dj4 else L(0)) + b'\0'*2 + L(150) + L(length) + b'\0'*6 + L(mode) + b'\0'*12 + L(lba) + L(length+150) + b'\0'*16 + L(code[s]) + b'\0'*29
        if version != 2: t += b'\0'*5 + (L(0xffffffff) + b'\0'*78 if dj4 else L(0))
        return t
    s1 = 2352 if first == 'audio' else 2048
    body = b'\0'*s1*(150+302) + b'\0'*sec*150 + d; end = b'\0'*(12 if version == 2 else 13)
    h = H(2) + H(1) + trk(0 if first == 'audio' else 1, 0, 302, s1) + end + H(1) + trk(1 if sec != 2336 else 2, disc.CDLBA, n, sec) + end
    foot = L({2: 0x80000004, 3: 0x80000005, 35: 0x80000006}[version])
    w(out, body + h + foot + L(len(h) + 8 if version == 35 else len(body))); return out
def pack(kind, title, src, *opts):
    out = f'{OUT}/{add(title)}.{kind}'
    if kind.lower() == 'zip': run('7z', 'a', '-tzip', *opts, out, '.', cwd=src)
    else: run('7z', 'a', '-t7z', *opts, out, '.', cwd=src)
def m3u(path, lines, nl='\n'): os.makedirs(os.path.dirname(path), exist_ok=True); open(path, 'w', newline='').write(nl.join(lines) + nl)

# ---- .gdi
gdi(f'{OUT}/{add("Gdi Raw")}', 'GDI RAW')
gdi(f'{OUT}/{add("Gdi Iso Tracks")}', 'GDI ISO TRACKS', files=('track01.iso', 'track02.raw', 'track03.iso'), secsize=2048)
gdi(f'{OUT}/x1', 'GDI SPACES', name=add('Gdi Spaces')+'.gdi', files=('Gdi Spaces (Track 1).bin', 'Gdi Spaces (Track 2).bin', 'Gdi Spaces (Track 3).bin'))
gdi(f'{OUT}/x2', 'GDI UPPERCASE', name=add('GDI UPPERCASE')+'.GDI', files=('TRACK01.BIN', 'TRACK02.RAW', 'TRACK03.BIN'))
# ---- .cdi
cdi(f'{OUT}/{add("Cdi V2")}.cdi', 'CDI V2')
cdi(f'{OUT}/{add("Cdi V3")}.cdi', 'CDI V3', 3, 2048)
cdi(f'{OUT}/{add("Cdi V3 5")}.cdi', 'CDI V3-5', 35, 2336, dj4=True)
cdi(f'{OUT}/{add("Cdi Raw Sectors")}.cdi', 'CDI RAW SECTORS', 3, 2352)
cdi(f'{OUT}/{add("Cdi Data Data")}.cdi', 'CDI DATA DATA', 35, 2048, 'data')
# ---- .cue/.bin
gdcue(f'{OUT}/x3', add('Cue Gd Rom'), 'CUE GD-ROM'); cdrcue(f'{OUT}/x4', add('Cue Cd R'), 'CUE CD-R')
# ---- .chd
for t, l, c in (('Chd Default', 'CHD DEFAULT', None), ('Chd None', 'CHD NONE', 'none'), ('Chd Zlib', 'CHD ZLIB', 'cdzl'), ('Chd Lzma', 'CHD LZMA', 'cdlz'), ('Chd Flac', 'CHD FLAC', 'cdfl'), ('Chd Zstd', 'CHD ZSTD', 'cdzs')):
    chd(f'{OUT}/{add(t)}.chd', gdi(f'{TMP}/{t}', l), c)
chd(f'{OUT}/{add("Chd From Cue")}.chd', cdrcue(f'{TMP}/cfc', 'c', 'CHD FROM CUE'))
# ---- .elf
shutil.copy(elf('ELF'), f'{OUT}/{add("Elf Program")}.elf')
# ---- discs in pairs: with a playlist, and found by name
def pair(kind, folder, name, label):
    r = []
    for k in (1, 2):
        n = f'{name} (Disc {k})'; l = f'{label} DISC {k}'; x = f'{k}/2'
        if kind == 'gdi': gdi(f'{folder}/{n}', l, d=x); r.append(f'{n}/disc.gdi')
        elif kind == 'cue': gdcue(f'{folder}/{n}', n, l, x); r.append(f'{n}/{n}.cue')
        elif kind == 'cdi': cdi(f'{folder}/{n}.cdi', l); r.append(f'{n}.cdi')
        else: chd(f'{folder}/{n}.chd', gdi(f'{TMP}/{folder.replace("/","_")}{k}', l, d=x)); r.append(f'{n}.chd')
    return r
for k in ('chd', 'gdi', 'cdi', 'cue'):
    K = k.capitalize(); f = f'{OUT}/m3u {k}'
    m3u(f'{f}/{add("M3u "+K)}.m3u', pair(k, f, f'Listed {K}', 'M3U '+k.upper()), '\r\n' if k == 'gdi' else '\n')
    pair(k, f'{OUT}/pair {k}', add('Pair '+K), 'PAIR '+k.upper())
# ---- the same inside .zip and .7z
for z in ('zip', '7z'):
    Z, U = z.capitalize(), z.upper(); t = lambda n: f'{TMP}/{z}_{n}'
    gdi(t('gdi'), U+' GDI'); pack(z, Z+' Gdi', t('gdi'))
    cdi(t('cdi')+'/game.cdi', U+' CDI'); pack(z, Z+' Cdi', t('cdi'))
    chd(t('chd')+'/game.chd', gdi(t('chdsrc'), U+' CHD')); pack(z, Z+' Chd', t('chd'))
    gdcue(t('cue')+'/Inner Folder', 'game', U+' CUE'); pack(z, Z+' Cue', t('cue'))   # inside a sub-folder
    os.makedirs(t('elf')); shutil.copy(elf(U+' ELF'), t('elf')+'/program.elf'); w(t('elf')+'/readme.txt', b'dummy'); pack(z, Z+' Elf', t('elf'))
    m3u(t('m3u')+'/game.m3u', pair('chd', t('m3u'), 'Game', U+' M3U')); pack(z, Z+' M3u', t('m3u'))
    pair('chd', t('two'), 'Game', U+' TWO'); pack(z, Z+' Two Discs', t('two'))
gdi(f'{TMP}/st', 'ZIP STORED'); pack('zip', 'Zip Stored', f'{TMP}/st', '-mx0')
for m in ('LZMA', 'BZip2', 'Deflate', 'Copy'):
    gdi(f'{TMP}/{m}', '7Z '+m.upper()); pack('7z', '7z '+m.capitalize(), f'{TMP}/{m}', f'-m0={m}')
open(f'{OUT}/titles.txt', 'w').write('\n'.join(titles) + '\n'); print(len(titles), 'games')
