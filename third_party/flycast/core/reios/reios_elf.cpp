// Modified for 128-Bit Den by Quill and Cell LLC, December 2026. The changes are listed in DEN_CHANGES.txt.
#include "reios.h"

extern "C" {
#include <elf/elf.h>
}

#include "hw/sh4/sh4_mem.h"
#include "oslib/storage.h"

// Checks everything the loader relies on, so a damaged file is refused before the console starts.
static bool isUsableElf(const u8 *data, size_t size)
{
	if (size < sizeof(Elf32_Ehdr))
		return false;
	Elf32_Ehdr h;
	memcpy(&h, data, sizeof(h));
	// 32-bit little-endian executable for the SH4
	if (memcmp(h.e_ident, "\x7f" "ELF", 4) != 0 || h.e_ident[4] != 1 || h.e_ident[5] != 1 || h.e_machine != EM_SH)
		return false;
	if (h.e_phnum == 0 || h.e_phentsize != sizeof(Elf32_Phdr) || (u64)h.e_phoff + (u64)h.e_phnum * sizeof(Elf32_Phdr) > size)
		return false;
	bool loads = false;
	for (u32 i = 0; i < h.e_phnum; i++)
	{
		Elf32_Phdr p;
		memcpy(&p, data + h.e_phoff + i * sizeof(p), sizeof(p));
		if (p.p_type != PT_LOAD)
			continue;
		if ((u64)p.p_offset + p.p_filesz > size)
			return false;
		loads |= p.p_filesz != 0;
	}
	return loads;
}

bool reios_checkElf(const std::string& elf)
{
	hostfs::File *f = hostfs::storage().openFile(elf, "rb");
	if (f == nullptr)
		return false;
	f->seek(0, SEEK_END);
	size_t size = f->tell();
	if (size == 0 || size > 16_MB) {
		delete f;
		return false;
	}
	std::vector<u8> data(size);
	f->seek(0, SEEK_SET);
	size_t nread = f->read(data.data(), 1, size);
	delete f;
	return nread == size && isUsableElf(data.data(), size);
}

bool reios_loadElf(const std::string& elf) {

	// Through the storage layer, so files served by the frontend's VFS work too
	hostfs::File *f = hostfs::storage().openFile(elf, "rb");
	if (f == nullptr)
		return false;

	f->seek(0, SEEK_END);
	size_t size = f->tell();

	if (size == 0 || size > 16_MB) {
		delete f;
		return false;
	}

	void* elfF = malloc(size);

	f->seek(0, SEEK_SET);
	size_t nread = f->read(elfF, 1, size);
	delete f;

	elf_t elfFile;
	if (nread != size || !isUsableElf((const u8 *)elfF, nread) || elf_newFile(elfF, nread, &elfFile) != 0)
	{
		free(elfF);
		return false;
	}

	Elf32_Ehdr const *header = (const Elf32_Ehdr *)elfFile.elfFile;
	if (header->e_machine != EM_SH)
		WARN_LOG(REIOS, "Elf file is not for Hitachi SH: machine %d", header->e_machine);

	for (size_t i = 0; i < elf_getNumProgramHeaders(&elfFile); i++)
	{
		uint32_t type = elf_getProgramHeaderType(&elfFile, i);
		if (type != PT_LOAD) {
			DEBUG_LOG(REIOS, "Ignoring section %d type %d", (int)i, type);
			continue;
		}
		// Load/initialize that section
		uint64_t dest = elf_getProgramHeaderVaddr(&elfFile, i);
		size_t len = elf_getProgramHeaderFileSize(&elfFile, i);
		void *src = (u8 *)(elfFile.elfFile) + elf_getProgramHeaderOffset(&elfFile, i);
		size_t memsize = elf_getProgramHeaderMemorySize(&elfFile, i);
		if (memsize < len) {
			WARN_LOG(REIOS, "Invalid memory size for section %d: %lx", (int)i, (long)memsize);
			continue;
		}
		if (memsize == 0)
			continue;
		u8* ptr = GetMemPtr(dest, memsize);
		if (ptr == nullptr)
		{
			WARN_LOG(REIOS, "Invalid load address or size for section %d: %08lx size %lx", (int)i, (long)dest, (long)memsize);
			continue;
		}
		DEBUG_LOG(REIOS, "Loading section %d to %08lx - %08lx", (int)i, (long)dest, (long)(dest + memsize - 1));
		memcpy(ptr, src, len);
		memset(ptr + len, 0, memsize - len);
	}
	free(elfF);

	return true;
}
