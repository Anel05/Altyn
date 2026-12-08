# Altyn Market — памятка для backend-разработчика и GPT

## Контекст проекта

Это Android-приложение маркетплейса на Kotlin. Firebase-проект в `.firebaserc`: `altyn-7777`. Используются Firebase Authentication, Cloud Firestore, Cloud Functions 2nd gen и Firebase Storage. Функции настроены на регион `me-central2` (ОАЭ). Android-код вызывает callable-функции через `FirebaseFunctions.getInstance("me-central2")`.

В репозитории одновременно есть два слоя, их важно не путать:

1. **Демо-поток приложения**: каталог, корзина, оформление заказа, статусы и отзывы в ряде экранов работают локально и хранятся в SharedPreferences. Заказ получает локальный идентификатор вида `AL...`; это не документ Firestore.
2. **Firebase/backend-заготовки**: Firestore-модели и репозитории, правила безопасности и Cloud Functions для создания настоящих заказов и отзывов. Их нужно связать с UI и согласовать схему документов перед полноценной интеграцией.

Нельзя считать заказ из локального демо подтверждённым сервером. Не сохраняйте реальные реквизиты карты: экран оплаты учебный.

## Что уже сделано

### Заказы

- `functions/src/index.ts` экспортирует callable-функцию `createOrders`.
- Функция берёт `buyerId` только из Firebase Auth, принимает `address`, читает `carts/{uid}`, проверяет товары, владельца магазина, активность и остаток.
- Повторяющиеся позиции объединяются; корзина разбивается на отдельные заказы по продавцам.
- В каждый заказ копируются цена/название/фото товара на момент покупки; статус создаётся как `PENDING`.
- Остатки уменьшаются транзакцией Firestore, заказы записываются, корзина очищается в той же транзакции.
- Kotlin-модели `Cart`, `CartItem`, `Product`, `Order`, `OrderItem` и `OrderRepository` подготовлены для Firestore. `OrderRepository` содержит клиентские операции чтения и изменения статуса.

### Отзывы

- Callable `createReview` проверяет авторизацию, оценку 1–5, текст (до 2000 символов), принадлежность заказа покупателю, статус `DELIVERED` и наличие товара в заказе.
- ID отзыва детерминирован: `{orderId}_{productId}`. Повторный отзыв для того же товара в заказе отклоняется.
- Запись отзыва и пересчёт `products/{productId}.rating` + `reviewCount` происходят в одной транзакции.
- Android `ReviewRepository` вызывает callable `createReview`; UI предлагает оставить отзыв только для доставленного заказа и локально показывает сохранённый отзыв для демо-заказа.
- Прямые записи в `reviews` запрещены правилами. Текущие правила разрешают читать отзыв только его автору; поэтому публичный список отзывов товара для остальных покупателей пока не реализован правилами/endpoint.

### Безопасность и Firebase

- `firestore.rules` содержит ограничения на пользователей, магазины, товары, корзины, заказы и отзывы.
- `.firebaserc` указывает проект `altyn-7777`; `firebase.json` подключает `firestore.rules` и `functions`.
- `functions/package.json`: Node.js 22; `npm run build` собирает TypeScript; `npm run deploy` развёртывает функции.

## Что нужно сделать backend-разработчику

### P0 — довести заказ до рабочего end-to-end состояния

1. **Согласовать ID товара.** Cloud Function ожидает, что Firestore ID документа товара совпадает с полем `productId`; приложение также имеет локальные товары с числовыми ID. Для Firebase-каталога использовать Firestore document ID как `productId` во всех корзинах и заказах.
2. **Зафиксировать схему каталога и магазина.** Функция ожидает товар с полями `productId`, `sellerId`, `storeId` (равен `sellerId`), `name`, `price` (число), `stock` (целое), `images` (массив URL), `isActive` (bool). `stores/{sellerId}` должен содержать `storeId` и `ownerId`, оба равны UID продавца. Проверьте правила создания товара и фактические документы Seller Studio на соответствие.
3. **Подключить корзину Firestore.** Ожидается `carts/{buyerUid}`: `{ buyerId, items: [{ productId, quantity }], updatedAt }`. Корзина в текущем основном demo-потоке хранится локально; синхронизируйте её с Firestore или перенесите поток на Firebase.
4. **Подключить Checkout UI к функции.** Сейчас `ShopViewModel.checkout(...)` сохраняет локальный заказ. Заменить этот вызов на `OrderRepository`/callable `createOrders`; передавать только адрес. Не принимать цену, buyerId, sellerId или итог от клиента как доверенные значения — сервер берёт цены и владельцев из Firestore, buyerId — из Auth.
5. **Проверить модель оплаты и доставки.** Текущий `createOrders` принимает только адрес; стоимость доставки, тип доставки и способ оплаты не записываются. Согласовать поля (`deliveryMethod`, `deliveryFee`, `paymentMethod`, при необходимости геокоординаты) и серверный расчёт итоговой суммы.
6. **Исправить правила создания заказа.** Комментарий говорит «только Cloud Function», однако Cloud Functions Admin SDK обходит правила, а текущее правило `allow create` разрешает клиенту создать заказ с подходящими полями. Если заказ должен создаваться только сервером, поменять на `allow create: if false` и не вызывать `OrderRepository.createOrders` напрямую из production UI. Клиентская транзакция репозитория не заменяет серверную функцию.
7. **Реализовать серверную смену статуса.** Сейчас `OrderRepository.updateOrderStatus()` обновляет статус непосредственно из приложения; правила разрешают продавцу задать любой статус из списка, но не проверяют последовательность. Сделать callable для переходов `PENDING → PROCESSING → SHIPPED → DELIVERED`, отмены по согласованным правилам, проверять sellerId/роль и допустимый предыдущий статус на сервере. Добавить `statusHistory` с автором и временем.
8. **Seller Orders.** Подключить seller UI к запросу заказов продавца, фильтрам статуса и деталям; убедиться, что продавец видит только свои заказы. Учесть Firestore composite indexes, если появятся составные фильтры/сортировки.
9. **Проверить Firebase Auth.** Callable требуют вошедшего пользователя. Добавить понятную обработку `unauthenticated`, `permission-denied`, `failed-precondition`, `not-found`, `already-exists` в Android.

