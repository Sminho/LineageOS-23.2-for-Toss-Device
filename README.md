# LineageOS 23.2 for Toss Device

> SUNMI **Toss Front**(RK3399) 기기에 **Android 16 · LineageOS 23.2 (GAPPS EXT4)** 를 설치하는 전체 과정을 정리한 문서입니다.
>
> ⚠️ 본 가이드는 범용 GSI 설치 방법과 그 과정에서 얻은 기술적 교훈을 공개하기 위한 것입니다.
> 특정 기기의 일련번호, 개인 정보, 순정 백업 이미지 등은 포함하지 않습니다.

---

## 1. 개요

| 항목 | 내용 |
|---|---|
| 대상 기기 | SUNMI Toss Front (보드 `p681x`, RK3399) |
| 순정 상태 | Android 11 (LineageOS 18.1), 커널 `4.19.193` |
| 목표 | **Android 16 · LineageOS 23.2 (GAPPS EXT4)** |
| 결과 | ✅ 부팅 성공 (Android 16 / SDK 36) |

---

## 2. 사전 조사에서 확인한 핵심 사실

1. **커널은 이미 BPF 내장** — `CONFIG_BPF=y`, `CONFIG_BPF_SYSCALL=y`, `CONFIG_CGROUP_BPF=y`.
   → Android 12+용 **BPF shim 패치는 불필요**(오히려 유해). 이전 실패의 주요 원인.

2. **"A/B only" GSI의 의미** — GSI 세계에서 `b` = **system-as-root**.
   이 기기는 `super`(동적 파티션) 구조의 system-as-root라서 `bgN` 계열이 **맞는 선택**.
   (A/B 슬롯이 없는 A-only 기기여도 무관)

3. **VNDK 30 = Android 11 벤더** — `ro.vndk.version=30`.
   MisterZtr GSI에 `com.android.vndk.v30.apex` + `system/etc/selinux/mapping/30.0.cil`이
   포함되어 있어 Android 11 벤더와 호환됨.

4. **Android 13 성공 빌드(LineageOS 20)를 베이스로 재사용** — 해당 빌드의
   커널/벤더/odm(빌드 761)을 그대로 쓰고, 시스템만 Android 16 GSI로 교체하는 것이 핵심.

---

## 3. 준비물

| 항목 | 설명 |
|---|---|
| LineageOS GSI | MisterZtr의 `LineageOS-23.2-20260524-GAPPS-EXT4-GSI` |
| Android 13 boot.img | 검증된 커널(4.19.193-ab761) + Magisk 포함, 재사용 |
| Android 13 super.img | ab761 vendor/odm 추출용 |
| 순정 백업 | 복구용 (본인만 보관) |

> GSI 확인 사항: Android 16 / SDK 36 / LineageOS 23.2 / 보안패치 2026-05-01,
> GAPPS 포함. `arm64_bgN4` = arm64 + system-as-root + GAPPS + EXT4.

---

## 4. 빌드 과정 (4 GiB super 제작)

### 4-1. vendor fstab 패치 (비암호화)
ab761 vendor의 `/etc/fstab.rk30board`에서 userdata 라인의
`fileencryption=software`, `checkpoint=block` 제거 (미리 포맷한 plain ext4 userdata와 맞춤).
`product`/`system_ext` 라인은 이미 없음.

### 4-2. lpmake
```
lpmake --metadata-size 65536 --metadata-slots 2 \
  --super-name super --device super:4294967296 \
  --group rockchip_dynamic_partitions:4290772992 \
  --partition system:readonly:3446353920:rockchip_dynamic_partitions \
    --image system=<GSI.img> \
  --partition vendor:readonly:220258304:rockchip_dynamic_partitions \
    --image vendor=<vendor-patched.img> \
  --partition odm:readonly:585728:rockchip_dynamic_partitions \
    --image odm=<odm.img> \
  --output super.img
```

### 4-3. GPT (4 GiB 레이아웃)

| 파티션 | 시작 LBA | 크기 |
|---|---|---|
| super | `0x1E5000` (1,986,560) | 8,388,608 sectors (4 GiB) |
| userdata | `0x9E5000` (10,375,168) | 20,164,544 sectors (≈9.62 GiB) |
| secondary GPT | `0x1D1FFDF` (30,539,743) | — |

---

## 5. 플래시 과정

### 5-1. 도구/드라이버 (중요)

| 도구 | 드라이버 | 상태 |
|---|---|---|
| RKDevTool GUI | `rockusb.sys` | ✅ 사용 (LBA 제한 없음) |
| rkdeveloptool | WinUSB | ❌ 16-bit LBA 쓰기 버그 (아래 참고) |

> **rkdeveloptool 주의**: `wl`(Write LBA)이 **LBA 65536(`0x10000`, 32 MiB) 이상을 쓰지 못하는
> 16-bit 버그**가 있음. boot/super/userdata가 모두 그 위에 있어서 사용 불가.
> → **RKDevTool GUI의 "Write by Address"로 진행.**

드라이버 전환:
- rkdeveloptool 시도 시 **Zadig**로 `Rockusb Device(2207:330C)` → `WinUSB` 변경.
- RKDevTool 사용 시 **DriverAssitant**(`DriverInstall.exe`)로 `rockusb.sys` 복원.

