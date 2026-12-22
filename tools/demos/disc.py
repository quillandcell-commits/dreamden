"""Builds small legal test discs (.gdi, .cdi via cue, .cue/.bin) from a demo program. CC0."""
import struct,sys,os,subprocess
def objcopy(elf):
    b=elf[:-4]+'.bin1'; subprocess.check_call(['sh4-linux-gnu-objcopy','-O','binary',elf,b]); d=open(b,'rb').read(); os.remove(b); return d
def ipbin(title,disc,prod):
    f=lambda s,n:s.encode().ljust(n)[:n]
    h=f('SEGA SEGAKATANA',16)+f('SEGA ENTERPRISES',16)+f('0000 GD-ROM'+disc,16)+f('JUE',8)+f('E000F10',8)+f(prod,10)+f('V1.000',6)+f('20261221',16)+f('1ST_READ.BIN',16)+f('QUILL AND CELL',16)+f(title,128)
    return h.ljust(32768,b'\0')
def iso(prog,lba0,ip,extra=0,art=b''):  # art: the disc's label picture, 0GDTEX.PVR
    S=2048; both=lambda n:struct.pack('<I',n)+struct.pack('>I',n); b2=lambda n:struct.pack('<H',n)+struct.pack('>H',n)
    root=lba0+20; fl=lba0+21
    def rec(name,lba,size,flag):
        n=name if isinstance(name,bytes) else name.encode(); l=33+len(n)+(1-len(n)%2)
        return (bytes([l,0])+both(lba)+both(size)+bytes([126,12,21,0,0,0,0])+bytes([flag,0,0])+b2(1)+bytes([len(n)])+n).ljust(l,b'\0')
    pvd=bytearray(S); pvd[0:7]=b'\x01CD001\x01'; pvd[8:40]=b' '*32; pvd[40:72]=b'DEN TEST'.ljust(32); al=fl+(len(prog)+S-1)//S; ns=21+(len(prog)+S-1)//S+(len(art)+S-1)//S+extra
    pvd[80:88]=both(lba0+ns); pvd[120:124]=b2(1); pvd[124:128]=b2(1); pvd[128:132]=b2(S); pvd[132:140]=both(10); pvd[140:144]=struct.pack('<I',lba0+18); pvd[148:152]=struct.pack('>I',lba0+19)
    r=rec(b'\0',root,S,2); pvd[156:156+len(r)]=r; pvd[190:813]=b' '*623; pvd[881]=1
    term=b'\xffCD001\x01'.ljust(S,b'\0'); pt=lambda e:(bytes([1,0])+struct.pack(e+'I',root)+struct.pack(e+'H',1)+b'\0\0').ljust(S,b'\0')
    d=(rec(b'\0',root,S,2)+rec(b'\1',root,S,2)+(rec('0GDTEX.PVR;1',al,len(art),0) if art else b'')+rec('1ST_READ.BIN;1',fl,len(prog),0)).ljust(S,b'\0')
    img=ip+bytes(pvd)+term+pt('<')+pt('>')+d+prog.ljust((len(prog)+S-1)//S*S,b'\0')+art.ljust((len(art)+S-1)//S*S,b'\0')
    return img+b'\0'*(extra*S)
def raw(data,lba):  # MODE1/2352 with zeroed EDC/ECC
    o=bytearray(); bcd=lambda n:n//10*16+n%10
    for i in range(0,len(data),2048):
        m=lba+150+i//2048; o+=b'\0'+b'\xff'*10+b'\0'+bytes([bcd(m//4500),bcd(m//75%60),bcd(m%75),1])+data[i:i+2048]+b'\0'*288
    return bytes(o)
def gdi(out,title,elf,disc='1/1',prod='T-0001Q',art=b''):
    os.makedirs(out,exist_ok=True); p=objcopy(elf)
    open(out+'/track01.bin','wb').write(raw(b'\0'*2048*300,0)); open(out+'/track02.raw','wb').write(b'\0'*2352*300)
    t=raw(iso(p,45000,ipbin(title,disc,prod),300,art),45000); open(out+'/track03.bin','wb').write(t)
    open(out+'/disc.gdi','w').write('3\n1 0 4 2352 track01.bin 0\n2 450 0 2352 track02.raw 0\n3 45000 4 2352 track03.bin 0\n')
def scramble(d):  # CD-R discs hold the program scrambled (inverse of the core's descrambl.cpp)
    d=d.ljust((len(d)+31)//32*32,b'\0'); seed=len(d)&0xffff; o=bytearray(); pos=0; left=len(d); ch=2<<20
    while ch>=32:
        while left>=ch:
            n=ch//32; idx=list(range(n))
            for k in range(n-1,-1,-1):
                seed=(seed*2109+9273)&0x7fff; x=(((seed+0xc000)&0xffff)*k)>>16
                idx[k],idx[x]=idx[x],idx[k]; q=pos+32*idx[k]; o+=d[q:q+32]
            pos+=ch; left-=ch
        ch>>=1
    return bytes(o)
CDLBA=11702  # session 2 of a disc with a 302-sector first session
def cdimg(elf,title): return iso(scramble(objcopy(elf)),CDLBA,ipbin(title,'1/1','T-0005Q'),30)
def cue(out,name,title,elf):  # CD-R style: audio session + data session
    os.makedirs(out,exist_ok=True); open(f'{out}/{name} (Track 1).bin','wb').write(b'\0'*2352*302); open(f'{out}/{name} (Track 2).bin','wb').write(raw(cdimg(elf,title),CDLBA))
    open(f'{out}/{name}.cue','w',newline='').write(f'REM SESSION 01\r\nFILE "{name} (Track 1).bin" BINARY\r\n  TRACK 01 AUDIO\r\n    INDEX 01 00:00:00\r\nREM SESSION 02\r\nFILE "{name} (Track 2).bin" BINARY\r\n  TRACK 02 MODE1/2352\r\n    INDEX 01 00:00:00\r\n')
def gdcue(out,name,src):  # GD-ROM style sheet around an existing .gdi folder
    import shutil; os.makedirs(out,exist_ok=True); n=[f'{name} (Track {k}).bin' for k in (1,2,3)]
    for a,b in zip(('track01.bin','track02.raw','track03.bin'),n): shutil.copy(f'{src}/{a}',f'{out}/{b}')
    t='REM SINGLE-DENSITY AREA\n'+''.join((('REM HIGH-DENSITY AREA\n' if k==2 else '')+f'FILE "{b}" BINARY\n  TRACK 0{k+1} {"AUDIO" if k==1 else "MODE1/2352"}\n    INDEX 01 00:00:00\n') for k,b in enumerate(n))
    open(f'{out}/{name}.cue','w').write(t)
def cdi(out,title,elf):  # DiscJuggler v2: audio session, then a Mode 2 data session
    img=cdimg(elf,title); d=b''.join(b'\0\0\x08\0\0\0\x08\0'+img[k:k+2048]+b'\0'*280 for k in range(0,len(img),2048)); n=len(d)//2336
    mark=b'\0\0\x01\0\0\0\xff\xff\xff\xff'; L=lambda v:struct.pack('<I',v)
    def trk(mode,lba,length,sv): return L(0)+mark*2+b'\0'*4+b'\1T'+b'\0'*19+L(0)+b'\0'*2+L(150)+L(length)+b'\0'*6+L(mode)+b'\0'*12+L(lba)+L(length+150)+b'\0'*16+L(sv)+b'\0'*29
    body=b'\0'*2352*(150+302)+b'\0'*2336*150+d
    h=struct.pack('<H',2)+struct.pack('<H',1)+trk(0,0,302,2)+b'\0'*12+struct.pack('<H',1)+trk(2,CDLBA,n,1)+b'\0'*12
    open(out,'wb').write(body+h+L(0x80000004)+L(len(body)))
if __name__=='__main__':
    D=sys.argv[1]; H='/root/demo/'
    gdi(D+'/Coral Drift','CORAL DRIFT',H+'reef.elf'); gdi(D+'/tmp_harbor','LITTLE HARBOR',H+'isle.elf',art=open(H+'harbor.pvr','rb').read()); gdi(D+'/tmp_c1','STAR COURIER',H+'orbit.elf','1/2','T-0004Q'); gdi(D+'/tmp_c2','STAR COURIER',H+'t0.elf','2/2','T-0004Q')
    cue(D+'/tmp_cue','Sunset Circuit','SUNSET CIRCUIT',H+'racer.elf'); gdcue(D+'/tmp_gdcue','Coral Drift',D+'/Coral Drift'); cdi(D+'/tmp_harbor.cdi','LITTLE HARBOR',H+'isle.elf')
