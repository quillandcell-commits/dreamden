#include "kit.h"
/* Star Courier: weaving through a crystal belt */
static void ship(V3 o,float a,float roll){float s=fsin(roll),c=fcos(roll);
#define P(X,Y,Z) add(o,rotY((V3){(X)*c-(Y)*s,(X)*s+(Y)*c,(Z)},a))
 V3 n=P(0,0,2.2f),t=P(0,.5f,-.7f),b=P(0,-.25f,-.9f),l=P(-.6f,0,-1),r=P(.6f,0,-1),wl=P(-2.0f,-.15f,-1.3f),wr=P(2.0f,-.15f,-1.3f);T(n,t,l,0xfff4f6ff,0xffb8c4e0,0xff8090b8);T(n,t,r,0xfff4f6ff,0xffd8e0f4,0xffa0b0d0);T(n,b,l,0xff8090b8,0xff505c80,0xff505c80);T(n,b,r,0xff8090b8,0xff505c80,0xff505c80);T(t,l,r,0xffb8c4e0,0xff606c90,0xff606c90);
 V3 h=P(0,.08f,.7f);T(h,wl,l,0xffff7a3a,0xffd84a28,0xffb03a20);T(h,wr,r,0xffff9a4a,0xfff06030,0xffc04424);T(P(0,.30f,1.0f),P(-.2f,.42f,-.1f),P(.2f,.42f,-.1f),0xff60e0ff,0xff2080c0,0xff2080c0);}
int main(void){dc_init();FN=60;FF=170;FOG=0xff120a2c;for(;;){float t=frame*.012f;frame_begin(0xff0a0620,0xff2a1450);look(1.2f*fsin(t*.7f),1.5f,0,.05f*fsin(t*.5f),.1f,480);
 list_begin(0,0,0,0,0);for(int i=0;i<150;i++){float x=640*hsh(i,1),y=480*hsh(i,2),s=1+1.5f*hsh(i,3);int b=130+120*hsh(i,4)*(.7f+.3f*fsin(t*4+i));if(b>255)b=255;rect(x,y,s,s,.0009f,0xff000000|(b<<16)|(b<<8)|255);}
 float fn=FN;FN=1e4;FF=2e4;ball((V3){34,17,120},21,30,16,0xffffb070,0xff40184a,-.72f,.5f,-.48f,t*.1f);ball((V3){-52,30,130},6,14,9,0xffa8e8f0,0xff183058,-.6f,.5f,-.6f,0);
 for(int i=0;i<44;i++){float a=i*6.2831853f/44,b=(i+1)*6.2831853f/44;for(int r=0;r<3;r++){float R0=27+r*4,R1=R0+3.2f;
#define G(R,A) (V3){34+(R)*fcos(A),17+(R)*fsin(A)*.16f+(R)*fcos(A)*.30f,120+(R)*fsin(A)*.9f}
  u32 c=r==1?0xffd8a890:0xff9a6a90;quad3(G(R0,a),G(R0,b),G(R1,b),G(R1,a),shade(c,1),shade(c,1),shade(c,.6f),shade(c,.6f));}}FN=fn;FF=170;
 for(int i=0;i<46;i++){float z=hsh(i,7)*150-t*22;z-=((int)(z/150)-1)*150.f;if(z>150)z-=150;float x=(hsh(i,8)-.5f)*62,y=(hsh(i,9)-.5f)*34;if(x*x+y*y<16)x+=9;static const u32 C[4]={0xff50e8e0,0xffc070ff,0xffff70b0,0xff70a0ff};V3 o={x,y,z+2};if(i%3)gem(o,.8f+hsh(i,5),2.0f+1.5f*hsh(i,6),6,C[i&3],t*1.4f+i);else ball(o,1.2f+1.5f*hsh(i,6),8,6,0xff8a7a9a,0xff2a2040,-.6f,.6f,-.5f,t+i);}
 float sx=2.0f*fsin(t*.9f)+padx*.012f,sy=-.8f+.8f*fsin(t*1.3f)-pady*.01f;ship((V3){sx,sy,9.5f},-.25f*fcos(t*.9f),-.55f*fcos(t*.9f));
 list_end();list_begin(2,0,0,0,1);for(int i=0;i<2;i++){V3 o={sx+(i?.28f:-.28f),sy,8.4f};float l=1.6f+.5f*fsin(frame*.9f);tri3((V3){o.x-.2f,o.y,o.z},(V3){o.x+.2f,o.y,o.z},(V3){o.x,o.y,o.z-l},0xffa0f0ff,0xffa0f0ff,0x00102040);tri3((V3){o.x,o.y-.2f,o.z},(V3){o.x,o.y+.2f,o.z},(V3){o.x,o.y,o.z-l},0xff60c0ff,0xff60c0ff,0x00102040);}
 for(int i=0;i<3;i++){float z=12+((frame*3+i*40)%120);for(int s=-1;s<2;s+=2)quad3((V3){sx+s*.9f-.06f,sy,z},(V3){sx+s*.9f+.06f,sy,z},(V3){sx+s*.9f+.06f,sy,z+5},(V3){sx+s*.9f-.06f,sy,z+5},0xff40ffa0,0xff40ffa0,0x4040ffa0,0x4040ffa0);}
 for(int i=0;i<40;i++){float z=hsh(i,11)*90-t*60;z-=((int)(z/90)-1)*90.f;if(z>90)z-=90;float x=(hsh(i,12)-.5f)*40,y=(hsh(i,13)-.5f)*24;quad3((V3){x,y,z+1},(V3){x+.05f,y,z+1},(V3){x+.05f,y,z+5},(V3){x,y,z+5},0x60a0b0ff,0x60a0b0ff,0,0);}
 hud("STAR COURIER","SCORE",1200+frame*3);list_end();frame_end();if(frame%20==0)beep(0,(float[]){147,147,220,196,175,175,262,220}[frame/20%8],115);if(frame%40==10)beep(1,(float[]){587,698,880,784}[frame/40%4],185);}}
