"""Check the APK offsets and ELF load segments of Android 64-bit libraries."""
import struct
import sys
import zipfile

PAGE = 16384


def check_alignment(apk):
    checked = 0
    with zipfile.ZipFile(apk) as archive, open(apk, "rb") as raw:
        for entry in archive.infolist():
            name = entry.filename
            if not name.startswith(("lib/arm64-v8a/", "lib/x86_64/")) or not name.endswith(".so"):
                continue
            if entry.compress_type == zipfile.ZIP_STORED:
                raw.seek(entry.header_offset + 26)
                filename_size, extra_size = struct.unpack("<HH", raw.read(4))
                if (raw.tell() + filename_size + extra_size) % PAGE:
                    raise SystemExit(f"{name}: unaligned APK offset")
            elf = archive.read(entry)
            if not elf.startswith(b"\x7fELF\x02\x01"):
                raise SystemExit(f"{name}: expected little-endian ELF64")
            phoff, = struct.unpack_from("<Q", elf, 32)
            size, count = struct.unpack_from("<HH", elf, 54)
            loads = 0
            writable_ends = []
            relro_ends = []
            for i in range(count):
                kind, flags, offset, addr, memsz, align = struct.unpack_from(
                    "<IIQQ16xQQ", elf, phoff + i * size
                )
                if kind == 1:  # PT_LOAD
                    if align < PAGE or align % PAGE or (addr - offset) % PAGE:
                        raise SystemExit(f"{name}: incompatible PT_LOAD {i} (align={align})")
                    loads += 1
                    if flags & 2:  # PF_W
                        writable_ends.append((addr, addr + memsz))
                elif kind == 0x6474E552:  # PT_GNU_RELRO
                    relro_ends.append(addr + memsz)
            # Older linkers put writable globals immediately after RELRO in
            # one segment. Rounding mprotect up to 16 KB makes them read-only.
            for end in relro_ends:
                if end % PAGE and any(start <= end < stop for start, stop in writable_ends):
                    raise SystemExit(f"{name}: writable segment extends past unaligned RELRO")
            if not loads:
                raise SystemExit(f"{name}: missing PT_LOAD")
            checked += 1
    if not checked:
        raise SystemExit("No 64-bit native libraries found")
    print(f"16 KB alignment OK for {checked} libraries in {apk}")


if __name__ == "__main__":
    check_alignment(sys.argv[1])
