# Altyn: что сделала Dev 2 и что осталось Dev 1

> Этот файл для Dev 1 (Анжелина) и её ИИ-помощника. Это ответ на `DEV2_README.md`. Прочитай целиком перед правками.
> Автор: Dev 2. Дата: 10.12.2026. Ветка: `integration/frontend-backend`.

---

## 0. Коротко

- Все пункты P0 и P1 из `DEV2_README.md` выполнены и проверены на эмуляторе.
- Выбран **вариант B**: Firebase остаётся на тарифе **Spark**, Cloud Functions **не используются**. Заказы, отмена и отзывы идут транзакциями Firestore с клиента. Тариф Blaze подключить не получилось: Google потребовал предоплату $30 с казахстанской карты.
- В каталоге **8 демо-магазинов и 40 товаров** во всех 8 категориях.
- Seller Studio переведена на ru / kk / en.
- Для P2 готов бэкенд (подписки, сторис, публичные отзывы, доставка и оплата в заказе), осталось подключить UI. Это твоя часть, подробности в п. 3.
- **Сигнатуры функций `ShopViewModel`, которые вызывает UI, не менялись.** Новые параметры только необязательные, текущий код компилируется без правок.

---

## 1. Что сделала Dev 2 (сводка)

### 1.1. Чек-лист из `DEV2_README.md`

| Пункт | Статус | Комментарий |
|---|---|---|
| `git pull`, проект собирается | ✅ | |
| Правила задеплоены, магазин создаётся без `PERMISSION_DENIED` | ✅ | `firebase deploy --only firestore:rules` |
| Решить A или B | ✅ **B** | Blaze требует предоплату $30, проект остался на Spark |
| Функции задеплоены (вариант A) | не нужно | Папка `functions/` осталась в репозитории как задел, но не используется |
| Заказ проходит и виден в «Мои заказы» | ✅ | Проверено: `4242…` + `1234` даёт успех, `4000 0000 0000 0002` даёт отказ |
| Статус до `DELIVERED`, отзыв, рейтинг | ✅ | Рейтинг товара и магазина пересчитывается |
| Демо-данные: 6–8 магазинов, по 4–6 товаров, 8 категорий | ✅ | 8 магазинов × 5 товаров, скрипт `seed/` |
| `Store`: `coverUrl`, `accentColor`, `country`, `isVerified` + правила + Seller Studio + `ShopProduct` | ✅ | Галочка `isVerified` стоит у нескольких магазинов |
| P2: подписки | 🟡 | Бэкенд готов, нужен UI (п. 3.3) |
| P2: сторис | 🟡 | Поле и метод готовы, нужен UI (п. 3.6) |
| P2: доставка и оплата в заказе | 🟡 | Бэкенд готов, нужно поменять 2 вызова (п. 2.1) |
| P2: публичные отзывы | 🟡 | Чтение открыто, нужен список на экране товара (п. 3.4) |
| P2: коды ошибок вместо текстов | ❌ | Не делали, затрагивает UI (п. 4) |
| P2: локализация Seller Studio | ✅ | ru / kk / en, 120 ключей `seller_*` |

### 1.2. Вариант B: как теперь устроены заказы

- **`OrderRepository.createOrders`** — одна транзакция Firestore:
  1. читает корзину `carts/{uid}`, затем актуальные товары и магазины;
  2. проверяет `isActive` и остатки; **цены берутся из товаров**, а не из корзины;
  3. создаёт **по заказу на каждого продавца**, списывает `stock` и увеличивает `orderCount`;
  4. очищает корзину.
- **`OrderRepository.cancelOrder`** — покупатель отменяет свой заказ в статусе `PENDING`, остатки возвращаются.
- **`ReviewRepository.addReview`** — транзакция: заказ должен быть `DELIVERED` и содержать товар. Создаётся отзыв `reviews/{orderId}_{productId}` и пересчитываются `rating` и `reviewCount` у товара и магазина.
- В новых заказах есть поле `productIds` (по нему правила проверяют отзыв).
- **Правила Firestore** разрешают покупателю только узкие изменения:
  - у товара меняются только `stock` и `orderCount`, вместе и на одну величину, так что из ничего остаток не добавить;
  - рейтинг меняется только вместе с новым отзывом на доставленный заказ;
  - отменить можно только свой заказ в `PENDING`.
- **Ограничение, о котором стоит сказать на защите:** сумму заказа правила проверяют только как «число ≥ 0» и «товары + доставка», то есть клиенту здесь доверяем. При варианте A это считал бы сервер.

### 1.3. Витрина магазина (P1)

