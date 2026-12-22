#include "kit.h"
/* Sunset Circuit: a coast road at dusk */
static float bend(float z){return 9*fsin(z*.021f)+5*fsin(z*.047f+1);} static float hill(float z){return 2.2f*fsin(z*.03f)+1.2f*fsin(z*.071f);}
static void car(float x,float z,u32 c,float a,int br){V3 o={bend(z)+x,hill(z)+.18f,z};box(o,.95f,.42f,2.0f,a,c);V3 t=o;t.y+=.42f;box(add(t,rotY((V3){0,0,-.2f},a)),.72f,.4f,.95f,a,0xff20283c);t.y+=.4f;box(add(t,rotY((V3){0,0,-.2f},a)),.66f,.06f,.8f,a,c);
 for(int i=-1;i<2;i+=2){box(add(o,rotY((V3){i*.62f,.2f,-2.02f},a)),.24f,.13f,.03f,a,br?0xffff4030:0xffb02020);for(int j=-1;j<2;j+=2){V3 w=add(o,rotY((V3){i*.9f,-.18f,j*1.25f},a));box(w,.14f,.52f,.3f,a,0xff18181c);}}
 box(add(o,rotY((V3){0,.62f,-1.85f},a)),.9f,.07f,.2f,a,shade(c,.7f));}
int main(void){dc_init();float z=0,sp=.55f,px=0;FN=30;FF=150;FOG=0xfff09a6a;
 for(;;){sp+=(pad()&4)?.004f:0;if(trigL)sp-=.01f;if(sp<.3f)sp=.3f;if(sp>.95f)sp=.95f;z+=sp;px+=padx*.0006f+.012f*fsin(frame*.013f);if(px>2.6f)px=2.6f;if(px<-2.6f)px=-2.6f;
 frame_begin(0xff2a2a6e,0xffff9a5a);float cz=z-7.2f;float yaw=(bend(z+14)-bend(cz))/21*.9f;look(bend(cz)+px*.7f,hill(cz)+2.9f,cz,yaw,-.0f+.14f,480);
 list_begin(0,0,0,0,0);
 {V3 s={bend(cz)+yaw*150+16,hill(cz)+22,cz+148};float sn=FN;FN=1000;FF=2000;ball(s,17,24,12,0xffffe9a0,0xffff8a50,0,1,-.4f,0);FN=sn;FF=150;}
 for(int i=-1;i<17;i++){int k=(int)(z/10)+i;float a=k*10.f,b=a+10;float xa=bend(a),xb=bend(b),ya=hill(a),yb=hill(b);
  for(int h=0;h<5;h++){float t0=a+h*2,t1=t0+2,x0=bend(t0),x1=bend(t1),y0=hill(t0),y1=hill(t1);u32 rd=((k*5+h)&1)?0xff4a4a5c:0xff50505f;
   Q((V3){x0-4.4f,y0,t0},(V3){x0+4.4f,y0,t0},(V3){x1+4.4f,y1,t1},(V3){x1-4.4f,y1,t1},rd);
   u32 kb=((k*5+h)&1)?0xffe04a3a:0xfff4f0e8;for(int s=-1;s<2;s+=2)Q((V3){x0+s*4.4f,y0+.02f,t0},(V3){x0+s*5.1f,y0+.1f,t0},(V3){x1+s*5.1f,y1+.1f,t1},(V3){x1+s*4.4f,y1+.02f,t1},kb);
   if(h<2)Q((V3){x0-.12f,y0+.03f,t0},(V3){x0+.12f,y0+.03f,t0},(V3){x1+.12f,y1+.03f,t1},(V3){x1-.12f,y1+.03f,t1},0xfff8f0c0);}
  Q2((V3){xa-5.1f,ya+.05f,a},(V3){xb-5.1f,yb+.05f,b},(V3){xb-26,yb+5+7*hsh(k+1,3),b},(V3){xa-26,ya+5+7*hsh(k,3),a},0xff5f8a4a,0xff47603f);
  Q2((V3){xa-26,ya+5+7*hsh(k,3),a},(V3){xb-26,yb+5+7*hsh(k+1,3),b},(V3){xb-60,yb+16+16*hsh(k+1,5),b},(V3){xa-60,ya+16+16*hsh(k,5),a},0xff47603f,0xff6a5560);
  Q2((V3){xa+5.1f,ya+.05f,a},(V3){xb+5.1f,yb+.05f,b},(V3){xb+13,-4,b},(V3){xa+13,-4,a},0xffd9b27a,0xffe8c690);
  for(int q=0;q<5;q++){float w0=.35f*fsin(frame*.05f+q+k*.8f),w1=.35f*fsin(frame*.05f+q+(k+1)*.8f);float X=13+q*26;Q2((V3){xa+X,-3.9f+w0,a},(V3){xb+X,-3.9f+w1,b},(V3){xb+X+26,-3.9f,b},(V3){xa+X+26,-3.9f,a},q?0xff3f78a8:0xff58a0b8,0xff3f70a4);}
  if(hsh(k,9)>.25f){float tx=xa+6.6f,ty=ya-.3f,tz=a+3;float l=.35f*fsin(k*2.f);for(int s=0;s<4;s++)box((V3){tx+l*s*s*.12f,ty+s*1.1f,tz},.17f-.02f*s,1.3f,.17f-.02f*s,0,0xff9a6a48);V3 c={tx+l*1.9f,ty+4.7f,tz};for(int f=0;f<7;f++){float an=f*.9f+k;V3 m={c.x+1.3f*fcos(an),c.y+.35f,c.z+1.3f*fsin(an)},e={c.x+2.5f*fcos(an),c.y-.6f,c.z+2.5f*fsin(an)};V3 s={-.35f*fsin(an),0,.35f*fcos(an)};T(c,add(m,s),add(m,(V3){-s.x,0,-s.z}),0xff3f8f4a,0xff55a84f,0xff3a7a40);T(add(m,s),add(m,(V3){-s.x,0,-s.z}),e,0xff55a84f,0xff3a7a40,0xff6aba55);}}
  if((k&3)==0){float tx=xa-6.4f;cone((V3){tx,ya,a+5},1.3f,3.6f,7,0xff3a7550,k);cone((V3){tx,ya+1.5f,a+5},1.0f,3.2f,7,0xff478a5a,k+1);}
 }
 float r=(bend(z+2)-bend(z-2))/4;car(px,z,0xffe8443a,r-padx*.001f,trigL||0);
 static const u32 cc[4]={0xff3f8fe0,0xfff2c23c,0xff48b070,0xffe8e8f0};for(int i=0;i<4;i++){float d=z*.62f+i*43+18;float zz=z+((int)(d*0)+0)+0;float rel=(i*37+20)-(z*.38f-(int)(z*.38f/148)*148);while(rel<-12)rel+=148;zz=z+rel;if(rel<125&&(rel>9||rel<-9))car((i&1)?1.9f:-1.9f,zz,cc[i],(bend(zz+2)-bend(zz-2))/4,0);}
 hud("SUNSET CIRCUIT","KMH",(int)(sp*330));list_end();frame_end();
 if(frame%16==0)beep(0,110*(1+(frame/64%4==1)*.5f+(frame/64%4==2)*.33f),120);if(frame%32==8)beep(1,(float[]){440,523,659,587,440,392,523,494}[frame/32%8],185);}}
