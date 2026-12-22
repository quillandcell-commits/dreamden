#include "dc.h"
int frame; signed char padx,pady; u8 trigL,trigR; static u32 seed=12345; u32 rnd(void){seed=seed*1103515245u+12345u;return seed>>16;}
#define TA_OL 0x100000u      /* object lists   */
#define TA_VB 0x180000u      /* vertex buffer  */
#define REGION 0x0F0000u
#define FB0 0x400000u
#define FB1 0x500000u
#define TEXBASE 0x600000u
static int cur; static volatile u32*sq=(volatile u32*)0xE0000000u;
static void send(const u32*w){for(int i=0;i<8;i++)sq[i]=w[i];__asm__ volatile("pref @%0"::"r"(sq));sq=(volatile u32*)((u32)sq^32);}
static inline u32 f2u(float f){union{float f;u32 u;}x={f};return x.u;}
float fsqrt_(float x){return __builtin_sqrtf(x);}
float fsin(float x){float k=x*0.15915494f;k-=(int)k;if(k<0)k+=1;int neg=0;if(k>.5f){k-=.5f;neg=1;}float y=k*2;float r=16*y*(1-y)/(5-4*y*(1-y));return neg?-r:r;}
float fcos(float x){return fsin(x+1.5707963f);}
void dc_init(void){
 REG(0xFF000038)=0x10;REG(0xFF00003C)=0x10;
 PVR(0x08)=0; 
 PVR(0x44)=0x00800005;            /* RGB565, enabled, VGA pixel clock */
 PVR(0x48)=0x00000009;            /* write 565 dithered */
 PVR(0x4C)=640*2/8;
 PVR(0x5C)=(1<<20)|(479<<10)|(640*2/4-1);
 PVR(0x68)=639<<16;PVR(0x6C)=479<<16;
 PVR(0xD0)=0x100;PVR(0xD8)=(524<<16)|857;PVR(0xDC)=(40<<16)|520;PVR(0xD4)=(126<<16)|837;PVR(0xEC)=168;PVR(0xF0)=(40<<16)|40;PVR(0xE0)=0x03F1933F;PVR(0xCC)=(21<<16)|520;PVR(0xE8)=0x00160000;
 PVR(0xF4)=0x400;PVR(0x7C)=0x0027DF77;PVR(0x80)=7;PVR(0x78)=f2u(0.0001f);PVR(0x84)=f2u(0);PVR(0x98)=0x00800408;PVR(0x30)=0x101;PVR(0x108)=3;PVR(0x118)=0x8040;PVR(0x110)=0x93f39;PVR(0xA0)=0x20;PVR(0xA8)=0x15D1C951;PVR(0x40)=0;
 PVR(0x50)=FB0;PVR(0x54)=FB0;
 /* region array: 20x15 tiles, opaque + translucent */
 volatile u32*r=VRAM32+REGION/4;
 *r++=0x10000000;for(int i=0;i<5;i++)*r++=0x80000000;
 for(int y=0;y<15;y++)for(int x=0;x<20;x++){int i=y*20+x;*r++=(y<<8)|(x<<2)|((x==19&&y==14)?0x80000000u:0);
  *r++=TA_OL+i*64;*r++=0x80000000u;*r++=TA_OL+300*64+i*64;*r++=0x80000000u;*r++=0x80000000u;}
}
static u32 bgT,bgB;
void frame_begin(u32 top,u32 bot){bgT=top;bgB=bot;
 PVR(0x08)=1;PVR(0x08)=0;PVR(0x124)=TA_OL;PVR(0x12C)=TA_OL+0x40000;PVR(0x128)=TA_VB;PVR(0x130)=0x3F0000;PVR(0x13C)=(14<<16)|19;PVR(0x140)=0x00020202&~0x200u|0x00100000;PVR(0x164)=TA_OL+0x20000;PVR(0x144)=0x80000000u;(void)PVR(0x144);
 REG(0xA05F6900)=0xffffffff;
}
static u32 hdrlist;
void list_begin(int list,int tex,u32 off,int lg,int add){hdrlist=list;
 u32 w[8]={0x80840000u|(list<<24)|(tex?8:0)|2|0,(4u<<29)|(0u<<27),0,0,0,0,0,0};
 w[0]=(4u<<29)|(1u<<23)|(2u<<18)|((u32)list<<24)|(tex?8:0)|2;      /* packed colour, gouraud */
 w[1]=(6u<<29)|(tex?(1u<<25):0)|(1u<<23)|0; if(list==2)w[1]|=1u<<26;
 u32 src=list==2?4:1,dst=list==2?(add?1:5):0;
 w[2]=(src<<29)|(dst<<26)|(2u<<22)|((list==2)?(1u<<20):0)|(tex?((2u<<13)|(3u<<6)|((u32)(lg-3)<<3)|(u32)(lg-3)):0);
 w[3]=tex?((1u<<27)|(1u<<26)|((TEXBASE+off)>>3)):0;   /* RGB565, not twiddled */
 send(w);}
