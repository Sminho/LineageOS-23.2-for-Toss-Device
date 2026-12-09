# LineageOS 23.2 (Android 16) for Toss Front

**Toss Front 1.5세대(PLF01WH)** 에 **Android 16 · LineageOS 23.2** 를 GSI로 올리는 방법입니다.

> ⚠️ **PLF01WH(Toss Front 1.5세대) 기준입니다.** 다른 제품·펌웨어는 보장하지 않습니다.
>
> ⚠️ **진행 전에 모든 파티션을 반드시 백업하세요.** (순정 GPT, boot, super, uboot, trust, security 등 전부)
> 백업은 본인 책임입니다 — 본인 기기에서 직접 덤프해 보관하세요.

---

## 준비물

1. **LineageOS 20 (Android 13) 파일** — `boot.img`, `super.img`
   → 출처: [DC Inside 게시글](https://gall.dcinside.com/mgallery/board/view/?id=sunmitechnology&no=39&exception_mode=recommend&page=1)
2. **LineageOS 23.2 GSI** — [MisterZtr의 `LineageOS-23.2-*-GAPPS-EXT4-GSI` (Android 16)](https://github.com/MisterZtr/LineageOS_gsi/releases)
3. **순정 백업** — 본인 기기에서 덤프한 이미지
4. **RKDevTool v2.96** — `RKDevTool_Release_v2.96` (다운로드 후 아무 폴더에 압축 해제, `RKDevTool.exe` 실행;
   예시 경로 `C:\toss\RKDevTool_Release_v2.96\` — 본인 설치 위치에 맞게 조정. **v2.96 필수**, v3.37은 2 GiB 이미지를 거부)
5. **DriverAssitant v5.14** — `DriverAssitant_v5.14.zip` (압축 해제 후 `DriverInstall.exe`를 **관리자 권한 실행** →
   `Install Driver`, Rockusb/rockusb 드라이버 설치; 기본 `Downloads` 등 아무 곳에 받아도 됨)

---

## 빌드 (super 이미지 제작)

1. `inputs/` 폴더에 준비물을 넣는다:
   ```
   inputs/
   ├── <Android 16 GSI>.img      # LineageOS 23.2 GAPPS EXT4 GSI
   └── <LineageOS 20 super.img>  # 안드로이드 13 super (예: super.img)
   ```
2. 실행만 한다:
   ```bash
   python build_android16.py
   ```

- 결과물: `output/super-android16.img` (4 GiB) = Android 16 system + Android 13 vendor/odm, 그리고 `output/misc-clear.img` (4 MiB zeros)
- 필요 도구: `lpmake`, `lpunpack`, `debugfs`, `e2fsck`
- 폴더를 바꾸고 싶으면 `--gsi <경로>` `--a13-super <경로>` `--inputs <폴더>` `--out <출력>` 으로 지정.

system(GSI) 크기가 2 GiB super를 넘으므로 **super를 2 GiB → 4 GiB로 확장**하고, userdata 시작 위치와 GPT를 함께 재계산합니다.

---

## 파일 목록

### 결과물 (스크립트로 만듦)

- `super-android16.img` (4 GiB) — `build_android16.py`
- `misc-clear.img` — `build_android16.py`
- `gpt-primary-4g.bin`, `gpt-secondary-4g.bin` — `build_gpt.py` (순정 GPT 덤프 + 4 GiB 확장, CRC 자동 계산)

### 추가로 필요한 파일 (스크립트가 만들지 않음)

- **LineageOS 23.2 GSI** (`<Android 16 GSI>.img`) — 빌드할 때만 사용
- **LineageOS 20 `super.img`** — 빌드할 때만 사용
- **LineageOS 20 `boot.img`** — 설치할 때 사용 (Magisk 포함)

security/uboot/trust는 건드리지 않으므로, 순정 상태 기기에서 시작하면 됩니다.

## 설치

기기를 **MASKROM** 진입 → Loader 다운로드 → **RKDevTool → Advanced Function → Write by Address** 로
아래 순서대로 기록합니다. cache/metadata는 건드리지 않습니다.

| 순서 | LBA (HEX) | 할 일 | 파일 |
|---:|---|---|---|
| 1 | `0x8000` | 쓰기 | `misc-clear.img` |
| 2 | `0xC800` | 쓰기 | `boot.img` (LineageOS 20) |
| 3 | `0x1E5000` | 쓰기 | `super-android16.img` |
| 4 | `0x9E5000` | 지우기 | userdata — `0x9E5000`부터 `0x133AFC0` 섹터 (첫 부팅 때 자동 포맷) |
| 5 | `0x1D1FFDF` | 쓰기 | `gpt-secondary-4g.bin` |
| 6 | `0x0` | 쓰기 | `gpt-primary-4g.bin` |

**순서**: 쓰기/지우기를 먼저 → **GPT 마지막** (secondary → primary).

- 위 LBA는 작성자 기기 기준 예시입니다. 본인 기기의 순정 GPT/parameter 덤프에서 각 파티션 시작 LBA/크기를 확인하세요.

완료 후 재부팅 → 첫 부팅 5~15분 → **Android 16 / LineageOS 23.2**.

---

## 사후 (필요 시)

- **블루투스 음악(A2DP)이 안 되면**: [`a2dp_32bit_fix` Magisk 모듈 설치](https://gall.dcinside.com/mgallery/board/view/?id=sunmitechnology&no=42)
  (글에서 ZIP을 다운로드해 Magisk에서 설치하고 재부팅)

- **기기가 느릴 때 (RAM 2GB)**: [`PLF Virtual RAM` Magisk 모듈 설치](modules/plf-virtual-ram.zip)
  - RAM과 같은 크기(최대 약 1.5GB)의 디스크 스왑파일을 만들어, 기본 zram 스왑이 가득 찰 때 보조 메모리로 사용합니다.
  - ⚠️ **저장 공간을 1.5GB 더 사용합니다.** 이 기기는 전체 16GB 중 앱을 안 깔아도 여유가 약 6GB뿐이라,
    모듈이 `/data`에 최소 2.5GB 여유를 남기도록 크기를 자동 조절합니다. 앱 설치 공간이 줄어드는 점 유의하세요.
  - 설치: Magisk 앱 → 모듈 → 저장소에서 설치 → `plf-virtual-ram.zip` 선택 후 재부팅.
    삭제는 Magisk에서 모듈을 제거하고 재부팅하면 스왑파일도 함께 지워집니다.

- **유튜브/Play 스토어에서 "Play 프로텍트 인증을 받지 않은 기기"가 뜨면**:
  1. **GSF ID 등록**: 기기의 GSF ID(aid)를 확인합니다. 전화 앱이 있으면 `*#*#8255#*#*` 다이얼러의
     GSERVICES 화면에서 보고, 없으면 루트 셸에서
     `sqlite3 /data/user/0/com.google.android.gms/databases/gservices.db "select value from main where name='android_id';"`
     로 십진수 값을 조회해 16진수 16자리로 바꿉니다 (설정의 Android ID와는 다른 값입니다).
     [google.com/android/uncertified](https://www.google.com/android/uncertified/)에서 **기기에 로그인한 구글 계정**으로
     로그인해 Android ID 칸에 등록한 뒤 재부팅합니다.
  2. **그래도 안 되거나 재발하면 Play Integrity Fix**: Magisk 설정에서 **Zygisk를 먼저 켜고** 재부팅한 뒤,
     [PlayIntegrityFork (osm0sis)](https://github.com/osm0sis/PlayIntegrityFork/releases) ZIP을 Magisk에서 설치하고 재부팅합니다.
     모듈의 Action 버튼(autopif)으로 Pixel 지문을 갱신한 뒤 재부팅하면 인증을 통과하는 경우가 많습니다.
     ([KOWX712 inject-s 포크](https://github.com/KOWX712/PlayIntegrityFix)도 같은 계열입니다.)
  3. 설치 후에도 경고가 남으면 유튜브/Play 스토어 **캐시**를 지우고 재부팅해 재확인합니다.
  - ⚠️ Google Play 서비스의 **데이터**를 지우면 GSF ID가 새로 발급돼 위 등록이 풀립니다. 캐시만 지우세요.
  - ⚠️ autopif가 가져오는 Canary 지문에는 만료일(autopif 출력의 Estimated Expiry)이 있어, 경고가 재발하면
    지문만 다시 갱신하면 됩니다. 매일 다시 등록하는 절차는 아닙니다.

- **필요하면** 하단 내비바 양끝에 볼륨 버튼을 추가할 수 있습니다: 서명된 APK를 내려 받아 설치한 뒤
  설정 → 접근성 → "하단 볼륨 버튼"을 켜면 됩니다. ([navvol/navvol-1.0.apk](navvol/navvol-1.0.apk),
  소스는 [navvol/](navvol))
  - 내비바 좌/우 맨끝에 투명한 − / + 버튼이 표시되고, 누르면 미디어 음량이 조절됩니다.
  - 배경 밝기에 따라 기호 색이 자동으로 바뀌고(어두움=흰색, 밝음=검정), 전체화면 앱에서
    내비바가 숨겨지면 버튼도 같이 숨겨집니다.
  - 접근성 서비스는 재부팅 후에도 자동으로 다시 켜집니다. 제거는 앱 삭제만으로 충분합니다.

---

## 참고

- 원리는 단순합니다: **검증된 Android 13(LineageOS 20)의 커널/벤더를 그대로 두고,
  시스템만 Android 16 GSI로 바꾸는 것** 입니다.
- 커널(4.19.193)은 이미 BPF를 지원하므로 별도 커널 패치는 필요 없습니다.
- 순정 백업이 있으면 언제든 MASKROM으로 복구할 수 있습니다.
