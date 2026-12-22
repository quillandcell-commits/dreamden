"""Feature graphic from original demo renders. python make_feature.py <dir with racer/isle/orbit .ppm> <icon.png> <out.png>"""
import sys
from PIL import Image,ImageDraw,ImageFont,ImageFilter
D,icon,out=sys.argv[1:4]; F="/usr/share/fonts/truetype/google-fonts/ofl/firasans/FiraSans-"
S=2; W,H=1024*S,500*S; bg=Image.new("RGB",(W,H),(9,38,43)); top=Image.new("RGB",(W,H),(20,82,90)); bg.paste(top,(0,0),Image.linear_gradient("L").rotate(180).resize((W,H)))
def card(n,w,ang,x,y):
    im=Image.open(f"{D}/{n}.ppm").convert("RGB"); im=im.crop((0,100,1280,960)); h=w*im.height//im.width; im=im.resize((w,h),Image.LANCZOS)
    b=8*S; c=Image.new("RGBA",(w+2*b,h+2*b),(0,0,0,0)); d=ImageDraw.Draw(c); d.rounded_rectangle((0,0,c.width-1,c.height-1),22*S,fill=(243,238,226,255))
    m=Image.new("L",(w,h),0); ImageDraw.Draw(m).rounded_rectangle((0,0,w-1,h-1),15*S,fill=255); c.paste(im,(b,b),m); c=c.rotate(ang,Image.BICUBIC,expand=True)
    sh=Image.new("RGBA",c.size,(0,0,0,0)); sh.putalpha(c.getchannel("A").point(lambda v:v*110//255)); sh=sh.filter(ImageFilter.GaussianBlur(12*S)); bg.paste(sh,(x+6*S,y+12*S),sh); bg.paste(c,(x,y),c)
card("orbit",330*S,-7,470*S,215*S); card("isle",350*S,5,690*S,225*S); card("racer",400*S,-3,570*S,10*S)
ic=Image.open(icon).convert("RGB").resize((132*S,132*S),Image.LANCZOS); m=Image.new("L",ic.size,0); ImageDraw.Draw(m).rounded_rectangle((0,0,ic.width-1,ic.height-1),30*S,fill=255)
d=ImageDraw.Draw(bg); d.rounded_rectangle((52*S,50*S,190*S,188*S),33*S,fill=(243,238,226)); bg.paste(ic,(55*S,53*S),m)
f=lambda n,s:ImageFont.truetype(F+n+".ttf",s*S)
d.text((52*S,205*S),"128-Bit Den",font=f("ExtraBold",70),fill=(243,238,226)); d.text((55*S,300*S),"Your disc library,",font=f("Medium",33),fill=(242,179,61)); d.text((55*S,340*S),"sharp and simple.",font=f("Medium",33),fill=(242,179,61))
d.text((55*S,402*S),"4x resolution · save states",font=f("Regular",22),fill=(176,208,208)); d.text((55*S,432*S),"controllers · widescreen",font=f("Regular",22),fill=(176,208,208))
bg.resize((1024,500),Image.LANCZOS).save(out)
