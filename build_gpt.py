#!/usr/bin/env python3
"""4 GiB super 레이아웃용 GPT 생성 (gpt-primary-4g.bin + gpt-secondary-4g.bin).

기존 순정 primary GPT를 읽어, super를 4 GiB로 확장하고 userdata를 뒤로 민다.
(다른 파티션 엔트리/UNIQUE GUID는 그대로 유지.)

입력: 순정 primary GPT 덤프 (gpt-primary-original.bin 또는 EFI_part.img 등).
"""
import argparse
import struct
import zlib
from pathlib import Path

SUPER_SIZE = 4 * 1024 ** 3
SUPER_NAME = "super"
USERDATA_NAME = "userdata"
ENTRY_NAME_LEN = 72


def crc32(b: bytes) -> int:
    return zlib.crc32(b) & 0xFFFFFFFF


def fix_header(header: bytes, entries: bytes) -> bytes:
    h = bytearray(header)
    hdr_size = struct.unpack_from("<I", h, 0x0C)[0]
    h[0x10:0x14] = b"\0\0\0\0"                       # header CRC 필드 비우기
    struct.pack_into("<I", h, 0x58, crc32(entries))  # partition entries CRC
    struct.pack_into("<I", h, 0x10, crc32(bytes(h[:hdr_size])))
    return bytes(h)


def read_name(e: bytes) -> str:
    return e[56:56 + ENTRY_NAME_LEN].decode("utf-16-le").split("\x00")[0]


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--stock-gpt", required=True, help="순정 primary GPT 덤프")
    ap.add_argument("--out-primary", default="gpt-primary-4g.bin")
    ap.add_argument("--out-secondary", default="gpt-secondary-4g.bin")
    ap.add_argument("--super-size", type=int, default=SUPER_SIZE, help="확장된 super 크기(bytes)")
    args = ap.parse_args()

    raw = Path(args.stock_gpt).read_bytes()
    # primary GPT 찾기: 'EFI PART' 가 LBA1(512)에 있는지, 아니면 앞에 MBR 없이 시작하는지
    if raw[512:520] == b"EFI PART":
        hdr_off, ent_off, mbr = 512, 1024, raw[:512]
    elif raw[:8] == b"EFI PART":
        hdr_off, ent_off, mbr = 0, struct.unpack_from("<Q", raw, 0x48)[0] * 512, b""
    else:
        # EFI_part.img 등: 안에서 'EFI PART' 검색
        i = raw.find(b"EFI PART")
        if i < 0:
            raise SystemExit("no 'EFI PART' found in input")
        hdr_off = i
        ent_off = hdr_off + 512
        mbr = raw[:hdr_off] if hdr_off >= 512 else raw[:512]

    header = raw[hdr_off:hdr_off + 512]
    if header[:8] != b"EFI PART":
        raise SystemExit("not a GPT header")

    num_entries = struct.unpack_from("<I", header, 0x50)[0]
    entry_size = struct.unpack_from("<I", header, 0x54)[0]
    backup_lba = struct.unpack_from("<Q", header, 0x20)[0]
    total = backup_lba + 1
    entries = bytearray(raw[ent_off:ent_off + num_entries * entry_size])

    print(f"disk total sectors: {total} ({total*512//1024**3} GiB)")
    print(f"num_entries={num_entries} entry_size={entry_size}")

    # 순정 MBR 확보 (protective MBR)
    if len(mbr) < 512 or mbr[510:512] != b"\x55\xaa":
        mbr = bytearray(512)
        struct.pack_into("<B", mbr, 446 + 4, 0xEE)
        struct.pack_into("<I", mbr, 446 + 8, 1)
        struct.pack_into("<I", mbr, 446 + 12, 0xFFFFFFFF)
        mbr[510:512] = b"\x55\xaa"
        mbr = bytes(mbr)

    # super 확장 + userdata 이동
    super_first = super_last = user_first = None
    for i in range(num_entries):
        e = entries[i * entry_size:(i + 1) * entry_size]
        name = read_name(e)
        if name == SUPER_NAME:
            super_first = struct.unpack_from("<Q", e, 32)[0]
            super_last = super_first + args.super_size // 512 - 1
            struct.pack_into("<Q", entries, i * entry_size + 40, super_last)
            print(f"super: LBA {super_first} .. {super_last} ({args.super_size//1024**3} GiB)")
        if name == USERDATA_NAME:
            user_first = i  # 인덱스 잠시 저장
    # userdata 시작을 super 끝 + 1 로
    for i in range(num_entries):
        e = entries[i * entry_size:(i + 1) * entry_size]
        if read_name(e) == USERDATA_NAME:
            ufirst = super_last + 1
            ulast = struct.unpack_from("<Q", e, 40)[0]  # 원래 last 보존
            struct.pack_into("<Q", entries, i * entry_size + 32, ufirst)
            print(f"userdata: LBA {ufirst} .. {ulast} ({ulast-ufirst+1} sectors)")

    entries = bytes(entries)
    hdr_size = struct.unpack_from("<I", header, 0x0C)[0]
    ent_sectors = num_entries * entry_size // 512
    secondary_entries_lba = total - 1 - ent_sectors

    # --- primary ---
    p = bytearray(header)
    struct.pack_into("<Q", p, 0x18, 1)                    # current_lba = 1
    struct.pack_into("<Q", p, 0x20, total - 1)            # backup_lba
    struct.pack_into("<Q", p, 0x48, 2)                    # entries_lba = 2
    primary_header = fix_header(bytes(p), entries)
    primary = mbr + primary_header + entries

    # --- secondary ---
    s = bytearray(header)
    struct.pack_into("<Q", s, 0x18, total - 1)            # current_lba
    struct.pack_into("<Q", s, 0x20, 1)                    # backup_lba = 1
    struct.pack_into("<Q", s, 0x48, secondary_entries_lba)
    secondary_header = fix_header(bytes(s), entries)
    secondary = entries + secondary_header

    Path(args.out_primary).write_bytes(primary)
    Path(args.out_secondary).write_bytes(secondary)
    print("wrote", args.out_primary, len(primary), "bytes")
    print("wrote", args.out_secondary, len(secondary), "bytes")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
