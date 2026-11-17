#!/usr/bin/env python3
"""Reports ELF LOAD-segment alignment of every .so inside an APK/AAB/ZIP (or a single .so / directory).

16 KB page-size support requires every PT_LOAD segment of 64-bit libraries to have p_align >= 0x4000
(and p_offset % p_align == p_vaddr % p_align). 32-bit ABIs are listed but are not subject to the 64-bit device
requirement. Exit code 0 = all 64-bit libs aligned, 1 = at least one 64-bit lib not aligned, 2 = no libs found/error.
Usage: python tools/check_elf_alignment.py <file.apk|file.aab|dir|lib.so> [...]
"""
import io, os, struct, sys, zipfile

PT_LOAD = 1
NEED = 0x4000
ABI64 = ("arm64-v8a", "x86_64")


def load_segments(data: bytes):
    if data[:4] != b"\x7fELF":
        raise ValueError("not an ELF file")
    is64 = data[4] == 2
    le = data[5] == 1
    e = "<" if le else ">"
    if is64:
        phoff, = struct.unpack_from(e + "Q", data, 0x20)
        phentsize, phnum = struct.unpack_from(e + "HH", data, 0x36)
    else:
        phoff, = struct.unpack_from(e + "I", data, 0x1C)
        phentsize, phnum = struct.unpack_from(e + "HH", data, 0x2A)
    out = []
    for i in range(phnum):
        o = phoff + i * phentsize
        if is64:
            p_type, _flags, p_offset, p_vaddr, _pa, _fs, _ms, p_align = struct.unpack_from(e + "IIQQQQQQ", data, o)
        else:
            p_type, p_offset, p_vaddr, _pa, _fs, _ms, _flags, p_align = struct.unpack_from(e + "IIIIIIII", data, o)
        if p_type == PT_LOAD:
            out.append((p_offset, p_vaddr, p_align))
    return is64, out


def check(name: str, data: bytes):
    is64, segs = load_segments(data)
    ok = bool(segs) and all(a >= NEED and (off % a if a else 1) == (va % a if a else 0) for off, va, a in segs)
    return is64, ok, sorted({a for _, _, a in segs})


def iter_inputs(paths):
    for p in paths:
        if os.path.isdir(p):
            for root, _, files in os.walk(p):
                for f in files:
                    if f.endswith(".so"):
                        fp = os.path.join(root, f)
                        yield fp, open(fp, "rb").read()
        elif zipfile.is_zipfile(p):
            with zipfile.ZipFile(p) as z:
                for n in z.namelist():
                    if n.endswith(".so"):
                        yield f"{os.path.basename(p)}!{n}", z.read(n)
        elif p.endswith(".so"):
            yield p, open(p, "rb").read()


def main(argv):
    if len(argv) < 2:
        print(__doc__); return 2
    bad64 = total = 0
    for name, data in iter_inputs(argv[1:]):
        total += 1
        try:
            is64, ok, aligns = check(name, data)
        except Exception as ex:  # malformed / not ELF
            print(f"ERROR   {name}: {ex}"); bad64 += 1; continue
        scope = "64-bit" if is64 else "32-bit (not subject to 16 KB device requirement)"
        status = "OK     " if ok else "NOT-16KB"
        print(f"{status} {name} align={[hex(a) for a in aligns]} {scope}")
        if is64 and not ok:
            bad64 += 1
    if total == 0:
        print("No .so files found"); return 2
    print(f"\n{total} libraries checked; {bad64} 64-bit libraries NOT 16 KB aligned")
    return 1 if bad64 else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
