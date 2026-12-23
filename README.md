# MeLauncher

Кастомный пиксельный лаунчер Minecraft со встроенной Java 21, поддержкой аккаунтов Ely.by, модов Modrinth с автозагрузкой зависимостей и кастомными сборками.

![MeLauncher](web/public/screenshot.jpg)

## Возможности
- **Встроенная Java 21**: автономная сборка для Windows со встроенным OpenJDK runtime — не требует отдельной установки Java.
- **Поддержка аккаунтов**: вход через Ely.by с кнопкой показа пароля и оффлайн-режим.
- **Моды и модпаки**: интеграция с каталогом Modrinth с автоматическим скачиванием обязательных зависимостей.
- **Кастомный пиксельный инсталлятор**: пошаговый GUI-установщик с выбором папки и созданием ярлыков.

## Установка

### Windows
Скачайте архив `MeLauncher-Windows-Setup.zip` из [Releases](https://github.com/d8739486-lang/MeLauncher/releases), распакуйте и запустите `Setup.exe`.

### Linux
```bash
# Ubuntu / Debian / Linux Mint
curl -sSL -O https://github.com/d8739486-lang/MeLauncher/releases/latest/download/melauncher_1.0.0_amd64.deb

# Arch Linux / Universal JAR
curl -sSL -O https://github.com/d8739486-lang/MeLauncher/releases/latest/download/MeLauncher.jar && java -jar MeLauncher.jar
```
