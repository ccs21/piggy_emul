#!/usr/bin/env python3
"""기기(adb)에 있는 3DS 롬에서 ExeFS의 banner(CBMD)와 icon(SMDH)만 꺼내 PC 폴더에 둔다.
롬 전체를 옮기지 않고 adb exec-out dd 로 필요한 부분만 읽는다. .3ds/.cci/.cxi/.cia(평문) 지원.

사용: python banner_pull.py <기기 롬 경로>... -o <PC 폴더>
"""
import os, struct, subprocess, sys

def read(path, offset, size):
    # 512바이트 단위로 읽고 잘라낸다
    start = offset // 512
    end = (offset + size + 511) // 512
    cmd = ["adb", "exec-out", f"dd if='{path}' bs=512 skip={start} count={end - start} 2>/dev/null"]
    data = subprocess.run(cmd, capture_output=True, check=True).stdout
    cut = offset - start * 512
    return data[cut:cut + size]

def ncch_offset(path):
    head = read(path, 0, 0x200)
    if head[0x100:0x104] == b"NCSD":
        return struct.unpack_from("<I", head, 0x120)[0] * 0x200
    if head[0x100:0x104] == b"NCCH":
        return 0
    hsize, _, _, cert, tik, tmd = struct.unpack_from("<IHHIII", head, 0)
    if hsize == 0x2020:  # CIA
        align = lambda v: (v + 63) // 64 * 64
        return align(hsize) + align(cert) + align(tik) + align(tmd)
    raise ValueError("3DS 롬 형식이 아님")

def exefs(path):
    base = ncch_offset(path)
    ncch = read(path, base, 0x200)
    if ncch[0x100:0x104] != b"NCCH":
        raise ValueError("NCCH 없음(암호화된 CIA?)")
    flags = ncch[0x188:0x190]
    encrypted = not (flags[7] & 4)
    at = base + struct.unpack_from("<I", ncch, 0x1A0)[0] * 0x200
    table = read(path, at, 0x200)
    files = {}
    for i in range(10):
        name, off, size = struct.unpack_from("<8sII", table, i * 16)
        name = name.rstrip(b"\0").decode("ascii", "replace")
        if name in ("banner", "icon") and size:
            files[name] = read(path, at + 0x200 + off, size)
    return files, encrypted

def main():
    args = sys.argv[1:]
    out = args[args.index("-o") + 1]
    roms = [a for i, a in enumerate(args) if a != "-o" and (i == 0 or args[i - 1] != "-o")]
    os.makedirs(out, exist_ok=True)
    for rom in roms:
        name = os.path.splitext(os.path.basename(rom))[0]
        try:
            files, enc = exefs(rom)
            ok = files.get("banner", b"")[:4] == b"CBMD"
            for k, v in files.items():
                open(os.path.join(out, f"{name}.{k}.bin"), "wb").write(v)
            print(f"{name}: banner {len(files.get('banner', b''))}B {'CBMD 확인' if ok else '평문 아님(암호화?)'}{' (암호화 표시)' if enc else ''}")
        except Exception as e:
            print(f"{name}: 실패 {e}")

if __name__ == "__main__":
    main()
