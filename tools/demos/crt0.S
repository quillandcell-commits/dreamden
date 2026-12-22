 .section .text.start
 .globl _start
_start: mov.l sp_,r15
 mov.l fp_,r0
 lds r0,fpscr
 mov.l m_,r0
 jsr @r0
 nop
1: bra 1b
 nop
 .align 2
sp_: .long 0x8cf00000
fp_: .long 0x000C0001
m_: .long main
