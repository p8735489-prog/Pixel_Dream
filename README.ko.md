<div align="center">

<img src="docs/icon.png" width="128" alt="Pixel Dream">

# Pixel Dream

**Snapdragon NPU 가속을 지원하는 Android 온디바이스 AI 이미지 생성**

*CPU / GPU 추론도 지원합니다. 프롬프트와 결과물은 기기를 벗어나지 않습니다.*

<a href="README.md"><img src="https://img.shields.io/badge/%E7%AE%80%E4%BD%93%E4%B8%AD%E6%96%87-9aa3c7?style=for-the-badge" alt="简体中文"></a> <a href="README.en.md"><img src="https://img.shields.io/badge/English-9aa3c7?style=for-the-badge" alt="English"></a> <a href="README.ja.md"><img src="https://img.shields.io/badge/%E6%97%A5%E6%9C%AC%E8%AA%9E-9aa3c7?style=for-the-badge" alt="日本語"></a> <a href="README.ru.md"><img src="https://img.shields.io/badge/%D0%A0%D1%83%D1%81%D1%81%D0%BA%D0%B8%D0%B9-9aa3c7?style=for-the-badge" alt="Русский"></a> <a href="README.ko.md"><img src="https://img.shields.io/badge/%ED%95%9C%EA%B5%AD%EC%96%B4-4b5aa0?style=for-the-badge" alt="한국어"></a>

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

## 요구 사항

- Android 12 이상, arm64
- NPU: SD 1.5는 Snapdragon 888 이상, SDXL은 8 Gen 3 이상
- 다른 칩은 CPU / GPU(MNN) 모델을 가져올 수 있습니다

## 시작하기

1. Releases에서 APK를 받아 설치
2. 언어와 다운로드 출처 선택
3. 스토어에서 모델을 받고 프롬프트를 입력해 생성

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