void list_end(void){u32 w[8]={0};send(w);}
void vtxuv(float x,float y,float z,float u,float v,u32 c,int e){u32 w[8]={e?0xF0000000u:0xE0000000u,f2u(x),f2u(y),f2u(z),f2u(u),f2u(v),c,0};send(w);}
void vtx(float x,float y,float z,u32 c,int e){vtxuv(x,y,z,0,0,c,e);}
static void poll(void);
void frame_end(void){
 u32 back=cur?FB0:FB1;
 for(int g=0;!(REG(0xA05F6900)&(1u<<7))&&g<2000000;g++);
 /* background plane: one quad parameter in vram */
 volatile u32*b=VRAM32+0x0E0000/4;*b++=(6u<<29)|(1u<<23);*b++=0x20800000u|(2u<<22);*b++=0;
 float bx[3]={0,640,0},by[3]={0,0,480};for(int i=0;i<3;i++){*b++=f2u(bx[i]);*b++=f2u(by[i]);*b++=f2u(0.00001f);*b++=i==2?bgB:bgT;}
 PVR(0x8C)=(1u<<24)|(((0x0E0000u-0x0E0000u)/4)<<3);PVR(0x88)=f2u(0.00001f);
 PVR(0x20)=0x0E0000&0xF00000;PVR(0x8C)=(1u<<24)|((0x0E0000u/4)<<3);PVR(0x2C)=REGION;PVR(0x60)=back;PVR(0x64)=back;PVR(0x14)=0xffffffff;
 for(int g=0;!(REG(0xA05F6900)&4)&&g<4000000;g++);
 while((PVR(0x10C)&0x3ff)>=480);while((PVR(0x10C)&0x3ff)<480);
 PVR(0x50)=back;PVR(0x54)=back;cur^=1;frame++;poll();}
/* controller through maple DMA */
static u32 mbuf[64]__attribute__((aligned(32))),mrec[256]__attribute__((aligned(32)));static u32 buttons;
static void poll(void){u32*m=(u32*)((u32)mbuf|0xA0000000u);volatile u32*r=(u32*)((u32)mrec|0xA0000000u);
 m[0]=0x80000001u;m[1]=(u32)mrec&0x1FFFFFFF;m[2]=0x01002009u;m[3]=0x01000000u;r[0]=0xffffffff;
 REG(0xA05F6C80)=0xC3500000u;REG(0xA05F6C8C)=0x6155404F;REG(0xA05F6C10)=0;REG(0xA05F6C14)=1;REG(0xA05F6C04)=(u32)mbuf&0x1FFFFFFF;REG(0xA05F6C18)=1;
 for(int g=0;(REG(0xA05F6C18)&1)&&g<100000;g++);
 if((r[0]&0xff)==8){buttons=~r[2]&0xffff;trigR=(r[2]>>16)&255;trigL=r[2]>>24;padx=(int)(r[3]&255)-128;pady=(int)((r[3]>>8)&255)-128;}}
