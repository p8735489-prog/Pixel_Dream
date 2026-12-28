<div align="center">

<img src="docs/icon.png" width="128" alt="Pixel Dream">

# Pixel Dream

**Snapdragon NPU で高速化する Android 端末内 AI 画像生成**

*CPU / GPU 推論にも対応。プロンプトと作品は端末から出ません。*

<a href="README.md"><img src="https://img.shields.io/badge/%E7%AE%80%E4%BD%93%E4%B8%AD%E6%96%87-9aa3c7?style=for-the-badge" alt="简体中文"></a> <a href="README.en.md"><img src="https://img.shields.io/badge/English-9aa3c7?style=for-the-badge" alt="English"></a> <a href="README.ja.md"><img src="https://img.shields.io/badge/%E6%97%A5%E6%9C%AC%E8%AA%9E-4b5aa0?style=for-the-badge" alt="日本語"></a> <a href="README.ru.md"><img src="https://img.shields.io/badge/%D0%A0%D1%83%D1%81%D1%81%D0%BA%D0%B8%D0%B9-9aa3c7?style=for-the-badge" alt="Русский"></a> <a href="README.ko.md"><img src="https://img.shields.io/badge/%ED%95%9C%EA%B5%AD%EC%96%B4-9aa3c7?style=for-the-badge" alt="한국어"></a>

[最新 APK をダウンロード](https://github.com/p8735489-prog/Pixel_Dream/releases/latest) · [更新履歴](CHANGELOG.md)

<img src="docs/screenshots/models.png" width="260" alt=""> <img src="docs/screenshots/appearance.png" width="260" alt="">

</div>

## このプロジェクトについて

オープンソース・無料・非商用。モデルは端末上で動作し、通信はモデルとランタイムの取得のみです。

## 機能

- テキスト／画像からの生成、インペイント、アウトペイント、超解像、動画
- SD 1.5、SDXL、Anima と各種 DiT モデル、DiT LoRA
- 公式ストアと Hugging Face オープンストア（対応モデルのみ表示）
- モデルと LoRA のカバー、ピン留め、メモ、プリセット、固定プロンプト
- Material 3 Expressive と liquid glass の 2 テーマ
- 简体中文、繁體中文、English、日本語、한국어、Русский

## 動作環境

- Android 12 以上、arm64
- NPU：SD 1.5 は Snapdragon 888 以上、SDXL は 8 Gen 3 以上
- その他のチップは CPU / GPU（MNN）モデルを読み込めます

## はじめに

1. Releases から APK を入手してインストール
2. 言語とダウンロード元を選択
3. ストアでモデルを取得し、プロンプトを入力して生成

## LAN API

設定 → 詳細で有効化。ポート 3737、初期状態はオフ。`Authorization: Bearer <トークン>` が必要です。平文 HTTP のため信頼できるネットワークでのみ使用してください。

## ビルド

`main` に push すると GitHub Actions がビルド・テストし、署名済み APK を公開します。署名鍵は Secrets に保存します。

## 謝辞

- エンジン： [Local Dream](https://github.com/xororz/local-dream)
- DiT モデル対応： [Nightmare](https://github.com/AbrahamPaulJ/nightmare-mobile)
- UI コンポーネントと素材: [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass), [Google Sans Flex](https://github.com/googlefonts/googlesans-flex), [Material Symbols](https://github.com/google/material-design-icons), [Fusion Pixel Font](https://github.com/TakWolf/fusion-pixel-font), [Source Han Serif](https://github.com/adobe-fonts/source-han-serif)

## ライセンス

[CC BY-NC 4.0（商用利用不可）。詳細は NOTICE。](LICENSE)
