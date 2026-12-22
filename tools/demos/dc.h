// Tiny bare-metal graphics layer for the original demo programs used to test and photograph
// 128-Bit Den. Written from public hardware documentation; no SDK or library code. CC0.
#pragma once
typedef unsigned int u32; typedef unsigned short u16; typedef unsigned char u8; typedef signed short s16;
#define REG(a) (*(volatile u32*)(a))
#define PVR(o) REG(0xA05F8000u+(o))
#define VRAM32 ((volatile u32*)0xA5000000u)
#define VRAM64 ((volatile u16*)0xA4000000u)
typedef struct { float x,y,z; } V3;
void dc_init(void); void frame_begin(u32 top,u32 bot); void frame_end(void);
void list_begin(int list, int textured, u32 tex, int log2size, int additive); void list_end(void);
void vtx(float x,float y,float z,u32 argb,int eos); void vtxuv(float x,float y,float z,float u,float v,u32 argb,int eos);
u32 pad(void); extern int frame; extern signed char padx, pady; extern u8 trigL, trigR;
void beep(int ch,float hz,int vol);
float fsin(float), fcos(float), fsqrt_(float); void cam(float ex,float ey,float ez,float yaw,float pitch,float fov);
int proj(V3 p,float*o); u32 shade(u32 rgb,float k); u32 fogc(u32 rgb,float z,u32 fog,float n,float f);
void quad3(V3 a,V3 b,V3 c,V3 d,u32 ca,u32 cb,u32 cc,u32 cd); void tri3(V3 a,V3 b,V3 c,u32 ca,u32 cb,u32 cc); void quad3uv(V3 a,V3 b,V3 c,V3 d,float u0,float v0,float u1,float v1,u32 col);
void rect(float x,float y,float w,float h,float z,u32 c); void text(float x,float y,float s,const char*t,u32 c); static inline int text_w(const char*t){int n=0;while(*t++)n+=4;return n-0;}
void number(float x,float y,float s,int n,u32 c);
void load_tex(u32 off,int size,u16(*fn)(int,int)); u32 rnd(void);
