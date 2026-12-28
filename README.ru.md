<div align="center">

<img src="docs/icon.png" width="128" alt="Pixel Dream">

# Pixel Dream

**Генерация изображений ИИ прямо на Android с ускорением Snapdragon NPU**

*Поддерживается и CPU / GPU. Запросы и работы не покидают устройство.*

<a href="README.md"><img src="https://img.shields.io/badge/%E7%AE%80%E4%BD%93%E4%B8%AD%E6%96%87-9aa3c7?style=for-the-badge" alt="简体中文"></a> <a href="README.en.md"><img src="https://img.shields.io/badge/English-9aa3c7?style=for-the-badge" alt="English"></a> <a href="README.ja.md"><img src="https://img.shields.io/badge/%E6%97%A5%E6%9C%AC%E8%AA%9E-9aa3c7?style=for-the-badge" alt="日本語"></a> <a href="README.ru.md"><img src="https://img.shields.io/badge/%D0%A0%D1%83%D1%81%D1%81%D0%BA%D0%B8%D0%B9-4b5aa0?style=for-the-badge" alt="Русский"></a> <a href="README.ko.md"><img src="https://img.shields.io/badge/%ED%95%9C%EA%B5%AD%EC%96%B4-9aa3c7?style=for-the-badge" alt="한국어"></a>

[Скачать последний APK](https://github.com/p8735489-prog/Pixel_Dream/releases/latest) · [История изменений](CHANGELOG.md)

<img src="docs/screenshots/models.png" width="260" alt=""> <img src="docs/screenshots/appearance.png" width="260" alt="">

</div>

## О проекте

Открытый код, бесплатно, некоммерчески. Модели работают на телефоне; сеть нужна только для загрузки моделей и библиотек.

## Возможности

- Текст и картинка в изображение, инпейнт, расширение кадра, апскейл, видео
- SD 1.5, SDXL, Anima и несколько моделей DiT, LoRA для DiT
- Встроенный магазин и открытый магазин Hugging Face (только поддерживаемые модели)
- Обложки, закрепление, заметки, наборы и постоянные запросы
- Темы Material 3 Expressive и liquid glass
- 简体中文, 繁體中文, English, 日本語, 한국어, Русский

## Требования

- Android 12+, arm64
- NPU: SD 1.5 — Snapdragon 888+, SDXL — 8 Gen 3+
- На других чипах можно импортировать модели CPU / GPU (MNN)

## Начало работы

1. Скачайте APK из Releases и установите
2. Выберите язык и источник загрузки
3. Скачайте модель в магазине, введите запрос и создайте

## Локальный API

Настройки → Расширенные. Порт 3737, по умолчанию выключен. Нужен `Authorization: Bearer <токен>`. Обычный HTTP: только в доверенной сети.

## Сборка

После push в `main` GitHub Actions собирает, тестирует и публикует подписанный APK. Ключи хранятся в Secrets.

## Благодарности

- Движок проекта: [Local Dream](https://github.com/xororz/local-dream)
- Поддержка DiT: [Nightmare](https://github.com/AbrahamPaulJ/nightmare-mobile)
- Компоненты и ресурсы: [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass), [Google Sans Flex](https://github.com/googlefonts/googlesans-flex), [Material Symbols](https://github.com/google/material-design-icons), [Fusion Pixel Font](https://github.com/TakWolf/fusion-pixel-font), [Source Han Serif](https://github.com/adobe-fonts/source-han-serif)

## Лицензия

[CC BY-NC 4.0, без коммерческого использования. См. NOTICE.](LICENSE)
