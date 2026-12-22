#include "dc.h"
int main(void){dc_init();for(;;){frame_begin(0xff204080,0xffe0a060);
 float a=frame*.02f;cam(0,1.5f,-5,0,-.25f,520);
 list_begin(0,0,0,0,0);
 V3 p[8];for(int i=0;i<8;i++){float x=(i&1)?1:-1,y=(i&2)?1:-1,z=(i&4)?1:-1;p[i]=(V3){x*fcos(a)-z*fsin(a),y,x*fsin(a)+z*fcos(a)};}
 static const u8 f[6][4]={{0,1,3,2},{5,4,6,7},{4,0,2,6},{1,5,7,3},{2,3,7,6},{4,5,1,0}};static const u32 c[6]={0xffe04040,0xff40c060,0xff4060e0,0xffe0c040,0xffe0e0e0,0xff806040};
 for(int i=0;i<6;i++)quad3(p[f[i][0]],p[f[i][1]],p[f[i][2]],p[f[i][3]],c[i],c[i],shade(c[i],.6f),shade(c[i],.6f));
 list_end();list_begin(2,0,0,0,0);text(20,20,6,"128-BIT DEN TEST",0xffffffff);if(pad()&4)rect(300,420,40,40,900,0xff00ff00);list_end();frame_end();
 if(frame%60==1)beep(0,440,200);}}
