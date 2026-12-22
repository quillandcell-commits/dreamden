// Added for 128-Bit Den by Quill and Cell LLC, December 2026. GPL-2.0-or-later, like the rest of Flycast.
//
// 1. den_disc_info(): reads what a disc says about itself, without starting it: the product code
//    and title from its header, and the small label picture (0GDTEX.PVR) many discs carry.
// 2. Network lock: this build never goes online. Every way of opening a connection that is linked
//    into the core ends here (see --wrap in CMakeLists.txt) and fails.
#include "types.h"
#include "imgread/common.h"
#include "imgread/isofs.h"
#include <cerrno>
#include <cstring>
#include <libretro.h>
#include <memory>
#ifndef _WIN32
#include <netdb.h>
#endif

static void copyText(char *out, const u8 *in, size_t len)
{
	size_t n = 0;
	for (size_t i = 0; i < len; i++)
		out[n++] = in[i] >= 32 && in[i] < 127 ? (char)in[i] : ' ';
	while (n > 0 && out[n - 1] == ' ')
		n--;
	out[n] = '\0';
}

// code: 11+ bytes, title: 129+ bytes. Returns the picture's size in bytes (0 = none), or -1 if
// this isn't a readable disc. Call only while no game is loaded.
extern "C" RETRO_API int den_disc_info(const char *path, char *code, char *title, unsigned char *art, int artCapacity)
{
	code[0] = title[0] = '\0';
	try {
		std::unique_ptr<Disc> disc(OpenDisc(path));
		if (disc == nullptr || disc->tracks.empty())
			return -1;
		u8 header[2048] {};
		disc->ReadSectors(disc->GetBaseFAD(), 1, header, 2048);
		if (memcmp(header, "SEGA ", 5) != 0)
			return -1;
		copyText(code, header + 0x40, 10);
		copyText(title, header + 0x80, 128);

		IsoFs iso(disc.get());
		std::unique_ptr<IsoFs::Directory> root(iso.getRoot());
		if (root == nullptr)
			return 0;
		std::unique_ptr<IsoFs::Entry> entry(root->getEntry("0GDTEX.PVR"));
		if (entry == nullptr || entry->isDirectory())
			return 0;
		IsoFs::File *file = (IsoFs::File *)entry.get();
		if (file->getSize() < 16 || file->getSize() > (u32)artCapacity)
			return 0;
		return (int)file->read(art, file->getSize());
	} catch (const std::exception& e) {
		return -1;
	}
}

#ifndef _WIN32
extern "C" {
int __wrap_socket(int, int, int) { errno = EACCES; return -1; }
int __wrap_getaddrinfo(const char *, const char *, const struct addrinfo *, struct addrinfo **res) { *res = nullptr; return EAI_FAIL; }
struct hostent *__wrap_gethostbyname(const char *) { return nullptr; }
}
#endif
