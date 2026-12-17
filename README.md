# CollabDraw Android

## Адрес сервера

Адрес сервера, используемый при сборке по умолчанию, задаётся в файле
[api.properties](api.properties):

```properties
API_BASE_URL=https://89.125.41.106.sslip.io/
```

Чтобы переключить приложение на другой сервер, измените значение
`API_BASE_URL` и пересоберите APK.

Для разовой сборки под другой сервер файл менять не нужно:

```powershell
# Локальный сервер
.\gradlew.bat assembleDebug -PAPI_BASE_URL=http://192.168.1.68:4000/

# Облачный сервер
.\gradlew.bat assembleDebug
```

Адрес можно передать и через `local.properties`. Приоритет источников:

1. параметр Gradle `-PAPI_BASE_URL=...`;
2. `api.properties`;
3. `local.properties`;
4. `http://10.0.2.2:4000/` (эмулятор Android).

Слэш в конце адреса добавляется автоматически.

Готовый APK:

```text
app/build/outputs/apk/debug/app-debug.apk
```