- `Store`: `coverUrl`, `accentColor` (`#RRGGBB`), `country` (ISO, `KZ`), `isVerified` (ставится только вручную в консоли), `stories` (список URL, до 20).
- `ShopProduct`: `storeCoverUrl`, `storeAccentColor`, `storeCountry`, `storeVerified`, `storeStories`. Заполняются в `loadProducts()`, у всех есть значения по умолчанию.
- Seller Studio → «Профиль магазина»: загрузка обложки (Cloudinary), HEX-цвет с образцом, страна. На экране **создания** магазина этих полей нет, они задаются сразу после создания.

### 1.4. Демо-данные (`seed/`)

- Скрипт `seed/seed-demo.mjs` создаёт продавцов, магазины и товары через обычные правила и загружает фото в Cloudinary. Повторный запуск не создаёт дубликатов.
- Данные лежат в `seed/demo-data.json`: придуманные бренды, ни один не копирует реальный. Фото лежат локально в `seed/images` и в git не попадают.
- У каждого магазина свой аккаунт продавца, пароль у всех `AltynDemo2026!`:

| Магазин | Страна | Логин |
|---|---|---|
| Dala Skin (косметика) | KZ | `altyn.demo.dala-skin@example.com` |
| Üy Home (дом) | KZ | `altyn.demo.uy-home@example.com` |
| Anatolia Ceramics (керамика) | TR | `altyn.demo.anatolia-ceramics@example.com` |
| Kökzhiek Style (одежда) | KZ | `altyn.demo.kokzhiek-style@example.com` |
| Saule Jewelry (украшения) | KZ | `altyn.demo.saule-jewelry@example.com` |
| Bala Toys (детям) | KZ | `altyn.demo.bala-toys@example.com` |
| Tau Sport (спорт) | KZ | `altyn.demo.tau-sport@example.com` |
| Dastarkhan Sweets (еда) | KZ | `altyn.demo.dastarkhan@example.com` |

### 1.5. Локализация Seller Studio

- В конец всех трёх `strings.xml` (`values`, `values-kk`, `values-en`) добавлен блок `<!-- Seller Studio (Dev 2) -->` с ключами `seller_*`.
- **Твои ключи не переименовывались и не менялись.** Переиспользованы только `cancel`, `save`, `delete`, `close`, `confirm` и `cat_*`.
- Тексты в разметке Seller Studio (`fragment_seller_studio.xml`, `fragment_add_product.xml`, `fragment_create_store.xml`, `fragment_edit_store_profile.xml`) заменены на `@string/...`.
- **Категории:** Seller Studio показывает названия на языке интерфейса, а в Firestore сохраняет **код** (`beauty`, `home`, `style`, `gifts`, `jewelry`, `kids`, `sport`, `food`). `categoryLabel` понимает и коды, и старые русские названия, поэтому `ShopProduct.category` по-прежнему равен русскому названию («Спорт» и так далее), и **твой перевод категорий не ломается**.

### 1.6. Мелкие исправления

- Цена в карточке товара в Seller Studio: было «3700.0 ₸», стало «3 700 ₸».
- Исправлены устаревшие комментарии про «Spark без функций» и «только Cloud Function».

---

## 2. P0 для Dev 1: сделать обязательно

### 2.1. Передать доставку и оплату в заказ (2 строки)

Бэкенд готов: `checkoutWithFirestore` получил необязательные параметры, итог заказа считается как товары + доставка. Если в корзине несколько магазинов, доставка добавляется только к первому заказу. Пока UI их не передаёт, заказы создаются как раньше, без этих данных.

`ui/ShoppingFlowFragments.kt` (оплата при получении), где сейчас `model.checkoutWithFirestore(addr)`:
```kotlin
val orders = model.checkoutWithFirestore(
    addr,
    deliveryMethod = if (courier) "COURIER" else "PICKUP",
    deliveryFee = fee(),
    paymentMethod = "CASH_ON_DELIVERY"
)
```

`ui/DemoPayment.kt` (оплата картой), где сейчас `model.checkoutWithFirestore(address)`:
```kotlin
val orders = model.checkoutWithFirestore(
    address,
    deliveryMethod = if (deliveryFee > 0) "COURIER" else "PICKUP",
    deliveryFee = deliveryFee,
    paymentMethod = "CARD"
)
```

Допустимые коды: `COURIER` / `PICKUP` и `CARD` / `CASH_ON_DELIVERY`. Стоимость доставки от 0 до 10 000, а для `PICKUP` она должна быть 0. Другие значения отклонят правила.

**Проверка:** заказ с курьером и картой → в Seller Studio у заказа видна строка «Доставка: Курьер · Оплата: Картой онлайн», сумма с доставкой (3 700 + 1 500 = 5 200 ₸).

### 2.2. Каталог обновляется только при запуске приложения

`ShopViewModel.loadProducts()` вызывается в `init`, поэтому новые товары (например, добавленные продавцом) видны только после перезапуска приложения. Стоит добавить обновление на главной или в Explore: pull-to-refresh, вызов `model.loadProducts()` в `onResume` или и то и другое.