u32 pad(void){return buttons;}
/* AICA: looped 32-sample wave per channel */
static int snd;static void aw(u32 a,u32 v){for(int g=0;(REG(0xA05F688C)&0x11)&&g<10000;g++);REG(a)=v;}
void beep(int ch,float hz,int vol){if(!snd){snd=1;aw(0xA0702C00,REG(0xA0702C00)|1);aw(0xA0702800,0xF);for(int i=0;i<16;i++){int a=(int)(fsin(i*2*6.2831853f/32)*7000+fsin(i*6*6.2831853f/32)*1200),b=(int)(fsin((i*2+1)*6.2831853f/32)*7000+fsin((i*2+1)*3*6.2831853f/32)*1200);aw(0xA0800100+i*4,(a&0xffff)|((u32)b<<16));}}
 u32 c=0xA0700000+ch*0x80;aw(c,0x8000);if(vol<=0)return;float r=hz*32/44100.f;int o=0;while(r>=2){r/=2;o++;}while(r<1){r*=2;o--;}
 aw(c+4,0x100);aw(c+8,0);aw(c+12,31);aw(c+16,0x1f|(4<<6)|(6<<11));aw(c+20,0x0e|(10<<5));aw(c+24,((o&15)<<11)|(u32)((r-1)*1024));aw(c+28,0);aw(c+36,0xf00);aw(c+40,((255-vol)<<8)|0x24);aw(c,0xC000|0x200);}
static float cx,cy,cz,sy,cyw,sp,cp,fv;
void cam(float ex,float ey,float ez,float yaw,float pitch,float fov){cx=ex;cy=ey;cz=ez;sy=fsin(yaw);cyw=fcos(yaw);sp=fsin(pitch);cp=fcos(pitch);fv=fov;}
static V3 tocam(V3 p){float x=p.x-cx,y=p.y-cy,z=p.z-cz;float X=x*cyw-z*sy,Z=x*sy+z*cyw;V3 r={X,y*cp+Z*sp,Z*cp-y*sp};return r;}
#define NEARZ 0.15f
int proj(V3 p,float*o){V3 c=tocam(p);if(c.z<NEARZ)return 0;float w=1/c.z;o[0]=320+c.x*fv*w;o[1]=240-c.y*fv*w;o[2]=w;return 1;}
u32 shade(u32 c,float k){int a=c>>24,r=((c>>16)&255)*k,g=((c>>8)&255)*k,b=(c&255)*k;if(r>255)r=255;if(g>255)g=255;if(b>255)b=255;return((u32)a<<24)|(r<<16)|(g<<8)|b;}
u32 fogc(u32 c,float z,u32 f,float n,float fa){float t=(z-n)/(fa-n);if(t<0)t=0;if(t>1)t=1;int r=((c>>16)&255)*(1-t)+((f>>16)&255)*t,g=((c>>8)&255)*(1-t)+((f>>8)&255)*t,b=(c&255)*(1-t)+(f&255)*t;return(c&0xff000000)|(r<<16)|(g<<8)|b;}
typedef struct{V3 p;float u,v;u32 c;}CV;
static u32 mixc(u32 a,u32 b,float t){u32 o=0;for(int s=0;s<32;s+=8){int x=(a>>s)&255,y=(b>>s)&255;o|=(u32)(x+(int)((y-x)*t))<<s;}return o;}
static void poly(CV*in,int n){CV o[8];int m=0;for(int i=0;i<n;i++){CV a=in[i],b=in[(i+1)%n];int ia=a.p.z>=NEARZ,ib=b.p.z>=NEARZ;if(ia)o[m++]=a;if(ia!=ib){float t=(NEARZ-a.p.z)/(b.p.z-a.p.z);CV c={{a.p.x+(b.p.x-a.p.x)*t,a.p.y+(b.p.y-a.p.y)*t,NEARZ},a.u+(b.u-a.u)*t,a.v+(b.v-a.v)*t,mixc(a.c,b.c,t)};o[m++]=c;}}
 if(m<3)return;for(int k=0;k<m;k++){int i=(k&1)?m-1-k/2:k/2;if(k==0)i=0;float w=1/o[i].p.z;vtxuv(320+o[i].p.x*fv*w,240-o[i].p.y*fv*w,w,o[i].u,o[i].v,o[i].c,k==m-1);}}
