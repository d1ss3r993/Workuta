<div align="center">

# WorkutaDLC

**Клиентский мод в стиле Material You Expressive для Fabric 26.3**

[![Minecraft](https://img.shields.io/badge/Minecraft-26.3-62B47A?style=for-the-badge)](https://www.minecraft.net/)
[![Fabric](https://img.shields.io/badge/Fabric_Loader-0.20.1-DBD0B4?style=for-the-badge)](https://fabricmc.net/)
[![Java](https://img.shields.io/badge/Java-25-ED8B00?style=for-the-badge)](https://adoptium.net/)
[![License](https://img.shields.io/badge/License-MIT-blue?style=for-the-badge)](LICENSE)

</div>

---

## ✨ Возможности

- **Material You Expressive UI** — тональные палитры, сезонные темы, кастомное главное меню и экран загрузки, аниме-маскоты и плавные spring-анимации.
- **Кастомный SDF-рендеринг** — RenderPearl SDF, эффекты стекла и размытия, атлас символов, target mesh и собственные шейдеры.
- **DPI-масштабирование и HUD-редактор** — перетаскиваемый HUD (`HudDragManager`), редактор чата и предпросмотр ESP.
- **Система биндов и конфигов** — гибкие режимы биндов (`BindManager`, `BindMode`) и управление конфигурациями (`ConfigManager`, `PulseConfig`).
- **Косметика и медиа** — парсер и рендерер Bedrock/Geo-моделей, плеер музыки в меню и аудиоплеер эмоций.
- **Модули и Neuro** — боевые, двигательные, визуальные и misc-модули, Discord RPC и neuro-модули.

---

## 🗂️ Структура проекта

```text
src/main/java/dev/workutadlc/
├── WorkutaDLCClient.java   # Точка входа клиента
├── bind/                   # Система биндов
├── config/                 # Управление конфигами
├── cosmetic/               # Geo-модели и рендер косметики
├── event/                  # События клиента
├── friend/                 # Список друзей
├── gui/                    # ClickGUI, редакторы HUD, главное меню
├── media/                  # Плеер музыки и эмоций
├── mixin/                  # Миксины клиента Minecraft
├── module/                 # Модули клиента
├── neuro/                  # Логика и модели neuro-модулей
├── render/                 # SDF-рендеринг, шейдеры, анимации
├── theme/                  # Палитры Material You и маскоты
└── util/                   # Общие утилиты
```

---

## 🚀 Сборка, запуск и обновление

### Требования
- **JDK 25**
- **Git**

### Клонирование
```bash
git clone https://github.com/d1ss3r993/Workuta.git
cd Workuta
```

### Сборка и тесты
```bash
# Windows
build.bat

# Или через Gradle
./gradlew test build --no-daemon
```
Собранный JAR-файл будет находиться в `build/libs/WorkutaDLC.jar`.

### Запуск клиента
```bash
# Windows
run.bat
```

### Обновление с GitHub
```bash
# Windows
update.bat
```

---

## 📄 Лицензия
Распространяется под лицензией **MIT**.
