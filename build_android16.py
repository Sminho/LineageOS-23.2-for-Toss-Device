#!/usr/bin/env python3
"""Toss Front (PLF01WH) — Android 16 / LineageOS 23.2 super 이미지 빌더.

동작:
  1. 기존 LineageOS 20(Android 13) super.img에서 vendor/odm 추출
  2. vendor의 fstab을 비암호화로 패치 (patches/fstab.rk30board)
  3. lpmake로 4 GiB super 생성:
       system  = Android 16 GSI (입력)
       vendor  = 패치된 Android 13 vendor
       odm     = Android 13 odm
  4. lpunpack + e2fsck로 검증

필요 도구 (PATH에 있어야 함):
  lpmake, lpunpack  (Android build-tools)
  debugfs, e2fsck   (e2fsprogs)
"""
import argparse
import hashlib
import shutil
import subprocess
import sys
from pathlib import Path

# ---------------------------------------------------------------------------
# 이 기기(PLF01WH, Toss Front 1.5세대) 기준 상수.
# 다른 기기/펌웨어는 본인 덤프 기준으로 값을 수정하세요.
# ---------------------------------------------------------------------------
SYSTEM_SIZE = 3_446_353_920   # Android 16 GSI system.img 크기
VENDOR_SIZE = 220_258_304     # Android 13 vendor.img 크기
ODM_SIZE = 585_728            # Android 13 odm.img 크기
SUPER_SIZE = 4_294_967_296    # 4 GiB
GROUP = "rockchip_dynamic_partitions"
GROUP_SIZE = 4_290_772_992    # 4 GiB - metadata


def sha256(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for block in iter(lambda: f.read(8 << 20), b""):
            h.update(block)
    return h.hexdigest()


def run(cmd: list, check: bool = True) -> subprocess.CompletedProcess:
    print("+", " ".join(cmd))
    r = subprocess.run(cmd, capture_output=True, text=True)
    if check and r.returncode != 0:
        print(r.stdout[-3000:])
        print(r.stderr[-3000:], file=sys.stderr)
        raise SystemExit(f"command failed: {cmd[0]}")
    return r


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--gsi", required=True, help="Android 16 GSI system.img (GAPPS EXT4)")
    ap.add_argument("--a13-super", required=True, help="LineageOS 20(Android 13) super.img")
    ap.add_argument("--fstab", default="patches/fstab.rk30board", help="vendor fstab 패치 파일")
    ap.add_argument("--out", default="super-android16.img", help="출력 super 이미지")
    ap.add_argument("--work", default=".build-work", help="작업 디렉터리")
    ap.add_argument("--lpmake", default="lpmake")
    ap.add_argument("--lpunpack", default="lpunpack")
    ap.add_argument("--debugfs", default="debugfs")
    ap.add_argument("--e2fsck", default="e2fsck")
    ap.add_argument("--keep-work", action="store_true", help="작업 디렉터리 유지")
    args = ap.parse_args()

    gsi = Path(args.gsi).resolve()
    a13 = Path(args.a13_super).resolve()
    fstab = Path(args.fstab).resolve()
    out = Path(args.out).resolve()
    work = Path(args.work).resolve()

    for p in (gsi, a13, fstab):
        if not p.exists():
            print(f"missing input: {p}", file=sys.stderr)
            return 2

    if work.exists():
        shutil.rmtree(work)
    work.mkdir(parents=True)

    try:
        # 1) Android 13 super에서 vendor/odm 추출
        parts = work / "a13-parts"
        parts.mkdir()
        run([args.lpunpack, str(a13), str(parts)])
        vendor_src = parts / "vendor.img"
        odm_src = parts / "odm.img"
        if vendor_src.stat().st_size != VENDOR_SIZE:
            print(f"warning: vendor size {vendor_src.stat().st_size} != {VENDOR_SIZE}", file=sys.stderr)
        if odm_src.stat().st_size != ODM_SIZE:
            print(f"warning: odm size {odm_src.stat().st_size} != {ODM_SIZE}", file=sys.stderr)

        # 2) vendor fstab 패치 (비암호화)
        vendor = work / "vendor-patched.img"
        shutil.copyfile(vendor_src, vendor)
        cmdfile = work / "fstab-patch.cmds"
        cmdfile.write_text(
            "cd /etc\n"
            "rm fstab.rk30board\n"
            f"write {fstab} fstab.rk30board\n"
            "sif fstab.rk30board mode 0100644\n"
            "sif fstab.rk30board uid 0\n"
            "sif fstab.rk30board gid 0\n"
            "ea_set fstab.rk30board security.selinux u:object_r:vendor_configs_file:s0\n",
            encoding="ascii",
        )
        run([args.debugfs, "-w", "-f", str(cmdfile), str(vendor)])
        run([args.e2fsck, "-fy", str(vendor)])

        # 3) lpmake (4 GiB super)
        run([
            args.lpmake,
            "--metadata-size", "65536", "--metadata-slots", "2",
            "--super-name", "super", "--device", f"super:{SUPER_SIZE}",
            "--group", f"{GROUP}:{GROUP_SIZE}",
            "--partition", f"system:readonly:{SYSTEM_SIZE}:{GROUP}", "--image", f"system={gsi}",
            "--partition", f"vendor:readonly:{VENDOR_SIZE}:{GROUP}", "--image", f"vendor={vendor}",
            "--partition", f"odm:readonly:{ODM_SIZE}:{GROUP}", "--image", f"odm={odm_src}",
            "--output", str(out),
        ])

        # 4) 검증
        vroot = work / "verify"
        vroot.mkdir()
        run([args.lpunpack, str(out), str(vroot)])
        for name, src, exp in (("system", gsi, SYSTEM_SIZE), ("vendor", vendor, VENDOR_SIZE),
                               ("odm", odm_src, ODM_SIZE)):
            got = vroot / f"{name}.img"
            if got.stat().st_size != exp or sha256(src) != sha256(got):
                raise SystemExit(f"verification failed: {name}")
            run([args.e2fsck, "-fn", str(got)])
            print(f"  {name} ok ({exp:,} bytes)")

        print()
        print("DONE:", out)
        print("sha256:", sha256(out))
        return 0
    finally:
        if not args.keep_work:
            shutil.rmtree(work, ignore_errors=True)


if __name__ == "__main__":
    raise SystemExit(main())