void quad3uv(V3 a,V3 b,V3 c,V3 d,float u0,float v0,float u1,float v1,u32 k){CV q[4]={{tocam(a),u0,v0,k},{tocam(b),u1,v0,k},{tocam(c),u1,v1,k},{tocam(d),u0,v1,k}};poly(q,4);}
void quad3(V3 a,V3 b,V3 c,V3 d,u32 ca,u32 cb,u32 cc,u32 cd){CV q[4]={{tocam(a),0,0,ca},{tocam(b),0,0,cb},{tocam(c),0,0,cc},{tocam(d),0,0,cd}};poly(q,4);}
void tri3(V3 a,V3 b,V3 c,u32 ca,u32 cb,u32 cc){CV q[3]={{tocam(a),0,0,ca},{tocam(b),0,0,cb},{tocam(c),0,0,cc}};poly(q,3);}
void rect(float x,float y,float w,float h,float z,u32 c){vtx(x,y+h,z,c,0);vtx(x,y,z,c,0);vtx(x+w,y+h,z,c,0);vtx(x+w,y,z,c,1);}
static const char G[]="0:757,1:262,A:";
static const u16 F5[]={/*3x5 glyphs, 15 bits, row major: 0-9*/0x7B6F,0x2C97,0x73E7,0x73CF,0x5BC9,0x79CF,0x79EF,0x7249,0x7BEF,0x7BCF,
/*A-Z*/0x7BED,0x6BAE,0x7927,0x6B6E,0x79A7,0x79A4,0x796F,0x5BED,0x7497,0x126F,0x5BAD,0x4927,0x5FED,0x6B6D,0x7B6F,0x7BE4,0x7B79,0x7BAD,0x79CF,0x7492,0x5B6F,0x5B6A,0x5BFD,0x5AAD,0x5A92,0x72A7};
void text(float x,float y,float s,const char*t,u32 c){(void)G;for(;*t;t++,x+=4*s){int i=-1;if(*t>='0'&&*t<='9')i=*t-'0';else if(*t>='A'&&*t<='Z')i=*t-'A'+10;else if(*t=='-'){rect(x,y+2*s,3*s,s,900,c);continue;}else if(*t=='.'){rect(x+s,y+4*s,s,s,900,c);continue;}if(i<0)continue;for(int r=0;r<5;r++){int q=0;while(q<3){if((F5[i]>>(14-r*3-q))&1){int e=q;while(e<3&&((F5[i]>>(14-r*3-e))&1))e++;rect(x+q*s,y+r*s,(e-q)*s,s,900,c);q=e;}else q++;}}}}
void number(float x,float y,float s,int n,u32 c){char b[12];int i=11;b[i]=0;do{b[--i]='0'+n%10;n/=10;}while(n);text(x,y,s,b+i,c);}
void load_tex(u32 off,int size,u16(*fn)(int,int)){volatile u16*p=VRAM64+(TEXBASE+off)/2;for(int y=0;y<size;y++)for(int x=0;x<size;x++)*p++=fn(x,y);}
void*memcpy(void*d,const void*s,unsigned n){u8*a=d;const u8*b=s;while(n--)*a++=*b++;return d;}
void*memset(void*d,int v,unsigned n){u8*a=d;while(n--)*a++=v;return d;}