### 2.3. Ключ OpenAI

Ключ из `local.properties` попал на скриншот. Его нужно отозвать в кабинете OpenAI и выпустить новый: у того, кто собирает APK для защиты. Поставь лимит расходов (Settings → Limits). В коде ничего менять не нужно.

---

## 3. P1 для Dev 1: подключить готовый бэкенд

### 3.1. Витрина магазина

Поля в `ShopProduct`, у всех есть значения по умолчанию:

| Поле | Тип | Что показать |
|---|---|---|
| `storeCoverUrl` | `String` | Обложка бренда (пусто: твой фон по умолчанию) |
| `storeAccentColor` | `String` | `#RRGGBB` или пусто. `Color.parseColor` только если не пусто |
| `storeCountry` | `String` | ISO-код (`KZ`, `TR`) или пусто, например флаг или подпись страны |
| `storeVerified` | `Boolean` | Галочка «проверенный бренд» |
| `storeStories` | `List<String>` | URL сторис, см. п. 3.6 |

Данные уже есть: у демо-магазинов заполнены цвет и страна, у некоторых стоит `isVerified = true`. Обложки и логотипы у демо-магазинов пока пустые.

### 3.2. Отмена заказа покупателем

```kotlin
// ShopViewModel
suspend fun cancelOrder(orderId: String)
```
- Кнопку «Отменить заказ» показывать **только** при `order.status == "PENDING"`.
- Вызывать из `viewLifecycleOwner.lifecycleScope.launch { try { … } catch (e: Exception) { … } }`.
- После отмены `buyerOrders` и каталог обновляются сами. У продавца заказ показывается как «Отменён покупателем».

### 3.3. Подписки на магазины

```kotlin
// ShopViewModel
val followedStoreIds: StateFlow<Set<String>>
fun isFollowing(storeId: String): Boolean
suspend fun toggleFollow(storeId: String): Boolean   // true — теперь подписан
fun loadFollowedStores()                              // вызвать после входа и выхода
```
1. Кнопка «Подписаться / Вы подписаны» на странице бренда вызывает `toggleFollow(storeId)` в `lifecycleScope` с try/catch: без входа в аккаунт будет исключение, тогда предложи войти.
2. Вкладка «Подписки» на главной (`tab_following`, сейчас заглушка «скоро»): показывать товары, у которых `storeId in followedStoreIds.value`, и подписываться на `followedStoreIds` через `collect`.
3. После входа и выхода из аккаунта вызвать `model.loadFollowedStores()`.

Данные хранятся в `users/{uid}/following/{storeId}`, правила уже задеплоены.

### 3.4. Публичные отзывы на странице товара

```kotlin
ReviewRepository().getProductReviews(productId: String): List<Review>  // suspend, отсортировано по дате
```
- Читать отзывы может любой. В отзыве есть `rating` (1–5), `text`, `createdAt` и `buyerId` (это UID; имени автора нет).
- Средний рейтинг и количество уже есть в `ShopProduct.rating` и `reviewCount`.
- `productId` для запроса — это `ShopProduct.firestoreId`.

### 3.5. Доставка и оплата в деталях заказа покупателя

После п. 2.1 у `Order` есть поля:
```kotlin
order.deliveryMethod  // "COURIER" | "PICKUP" | "" (старые заказы)
order.deliveryFee     // Double
order.paymentMethod   // "CARD" | "CASH_ON_DELIVERY" | ""
order.itemsTotal      // сумма товаров без доставки
order.total           // товары + доставка
```
Тексты для них можно взять из твоих ключей (`courier`, `pickup`, `pay_card`, `pay_on_delivery`). Если поле пустое, строку не показывай.

### 3.6. Сторис магазина (по желанию)

- Данные: `ShopProduct.storeStories`, список https-ссылок на фото или видео.
- Продавец сохраняет их через `StoreRepository().updateStories(urls)`. Экрана загрузки сторис в Seller Studio пока нет, ссылки можно вписать вручную в консоли Firebase: `stores/{uid}` → поле `stories` (array of string).

---

## 4. P2: если останется время

- **Ошибки на английском.** Тексты из репозиториев («Permission denied», «Not enough stock for …», «You can review only delivered orders») иногда показываются как есть. Можно сделать сопоставление `сообщение → строка из strings.xml` в UI или договориться со мной о кодах ошибок.
- **Названия товаров на 3 языках.** Сейчас название и описание товара хранятся так, как ввёл продавец, и не переводятся (это нормально, как на маркетплейсах). Если нужно, Dev 2 может добавить поля `nameKk` / `nameEn` и отдавать `ShopProduct.name` уже на языке интерфейса, UI менять не придётся.
- **Уведомления не настроены.** Push-уведомления требуют Cloud Functions (Blaze), а локальные уведомления о смене статуса заказа можно сделать на Spark, но это `MainActivity` и `AndroidManifest.xml` (общие файлы). Обсудим отдельно.
- **Адрес в эмуляторе.** «1600 Amphitheatre Pkwy» — это геолокация эмулятора по умолчанию. Перед защитой задай точку в Казахстане: эмулятор → ⋯ → Location.

