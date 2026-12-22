#include "dc.h"
static V3 rotY(V3 p,float a){float s=fsin(a),c=fcos(a);return(V3){p.x*c-p.z*s,p.y,p.x*s+p.z*c};}
static V3 add(V3 a,V3 b){return(V3){a.x+b.x,a.y+b.y,a.z+b.z};}
static u32 FOG;static float FN,FF,EX,EY,EZ;static u32 fc(u32 c,V3 p){float x=p.x-EX,y=p.y-EY,z=p.z-EZ;return fogc(c,fsqrt_(x*x+y*y+z*z),FOG,FN,FF);}
static void Q(V3 a,V3 b,V3 c,V3 d,u32 k){quad3(a,b,c,d,fc(k,a),fc(k,b),fc(k,c),fc(k,d));}
static void Q2(V3 a,V3 b,V3 c,V3 d,u32 t,u32 u){quad3(a,b,c,d,fc(t,a),fc(t,b),fc(u,c),fc(u,d));}
static void T(V3 a,V3 b,V3 c,u32 k,u32 l,u32 m){tri3(a,b,c,fc(k,a),fc(l,b),fc(m,c));}
/* box centred on o (base at y), half sizes, yaw */
static void box(V3 o,float w,float h,float d,float a,u32 c){V3 p[8];for(int i=0;i<8;i++)p[i]=add(o,rotY((V3){(i&1)?w:-w,(i&2)?h:0,(i&4)?d:-d},a));
 Q2(p[2],p[3],p[1],p[0],shade(c,.95f),shade(c,.7f));Q2(p[7],p[6],p[4],p[5],shade(c,.75f),shade(c,.5f));Q2(p[6],p[2],p[0],p[4],shade(c,.65f),shade(c,.45f));Q2(p[3],p[7],p[5],p[1],shade(c,.85f),shade(c,.6f));Q(p[6],p[7],p[3],p[2],shade(c,1.12f));}
static void cone(V3 o,float r,float h,int n,u32 c,float tw){for(int i=0;i<n;i++){float a=i*6.2831853f/n+tw,b=(i+1)*6.2831853f/n+tw;float k=.72f+.35f*fsin(a+.9f);V3 A={o.x+r*fcos(a),o.y,o.z+r*fsin(a)},B={o.x+r*fcos(b),o.y,o.z+r*fsin(b)},t={o.x,o.y+h,o.z};T(t,A,B,shade(c,k*1.25f),shade(c,k*.8f),shade(c,k*.8f));}}
static void gem(V3 o,float r,float h,int n,u32 c,float tw){cone(o,r,h,n,c,tw);cone(o,r,-h*.8f,n,shade(c,.7f),tw);}
static void ball(V3 o,float r,int n,int m,u32 lit,u32 dark,float lx,float ly,float lz,float spin){for(int j=0;j<m;j++){float a=3.14159f*j/m,b=3.14159f*(j+1)/m;for(int i=0;i<n;i++){float p=i*6.2831853f/n+spin,q=(i+1)*6.2831853f/n+spin;V3 v[4];float k[4];float aa[4]={a,a,b,b},pp[4]={p,q,q,p};for(int t=0;t<4;t++){V3 u={fsin(aa[t])*fcos(pp[t]),fcos(aa[t]),fsin(aa[t])*fsin(pp[t])};v[t]=(V3){o.x+u.x*r,o.y+u.y*r,o.z+u.z*r};float l=u.x*lx+u.y*ly+u.z*lz;k[t]=l<0?0:l;}
 u32 cc[4];for(int t=0;t<4;t++){float w=k[t];u32 x=0xff000000;for(int s=0;s<24;s+=8){int A=(dark>>s)&255,B=(lit>>s)&255;x|=(u32)(A+(B-A)*w)<<s;}cc[t]=fc(x,v[t]);}quad3(v[0],v[1],v[2],v[3],cc[0],cc[1],cc[2],cc[3]);}}}
static void look(float x,float y,float z,float yaw,float pit,float f){EX=x;EY=y;EZ=z;cam(x,y,z,yaw,pit,f);}
static float hsh(int a,int b){u32 h=a*374761393u+b*668265263u;h=(h^(h>>13))*1274126177u;return((h^(h>>16))&1023)/1023.f;}
static void hud(const char*n,const char*l,int v){list_end();list_begin(2,0,0,0,0);rect(18,18,16+text_w(n)*4,34,800,0x70000000);text(28,26,4,n,0xffffffff);rect(470,18,160,34,800,0x70000000);text(480,29,2.5f,l,0xffffd060);number(562,26,4,v,0xffffffff);}