### P1 — отзывы и доступ к ним

1. Убедиться, что `orders/{id}.items[].productId` совпадает с Firestore document ID в `products` — сейчас это важно для проверки товара в `createReview`.
2. Решить, можно ли покупателям публично читать отзывы товара. Текущие правила разрешают чтение только автору, а Android `getProductReviews()` запрашивает отзывы по `productId`; для публичных отзывов нужен `allow read: if true` с безопасной схемой либо callable/другой проверенный endpoint. Не расширять чтение без решения по приватности.
3. Подключить рейтинг из Firestore к карточкам и деталям товара. В модели `Product` пока нет поля `reviewCount`; добавить его или отдельно получать агрегат. Убедиться, что каталог не перезаписывает серверные `rating` и `reviewCount` устаревшими данными.
4. Удалить локальный fallback, который считает `NOT_FOUND` успешным отзывом, когда демо-заказа нет в Firestore. Для production показывать понятную ошибку; локальное сохранение оставить только в явном demo-режиме.
5. Обсудить повторное редактирование/удаление отзывов и уникальность: сейчас разрешён один отзыв на пару заказ–товар, повтор блокируется.

### P0 — правила безопасности и роли

- Правила `users` сейчас позволяют создать профиль только с `role == BUYER`. Нужен безопасный процесс повышения до SELLER; клиент не должен сам назначать себе роль.
- Политики товаров и магазинов должны соответствовать реальной схеме и UID владельца; продавец не должен менять поля рейтинга.
- Проверить, что изменения `stock` выполняются серверной транзакцией покупки и продавец не может обойти бизнес-ограничения прямой записью.
- Зафиксировать allowed transitions и доступ к отмене; не полагаться на скрытые кнопки UI.
- Добавить тесты Firestore Rules и callable-функций в Firebase Emulator Suite перед выпуском.

## Контракт вызовов

### `createOrders`

```text
Callable region: me-central2
Request: { address: string }
Auth: обязателен
Reads: carts/{auth.uid}, products/{productId}, stores/{sellerId}
Writes atomically: orders/{generatedId} per seller, product.stock, carts/{auth.uid}
Response: { orders: Order[], totalOrders: number }
```

`Order`: `{ orderId, buyerId, sellerId, items, total, address, status: "PENDING", createdAt }`.
`OrderItem`: `{ productId, name, price, quantity, imageUrl }`.

### `createReview`

```text
Callable region: me-central2
Request: { orderId: string, productId: string, rating: integer 1..5, text: string }
Auth: обязателен; buyerId берётся из auth.uid
Preconditions: заказ принадлежит покупателю, status == DELIVERED,
               productId входит в order.items, товар существует,
               отзыв для orderId + productId ещё не создан
Writes atomically: reviews/{orderId_productId}, products/{productId}.rating, reviewCount
Response: { reviewId, rating: averageRating, reviewCount }
```

## Как проверить и развернуть

Из корня проекта:

```powershell
cd functions
npm install
npm run build
cd ..
firebase emulators:start --only auth,firestore,functions
```

После проверки в Emulator Suite и подтверждения правильного Firebase-проекта:

```powershell
firebase deploy --only firestore:rules,functions
```

`firebase.json` уже запускает `npm run build` перед публикацией функций. Не коммитить service account JSON, приватные ключи или локальные секреты. Проверьте активный проект командой `firebase use` перед deploy; production deploy выполнять только в согласованный проект.

## Важное ограничение текущего состояния

Наличие репозитория, моделей, правил и callable-функций не означает, что покупательский и продавцовский UI уже работает через backend. Главный блокирующий шаг — заменить локальный demo-checkout и локальные orders/reviews интеграциями Firebase и выровнять ID/schema. Пока это не сделано, разные экраны могут показывать локальную демо-версию и серверные данные отдельно.