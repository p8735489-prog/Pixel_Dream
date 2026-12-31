<div align="center">

<img src="docs/icon.png" width="128" alt="Pixel Dream">

# Pixel Dream

**Snapdragon NPU 가속을 지원하는 Android 온디바이스 AI 이미지 생성**

*CPU / GPU 추론도 지원합니다. 프롬프트와 결과물은 기기를 벗어나지 않습니다.*

<a href="README.zh-CN.md"><img src="https://img.shields.io/badge/%E7%AE%80%E4%BD%93%E4%B8%AD%E6%96%87-9aa3c7?style=for-the-badge" alt="简体中文"></a> <a href="README.md"><img src="https://img.shields.io/badge/English-9aa3c7?style=for-the-badge" alt="English"></a> <a href="README.ja.md"><img src="https://img.shields.io/badge/%E6%97%A5%E6%9C%AC%E8%AA%9E-9aa3c7?style=for-the-badge" alt="日本語"></a> <a href="README.ru.md"><img src="https://img.shields.io/badge/%D0%A0%D1%83%D1%81%D1%81%D0%BA%D0%B8%D0%B9-9aa3c7?style=for-the-badge" alt="Русский"></a> <a href="README.ko.md"><img src="https://img.shields.io/badge/%ED%95%9C%EA%B5%AD%EC%96%B4-4b5aa0?style=for-the-badge" alt="한국어"></a>

[최신 APK 다운로드](https://github.com/p8735489-prog/Pixel_Dream/releases/latest) · [변경 기록](CHANGELOG.md)

<img src="docs/screenshots/models.png" width="260" alt=""> <img src="docs/screenshots/appearance.png" width="260" alt="">

</div>

## 프로젝트 소개

오픈 소스, 무료, 비상업용. 모델은 휴대폰에서 실행되며 네트워크는 모델과 런타임 다운로드에만 사용합니다.

## 기능

- 텍스트/이미지로 생성, 인페인트, 아웃페인트, 업스케일, 동영상
- SD 1.5, SDXL, Anima 및 여러 DiT 모델, DiT LoRA
- 공식 스토어와 Hugging Face 오픈 스토어(지원 모델만 표시)
- 모델과 LoRA의 표지, 고정, 메모, 프리셋, 고정 프롬프트
- Material 3 Expressive 및 liquid glass 테마
- 简体中文, 繁體中文, English, 日本語, 한국어, Русский

## 주요 특징

### 생성과 편집

인페인트, 아웃페인트, img2img 강도, Hi-res fix, 4배 업스케일을 지원합니다. 스텝, CFG, 크기, 샘플러, 스케줄러, 시드를 조절하고 일괄 생성할 수 있습니다.

### 오픈 스토어

Hugging Face를 직접 검색하며 미러와 원본을 전환할 수 있습니다. 기기가 지원하는 safetensors 모델만 표시하고 다운로드 전에 헤더를 확인합니다. 모델 페이지 이미지를 보여주며 DiT LoRA도 검색합니다.

### LoRA 프리셋

폴더처럼 LoRA를 묶어 가중치, 이름, 표지, 고정 프롬프트를 정하고 한 번에 적용합니다. 고정과 메모도 가능합니다.

### 갤러리

날짜별로 보고, 생성 값을 확인하고, 이어서 작업하거나 저장·공유합니다.

## 지원 모델

| 종류 | 실행 | 비고 |
|---|---|---|
| SD 1.5 | NPU / CPU | img2img, 인페인트 |
| SDXL | NPU / MNN | 1024 캔버스 |
| Anima, Iris | DiT 엔진 | 오픈 스토어에서 받아 기기에서 변환 |
| FLUX, Z-Image, Krea 2, Qwen Image, MOSS 등 | DiT 엔진 | 공식 스토어. 칩과 메모리에 따라 다름 |

## 화면 구성

| 영역 | 내용 |
|---|---|
| 상단 | 모델 전환, 갤러리, 도구, 더보기 |
| 캔버스 | 결과와 마스크 칠하기 |
| 패널 | 프롬프트, 스텝, CFG, 크기, 샘플러, LoRA |
| 하단 | 모델, 스토어, 설정 |

## 요구 사항

- Android 12 이상, arm64
- NPU: SD 1.5는 Snapdragon 888 이상, SDXL은 8 Gen 3 이상
- 다른 칩은 CPU / GPU(MNN) 모델을 가져올 수 있습니다

## 시작하기

1. Releases에서 APK를 받아 설치
2. 언어와 다운로드 출처 선택
3. 스토어에서 모델을 받고 프롬프트를 입력해 생성

## 자주 묻는 질문

### 생성에 실패합니다

대화 상자에서 로그를 공유하거나 설정 → 고급에서 내보내세요. 공유 전에 내용을 확인하세요.

### 다운로드가 느립니다

중국 본토에서는 hf-mirror.com 미러를 쓰고 스레드 수를 조절하세요.

### 기존 모델을 쓸 수 있나요

Local Dream / Nightmare zip과 다른 앱 스캔을 지원합니다. 비공개 폴더는 Shizuku가 필요합니다.

## 개인정보

추론은 모두 기기에서 이루어지며 프롬프트와 이미지를 업로드하지 않습니다. 네트워크는 모델·런타임 다운로드와 오픈 스토어에 사용합니다. 모든 파일 접근 권한은 가져오기 때만 요청합니다.

## LAN API

설정 → 고급에서 켭니다. 포트 3737, 기본값 꺼짐. `Authorization: Bearer <토큰>` 필요. 평문 HTTP이므로 신뢰할 수 있는 네트워크에서만 사용하세요.

## 빌드

`main`에 push하면 GitHub Actions가 빌드, 테스트 후 서명된 APK를 배포합니다. 서명 키는 Secrets에 저장합니다.

## 감사

- 프로젝트 엔진: [Local Dream](https://github.com/xororz/local-dream)
- DiT 모델 지원: [Nightmare](https://github.com/AbrahamPaulJ/nightmare-mobile)
- UI 구성 요소 및 리소스: [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass), [Google Sans Flex](https://github.com/googlefonts/googlesans-flex), [Material Symbols](https://github.com/google/material-design-icons), [Fusion Pixel Font](https://github.com/TakWolf/fusion-pixel-font), [Source Han Serif](https://github.com/adobe-fonts/source-han-serif)

## 라이선스

[CC BY-NC 4.0, 상업적 이용 금지. NOTICE 참고.](LICENSE)
