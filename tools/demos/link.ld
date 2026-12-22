ENTRY(_start)
SECTIONS{ . = 0x8c010000; .text : {*(.text.start) *(.text*) *(.rodata*)} .data : {*(.data*)} .bss : {*(.bss*) *(COMMON)} /DISCARD/ : {*(.comment*) *(.note*) *(.eh_frame*)} }