---

## 5. Что изменилось в файлах

| Файл | Что изменилось |
|---|---|
| `firestore.rules` | Вариант B, поля витрины, подписки, публичные отзывы, доставка и оплата в заказе |
| `data/model/Store.kt`, `Order.kt` | Новые поля, у всех есть значения по умолчанию |
| `data/ShopData.kt` | Новые поля `ShopProduct.store*` |
| `data/repository/OrderRepository.kt` | Транзакции заказа и отмены, доставка и оплата |
| `data/repository/ReviewRepository.kt` | Транзакция отзыва |
| `data/repository/StoreRepository.kt` | Поля витрины, `updateStories` |
| `data/repository/FollowRepository.kt` | **Новый**: подписки |
| `viewmodel/ShopViewModel.kt` | `cancelOrder`, подписки, параметры доставки и оплаты, маппинг `store*` |
| `ui/seller/*` | Профиль магазина, локализация, `SellerCategories.kt` (**новый**), доставка и оплата в заказах |
| `res/layout/fragment_{seller_studio,add_product,create_store,edit_store_profile}.xml` | `@string`, новые поля профиля |
| `res/values*/strings.xml` | **Только добавлен** блок `seller_*` в конец всех трёх файлов |
| `seed/` | **Новый**: скрипт демо-данных |

**Общие файлы** (`MainActivity.kt`, `app/build.gradle.kts`, `AndroidManifest.xml`) Dev 2 **не трогала**.

**Если при `git pull` будет конфликт в `strings.xml`**, оставь **оба** блока: твой и `<!-- Seller Studio (Dev 2) -->`.

---

## 6. Что НЕ делать

- ❌ Не запускать просто `firebase deploy`: он попробует задеплоить функции и упадёт на Spark. Только `firebase deploy --only firestore:rules`.
- ❌ Не переименовывать ключи `seller_*` и коды `COURIER`, `PICKUP`, `CARD`, `CASH_ON_DELIVERY`.
- ❌ Не сохранять `categoryId` переведённым названием (`Beauty`, `Сұлулық`): только код или русское название, иначе товар выпадет из категории.
- ❌ Не менять вручную `rating`, `reviewCount`, `orderCount`, `stock` из UI покупателя: это делают транзакции в репозиториях.
- ❌ Не коммитить `local.properties`, `seed/images`, `seed/node_modules`, `seed/.uploaded.json` (они уже в `.gitignore`).
- ❌ Не менять пароль демо-продавцов: почта `@example.com` ненастоящая, восстановить пароль не получится.

---

## 7. Как проверить после `git pull`

1. **Build → Rebuild Project**, полностью перезапусти приложение.
2. На главной и в Explore видны 8 новых брендов, в каждой из 8 категорий есть товары.
3. Заказ: 2 товара из разных магазинов, карта `4242 4242 4242 4242`, код `1234` → в «Мои заказы» появились 2 заказа. Карта `4000 0000 0000 0002` → отказ.
4. Под продавцом (например, `altyn.demo.dala-skin@example.com`): заказ проходит по статусам `PROCESSING` → `SHIPPED` → `DELIVERED`.
5. Под покупателем: отзыв на доставленный заказ, рейтинг товара обновился, повторный отзыв на тот же товар отклоняется.
6. Профиль → язык kk / en → Seller Studio полностью на выбранном языке.
7. После п. 2.1: в Seller Studio у заказа видны доставка и оплата.

---

## 8. Чек-лист Dev 1 (по порядку)

- [ ] `git pull` из `integration/frontend-backend`, Rebuild, приложение запускается
- [ ] Ключ OpenAI отозван и заменён, лимит расходов поставлен (п. 2.3)
- [ ] Доставка и оплата передаются в `checkoutWithFirestore` (п. 2.1)
- [ ] Каталог обновляется без перезапуска приложения (п. 2.2)
- [ ] Витрина: обложка, цвет, страна, галочка «проверенный бренд» (п. 3.1)
- [ ] Кнопка «Отменить заказ» для `PENDING` (п. 3.2)
- [ ] Кнопка «Подписаться» и вкладка «Подписки» (п. 3.3)
- [ ] Список отзывов на странице товара (п. 3.4)
- [ ] Доставка и оплата в деталях заказа покупателя (п. 3.5)
- [ ] (P2) сторис, тексты ошибок, геолокация эмулятора (п. 3.6, 4)
