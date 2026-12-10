# Демо-данные Altyn

Скрипт создаёт 8 демо-магазинов и 40 товаров (все 8 категорий) в Firestore проекта из `app/google-services.json`.
Для каждого магазина заводится свой демо-продавец: `altyn.demo.<key>@example.com`, пароль `AltynDemo2026!`
(другой пароль можно задать через переменную `SEED_PASSWORD`). Под этими аккаунтами можно войти в приложение
и открыть Seller Studio нужного магазина.

Пишет через обычные правила Firestore, как приложение. Фото загружает в Cloudinary.

## Запуск (PowerShell)

```powershell
cd D:\Android\labs\Altyn\seed
npm install
node seed-demo.mjs --dry-run   # проверка: что найдено, каких фото не хватает
node seed-demo.mjs             # запись в Firebase
```

Повторный запуск безопасен: магазины и товары обновляются, дубликаты не появляются.
Тексты, цены и остатки правятся в `demo-data.json`.

## Фото

Положите файлы в `seed/images` (jpg, png или webp, до 5 МБ; регистр букв не важен).
Дополнительные фото товара: `<имя>-2.jpg`, `<имя>-3.jpg` (первое фото — обложка).
Товары без фото тоже создаются; фото можно добавить позже и запустить скрипт ещё раз.
Берите фото с бесплатной лицензией, например Unsplash или Pexels.

| Магазин | Логотип и обложка | Товары |
|---|---|---|
| **Dala Skin** (KZ) | `dala-skin-logo`, `dala-skin-cover` | `dala-skin-serum`, `dala-skin-cream`, `dala-skin-balm`, `dala-skin-soap`, `dala-skin-giftset` |
| **Üy Home** (KZ) | `uy-home-logo`, `uy-home-cover` | `uy-home-pillow`, `uy-home-blanket`, `uy-home-candle`, `uy-home-runner`, `uy-home-tray` |
| **Anatolia Ceramics** (TR) | `anatolia-ceramics-logo`, `anatolia-ceramics-cover` | `anatolia-ceramics-bowl`, `anatolia-ceramics-plate`, `anatolia-ceramics-teapot`, `anatolia-ceramics-mugset`, `anatolia-ceramics-vase` |
| **Kökzhiek Style** (KZ) | `kokzhiek-style-logo`, `kokzhiek-style-cover` | `kokzhiek-style-shirt`, `kokzhiek-style-scarf`, `kokzhiek-style-bag`, `kokzhiek-style-beanie`, `kokzhiek-style-giftcard` |
| **Saule Jewelry** (KZ) | `saule-jewelry-logo`, `saule-jewelry-cover` | `saule-jewelry-earrings`, `saule-jewelry-ring`, `saule-jewelry-bracelet`, `saule-jewelry-pendant`, `saule-jewelry-box` |
| **Bala Toys** (KZ) | `bala-toys-logo`, `bala-toys-cover` | `bala-toys-yurt`, `bala-toys-camel`, `bala-toys-puzzle`, `bala-toys-blocks`, `bala-toys-babybox` |
| **Tau Sport** (KZ) | `tau-sport-logo`, `tau-sport-cover` | `tau-sport-yogamat`, `tau-sport-bottle`, `tau-sport-backpack`, `tau-sport-poles`, `tau-sport-socks` |
| **Dastarkhan Sweets** (KZ) | `dastarkhan-logo`, `dastarkhan-cover` | `dastarkhan-honey`, `dastarkhan-tea`, `dastarkhan-baursak`, `dastarkhan-kurt`, `dastarkhan-giftbox` |

## Если что-то не так

- `auth/operation-not-allowed`: включите Email/Password в Firebase Console → Authentication → Sign-in method.
- Ошибка API key: создайте Web app в Firebase Console → Project settings и запустите
  `$env:FIREBASE_API_KEY="<apiKey>"; node seed-demo.mjs`.
- `PERMISSION_DENIED`: задеплойте актуальные правила `firebase deploy --only firestore:rules`.

Галочку «проверенный бренд» ставьте вручную: Firestore → `stores/<uid>` → `isVerified` = `true`.