### 5-2. 플래시 절차 (Write by Address)

1. 기기 **MASKROM** 진입 → `Found One MASKROM Device`
2. Loader 다운로드(`rk3399_loader_*.bin`) → `Found One LOADER Device`
3. **Advanced Function → Write by Address** 에서 아래 순서대로 기록.

| 순서 | LBA (HEX) | 내용 |
|---:|---:|---|
| 1 | `0x2000` | security (부트로더 복원) |
| 2 | `0x4000` | uboot (부트로더 복원) |
| 3 | `0x6000` | trust (부트로더 복원) |
| 4 | `0x8000` | misc |
| 5 | `0xC800` | boot |
| 6 | `0x11C800` | cache |
| 7 | `0x1DC800` | metadata |
| 8 | `0x1E5000` | super (4 GiB) |
| 9 | `0x9E5000` | userdata (또는 erase) |
| 10 | `0x1D1FFDF` | GPT secondary |
| 11 | `0x0` | GPT primary |

> ⚠️ 위 LBA 값은 **작성자 기기 기준 예시**입니다. 반드시 **본인 기기의 순정 GPT/parameter 덤프**에서
> 각 파티션의 시작 LBA/크기를 확인해 사용하세요. (기기·펌웨어 빌드별로 값이 다를 수 있음)

**순서 규칙**: 1~3(부트로더) → 4~9(데이터) → 10→11(GPT 마지막).

> **userdata는 erase 가능**: `0x9E5000`부터 `0x133AFC0` 섹터를 erase 하면
> 첫 부팅 때 Android가 알아서 포맷(벤더 fstab에 `formattable`).

---

## 6. 사후 설정

- **블루투스 A2DP** (음악 재생 안 될 때): `a2dp_32bit_fix` Magisk 모듈 설치.
  (32-bit A2DP HAL + 오디오 정책 + SELinux + AP6255 NVRAM)
- **볼륨 버튼**: 물리 버튼이 없는 기기라 커스텀 빌드에는 네비바 볼륨 ±가 있었으나 GSI에는 없음.
  설정→시스템→버튼에서 추가 버튼 확인, 또는 서드파티 앱 사용.
- 첫 부팅 시 "Speech & recognition" 1회성 크래시는 무시 가능.

---

## 7. 복구 방법

- **MASKROM 진입**: 부트로더 손상 시 자동 진입, 또는 `BOOT - VCC_1V8` 숏트.
- **순정 백업**: 본인이 사전에 백업한 이미지로 복원 (본인만 보관).

---

## 8. 알려진 이슈 / 교훈

| 이슈 | 내용 | 대응 |
|---|---|---|
| rkdeveloptool 16-bit 버그 | LBA ≥ 0x10000 쓰기 불가 | RKDevTool 사용 |
| 대용량 쓰기 | rkdeveloptool 단일 대용량 쓰기가 ~7 MiB에서 끊김 | RKDevTool Write by Address |
| 드라이버 충돌 | rockusb ↔ WinUSB | Zadig / DriverAssitant로 전환 |
| 테스트 쓰기 실수 | 빈 구간으로 오인한 영역에 쓴 테스트 데이터가 부트로더를 덮어씀 | MASKROM 복구 + 부트로더 복원 |

> **주의**: 쓰기 테스트는 반드시 **확실히 비어있는 영역**에서만 할 것.
> 일부 낮은 LBA 구간은 security/uboot/trust(8192~32767)와 겹친다.

---

## 부록: 파티션 레이아웃 확인 방법

> ⚠️ 파티션 레이아웃(시작 LBA/크기)은 **본인 기기의 순정 백업을 기준으로** 확인하세요.
> 아래는 참고용 예시이며, 기기·펌웨어 빌드별로 값이 다를 수 있습니다.

파티션 시작 LBA/크기는 **본인 기기의 순정 GPT(또는 `parameter` 파일) 덤프**에서 추출합니다.

- **GPT 백업**: 순정 `EFI_part`(또는 전체 디스크 덤프)에서 primary/secondary GPT 추출
- **`parameter` 파일**: RKDevTool/Rockchip 도구가 쓰는 파티션 정의 텍스트

각 파티션의 시작 LBA를 확정한 뒤, 위 플래시 표의 LBA를 **본인 기기 값으로 교체**해 사용하세요.
특히 `super`를 확장할 때는 **userdata 시작 위치와 secondary GPT 위치**를 반드시 재계산해야 합니다.

### 참고용 예시 (작성자 기기 기준)

| 파티션 | 시작 LBA | 크기(sectors) |
|---|---:|---:|
| security | 8,192 | 8,192 |
| uboot | 16,384 | 8,192 |
| trust | 24,576 | 8,192 |
| misc | 32,768 | 8,192 |
| dtbo | 40,960 | 8,192 |
| vbmeta | 49,152 | 2,048 |
| boot | 51,200 | 81,920 |
| recovery | 133,120 | 245,760 |
| backup | 378,880 | 786,432 |
| cache | 1,165,312 | 786,432 |
| metadata | 1,951,744 | 32,768 |
| baseparameter | 1,984,512 | 2,048 |
| super | 1,986,560 | (순정 4,194,304 / 확장 8,388,608) |
| userdata | (순정 6,180,864 / 확장 10,375,168) | — |
