# NetBatteryWidget v5.0 (Google Pixel UI + Прев'ю в меню + Wi-Fi SSID + Прозорість)

## Що оновлено у версії 5.0

1. **Прев'ю віджета у меню вибору віджетів (Pixel Launcher):**
   - Додано масштабований макет попереднього перегляду `android:previewLayout="@layout/widget_status_preview"` з динамічними кольорами Material You для Android 12–16 та резервне зображення `android:previewImage="@drawable/widget_preview"`.
2. **Відображення назви Wi-Fi (SSID) та прозорість фону (0–100%):**
   - Збережено всі виправлення з v4.0: читання реального SSID через `FLAG_INCLUDE_LOCATION_INFO` та налаштування прозорості фону по довгому тапу (іконка олівця) або натисканню на віджет.
